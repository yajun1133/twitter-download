package com.clean.twitterdownload

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.clean.twitterdownload.data.download.MediaDownloadCenter
import com.clean.twitterdownload.data.extractor.SocialMediaExtractor
import com.clean.twitterdownload.data.local.AppPreferencesRepository
import com.clean.twitterdownload.data.local.UserPrefs
import com.clean.twitterdownload.domain.model.ExtractedPost
import com.clean.twitterdownload.domain.model.SocialPlatform
import com.clean.twitterdownload.domain.model.UrlDetector
import com.clean.twitterdownload.ui.components.AppTab
import com.clean.twitterdownload.ui.components.GlassTabScaffold
import com.clean.twitterdownload.ui.gallery.GalleryScreen
import com.clean.twitterdownload.ui.home.DownloadScreen
import com.clean.twitterdownload.ui.home.readClipboardText
import com.clean.twitterdownload.ui.settings.SettingsScreen
import com.clean.twitterdownload.ui.theme.TwitterDownloadTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TwitterDownloadApp()
        }
    }
}

@Composable
fun TwitterDownloadApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val repo = remember { AppPreferencesRepository(context.applicationContext) }
    val extractor = remember { SocialMediaExtractor() }

    val prefs by repo.prefsFlow.collectAsState(initial = UserPrefs())
    val history by repo.historyFlow.collectAsState(initial = emptyList())
    val activeTasks by MediaDownloadCenter.activeTasks.collectAsState()

    var currentTab by rememberSaveable { mutableStateOf(AppTab.DOWNLOAD) }
    val isDark = when (prefs.themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    var urlInput by rememberSaveable { mutableStateOf("") }
    var lastAutoFilledClip by rememberSaveable { mutableStateOf("") }
    var isParsing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var previewPost by remember { mutableStateOf<ExtractedPost?>(null) }

    // Android 13+ 请求后台下载进度通知权限（无需任何敏感相册读取权限）
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // 回到前台时：1. 自动清理系统相册中已被用户删除的媒体记录；2. 若开启了“自动检查剪贴板”，自动填入新链接
    DisposableEffect(lifecycleOwner, prefs.autoCheckClipboard) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    repo.pruneDeletedMediaRecords()
                    MediaDownloadCenter.pruneDeletedActiveTasks(context)
                }
                if (prefs.autoCheckClipboard) {
                    val clip = readClipboardText(context)
                    val detectedUrl = UrlDetector.extractFirstUrl(clip)
                    if (detectedUrl != null &&
                        UrlDetector.detectPlatform(detectedUrl) != SocialPlatform.UNKNOWN &&
                        detectedUrl != lastAutoFilledClip &&
                        urlInput.isBlank()
                    ) {
                        lastAutoFilledClip = detectedUrl
                        urlInput = detectedUrl
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun triggerRealExtract(targetText: String) {
        if (targetText.isBlank()) return
        scope.launch {
            isParsing = true
            errorMessage = null
            try {
                val latestPrefs = repo.currentPrefs()
                previewPost = extractor.extract(
                    rawInput = targetText,
                    xCookie = latestPrefs.xCookie,
                    insCookie = latestPrefs.insCookie
                )
            } catch (e: Exception) {
                previewPost = null
                errorMessage = e.message ?: "解析失败，请检查链接或网络环境"
            } finally {
                isParsing = false
            }
        }
    }

    TwitterDownloadTheme(isDark = isDark) {
        GlassTabScaffold(
            selected = currentTab,
            onSelect = { currentTab = it }
        ) { tab ->
            when (tab) {
                AppTab.DOWNLOAD -> DownloadScreen(
                    urlInput = urlInput,
                    onUrlChange = {
                        urlInput = it
                        if (errorMessage != null) errorMessage = null
                    },
                    previewPost = previewPost,
                    errorMessage = errorMessage,
                    isParsing = isParsing,
                    onParseClick = { triggerRealExtract(it) },
                    onToggleItem = { itemId ->
                        previewPost = previewPost?.let { post ->
                            post.copy(
                                items = post.items.map {
                                    if (it.id == itemId) it.copy(selected = !it.selected) else it
                                }
                            )
                        }
                    },
                    onEnqueueDownload = { qualityIndex ->
                        val post = previewPost ?: return@DownloadScreen
                        MediaDownloadCenter.enqueuePostSelection(
                            context = context,
                            post = post,
                            qualityIndex = qualityIndex
                        )
                        Toast.makeText(
                            context,
                            "已加入下载队列，完成后自动存入系统相册",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    activeTasks = activeTasks,
                    onRemoveTask = { taskId ->
                        MediaDownloadCenter.removeActiveTask(taskId)
                        scope.launch { repo.removeRecord(taskId) }
                    },
                    onClearFinishedTasks = {
                        MediaDownloadCenter.clearFinishedTasks()
                    }
                )

                AppTab.GALLERY -> GalleryScreen(
                    historyItems = history,
                    onSyncWithSystemGallery = {
                        scope.launch {
                            repo.pruneDeletedMediaRecords()
                            MediaDownloadCenter.pruneDeletedActiveTasks(context)
                        }
                    },
                    onRemoveRecordOnly = { recordId ->
                        MediaDownloadCenter.removeActiveTask(recordId)
                        scope.launch { repo.removeRecord(recordId) }
                    },
                    onClearAllRecords = {
                        MediaDownloadCenter.clearFinishedTasks()
                        scope.launch { repo.clearAllRecords() }
                    }
                )

                AppTab.SETTINGS -> SettingsScreen(
                    prefs = prefs,
                    onThemeChange = { pref ->
                        scope.launch { repo.setThemeMode(pref.ordinal) }
                    },
                    onAutoClipboardChange = { enabled ->
                        scope.launch { repo.setAutoClipboard(enabled) }
                    },
                    onSilentShareChange = { enabled ->
                        scope.launch { repo.setSilentShare(enabled) }
                    },
                    onSaveCookie = { platform, cookie ->
                        scope.launch {
                            repo.savePlatformCookie(platform, cookie)
                            Toast.makeText(
                                context,
                                if (cookie.isBlank()) "已清除 ${platform.label} 本地凭据"
                                else "已保存 ${platform.label} 本地凭据",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }
    }
}
