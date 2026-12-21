package com.clean.twitterdownload.ui.share

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.clean.twitterdownload.data.download.MediaDownloadCenter
import com.clean.twitterdownload.data.extractor.SocialMediaExtractor
import com.clean.twitterdownload.data.local.AppPreferencesRepository
import com.clean.twitterdownload.data.local.UserPrefs
import com.clean.twitterdownload.domain.model.ExtractedPost
import com.clean.twitterdownload.ui.components.ChoiceCard
import com.clean.twitterdownload.ui.components.IconTile
import com.clean.twitterdownload.ui.components.PrimaryGraphiteButton
import com.clean.twitterdownload.ui.components.SegmentedControl
import com.clean.twitterdownload.ui.components.StatusBadge
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.AccentBlue
import com.clean.twitterdownload.ui.theme.AppShapes
import com.clean.twitterdownload.ui.theme.Ink
import com.clean.twitterdownload.ui.theme.StatusError
import com.clean.twitterdownload.ui.theme.TwitterDownloadTheme

/**
 * 姿势一：系统分享透明半屏弹窗 Activity。
 * 在 X / INS / Reddit 点击“分享 -> Twitter Download”，立即真实解析并在点按下载后后台静默写入系统相册。
 */
class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val repo = AppPreferencesRepository(applicationContext)
        val extractor = SocialMediaExtractor()

        setContent {
            val prefs by repo.prefsFlow.collectAsState(initial = UserPrefs())
            val isDark = when (prefs.themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }

            TwitterDownloadTheme(isDark = isDark, transparentStatusBarsOnly = true) {
                RealShareBottomSheet(
                    rawSharedText = sharedText,
                    extractor = extractor,
                    repo = repo,
                    onDismiss = { finish() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RealShareBottomSheet(
    rawSharedText: String,
    extractor: SocialMediaExtractor,
    repo: AppPreferencesRepository,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isLoading by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var post by remember { mutableStateOf<ExtractedPost?>(null) }
    var selectedQuality by remember { mutableIntStateOf(0) }

    LaunchedEffect(rawSharedText) {
        if (rawSharedText.isBlank()) {
            isLoading = false
            errorText = "未收到分享链接内容"
            return@LaunchedEffect
        }
        isLoading = true
        errorText = null
        try {
            val latestPrefs = repo.currentPrefs()
            val extracted = extractor.extract(
                rawInput = rawSharedText,
                xCookie = latestPrefs.xCookie,
                insCookie = latestPrefs.insCookie
            )
            if (latestPrefs.silentBestDownloadOnShare && extracted.items.isNotEmpty()) {
                MediaDownloadCenter.enqueuePostSelection(context, extracted, 0)
                Toast.makeText(
                    context,
                    "已开始后台最高画质下载 (${extracted.items.size} 项)",
                    Toast.LENGTH_SHORT
                ).show()
                onDismiss()
                return@LaunchedEffect
            }
            post = extracted
        } catch (e: Exception) {
            errorText = e.message ?: "媒体解析失败"
        } finally {
            isLoading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AppShapes.Sheet,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        color = Ink.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "正在解析高清媒体直链...",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink.primary
                    )
                }
            } else if (errorText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTile(AppIcons.Close)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "解析未成功",
                        style = MaterialTheme.typography.titleLarge,
                        color = Ink.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusError
                )
                Spacer(Modifier.height(16.dp))
                PrimaryGraphiteButton(text = "知道了", onClick = onDismiss)
            } else {
                post?.let { currentPost ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconTile(AppIcons.Download)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = currentPost.authorName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Ink.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(8.dp))
                                StatusBadge(currentPost.platform.label, Ink.primary)
                            }
                            Text(
                                text = currentPost.authorHandle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Ink.secondary
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = "关闭",
                                tint = Ink.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (currentPost.requiresAudioMerge) {
                        Spacer(Modifier.height(10.dp))
                        StatusBadge("Reddit 音画分离流 · 自动无损合成有声 MP4", AccentBlue)
                    }

                    if (currentPost.textSnippet.isNotBlank()) {
                        Text(
                            text = currentPost.textSnippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = Ink.secondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }

                    if (!currentPost.coverUrl.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        AsyncImage(
                            model = currentPost.coverUrl,
                            contentDescription = "封面预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(AppShapes.Control)
                                .background(Ink.fill)
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    val variants = currentPost.primaryVideoVariants
                    if (variants.size > 1) {
                        val idx = selectedQuality.coerceIn(0, variants.lastIndex)
                        SegmentedControl(
                            options = variants.map { it.label },
                            selected = idx,
                            onSelect = { selectedQuality = it }
                        )
                        Spacer(Modifier.height(12.dp))
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        currentPost.items.forEach { item ->
                            ChoiceCard(
                                title = item.title,
                                subtitle = "${item.kind.label} · ${item.subtitle}",
                                selected = item.selected,
                                onSelect = {
                                    post = currentPost.copy(
                                        items = currentPost.items.map {
                                            if (it.id == item.id) it.copy(selected = !it.selected) else it
                                        }
                                    )
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    val count = currentPost.items.count { it.selected }
                    val chosenQualityLabel = variants
                        .getOrNull(selectedQuality.coerceIn(0, (variants.size - 1).coerceAtLeast(0)))
                        ?.label
                    PrimaryGraphiteButton(
                        text = if (count > 0) {
                            "立即下载 ($count 项${if (chosenQualityLabel != null) " · $chosenQualityLabel" else ""})"
                        } else {
                            "请勾选要下载的媒体"
                        },
                        enabled = count > 0,
                        onClick = {
                            MediaDownloadCenter.enqueuePostSelection(
                                context = context,
                                post = currentPost,
                                qualityIndex = selectedQuality
                            )
                            Toast.makeText(
                                context,
                                "已转入后台下载，完成后自动存入系统相册",
                                Toast.LENGTH_SHORT
                            ).show()
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
