package com.clean.twitterdownload.ui.gallery

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.clean.twitterdownload.domain.model.DownloadRecord
import com.clean.twitterdownload.domain.model.SocialPlatform
import com.clean.twitterdownload.ui.components.FlatCard
import com.clean.twitterdownload.ui.components.GroupTitle
import com.clean.twitterdownload.ui.components.HidingTopBar
import com.clean.twitterdownload.ui.components.LocalTabBarInset
import com.clean.twitterdownload.ui.components.PageTopGap
import com.clean.twitterdownload.ui.components.PillButton
import com.clean.twitterdownload.ui.components.SegmentedControl
import com.clean.twitterdownload.ui.home.openMediaUri
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.AppShapes
import com.clean.twitterdownload.ui.theme.Ink
import com.clean.twitterdownload.ui.theme.StatusError

@Composable
fun GalleryScreen(
    historyItems: List<DownloadRecord>,
    onSyncWithSystemGallery: () -> Unit,
    onRemoveRecordOnly: (String) -> Unit,
    onClearAllRecords: () -> Unit
) {
    val context = LocalContext.current
    val filters = listOf("全部", "X", "INS", "Threads", "Reddit")
    var selectedFilter by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    val bottomInset = LocalTabBarInset.current

    var pendingDeleteItem by remember { mutableStateOf<DownloadRecord?>(null) }
    var pendingSystemDeleteId by remember { mutableStateOf<String?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }

    // 每次进入画廊页时自动巡检系统相册，把用户在系统相册已删掉的图片/视频记录自动清理
    LaunchedEffect(Unit) {
        onSyncWithSystemGallery()
    }

    val systemDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val targetId = pendingSystemDeleteId
        pendingSystemDeleteId = null
        if (result.resultCode == Activity.RESULT_OK && targetId != null) {
            onRemoveRecordOnly(targetId)
            Toast.makeText(context, "已从系统相册删除", Toast.LENGTH_SHORT).show()
        } else {
            onSyncWithSystemGallery()
        }
    }

    val filtered = remember(historyItems, selectedFilter) {
        when (selectedFilter) {
            1 -> historyItems.filter { it.platform == SocialPlatform.X }
            2 -> historyItems.filter { it.platform == SocialPlatform.INSTAGRAM }
            3 -> historyItems.filter { it.platform == SocialPlatform.THREADS }
            4 -> historyItems.filter { it.platform == SocialPlatform.REDDIT }
            else -> historyItems
        }
    }

    HidingTopBar(
        title = "画廊",
        scrolled = scrolled,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${filtered.size} 项",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.secondary
                )
                if (historyItems.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    PillButton("清空记录") {
                        showClearAllDialog = true
                    }
                }
            }
        },
        extra = {
            SegmentedControl(
                options = filters,
                selected = selectedFilter,
                onSelect = { selectedFilter = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            )
        }
    ) { topPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = topPadding + PageTopGap,
                bottom = bottomInset + 24.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    FlatCard(contentPadding = PaddingValues(vertical = 48.dp, horizontal = 20.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = AppIcons.Gallery,
                                contentDescription = null,
                                tint = Ink.tertiary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "暂无下载记录",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink.primary
                            )
                            Text(
                                text = "相册中已删除的媒体会自动从此处同步移除",
                                style = MaterialTheme.typography.bodySmall,
                                color = Ink.secondary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            } else {
                item {
                    GroupTitle(title = "点按播放 · 点右上角图标或长按可删除")
                }

                val rows = filtered.chunked(2)
                items(rows.size) { rowIndex ->
                    val pair = rows[rowIndex]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { item ->
                            GalleryMediaCard(
                                item = item,
                                onClick = {
                                    item.localUri?.let { openMediaUri(context, it, item.mimeType) }
                                },
                                onDeleteClick = { pendingDeleteItem = item },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    // 单项删除对话框：提供“同时删除相册原文件”与“仅移除记录”两个清晰选项
    pendingDeleteItem?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text("删除该项目", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    "你可以仅移除本应用内的历史记录，或同时把该文件从手机系统相册中删除。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.secondary
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onRemoveRecordOnly(item.id)
                            pendingDeleteItem = null
                        }
                    ) {
                        Text("仅移除记录", color = Ink.primary)
                    }
                    TextButton(
                        onClick = {
                            pendingDeleteItem = null
                            val uriStr = item.localUri
                            if (uriStr.isNullOrBlank()) {
                                onRemoveRecordOnly(item.id)
                                return@TextButton
                            }
                            val uri = Uri.parse(uriStr)
                            val deletedDirectly = runCatching {
                                context.contentResolver.delete(uri, null, null) > 0
                            }.getOrDefault(false)

                            if (deletedDirectly) {
                                onRemoveRecordOnly(item.id)
                                Toast.makeText(context, "已从系统相册彻底删除", Toast.LENGTH_SHORT).show()
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                runCatching {
                                    val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                                    pendingSystemDeleteId = item.id
                                    systemDeleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                                }.onFailure {
                                    onRemoveRecordOnly(item.id)
                                }
                            } else {
                                onRemoveRecordOnly(item.id)
                            }
                        }
                    ) {
                        Text("同时删相册文件", color = StatusError, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text("取消", color = Ink.secondary)
                }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text("清空全部下载记录？", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    "将清空应用内的所有历史记录列表（已保存在手机系统相册里的视频和图片不会被删除）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.secondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllDialog = false
                        onClearAllRecords()
                    }
                ) {
                    Text("清空记录", color = StatusError, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("取消", color = Ink.secondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryMediaCard(
    item: DownloadRecord,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVideo = item.mimeType.startsWith("video/")
    val imageModel: Any? = if (!isVideo && !item.localUri.isNullOrBlank()) {
        item.localUri
    } else {
        item.thumbnailUrl ?: item.localUri
    }

    val relTime = remember(item.createdAtMillis) {
        DateUtils.getRelativeTimeSpanString(
            item.createdAtMillis,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE
        ).toString()
    }

    Surface(
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .clip(AppShapes.Card)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onDeleteClick
            )
    ) {
        Column(Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.88f)
                    .clip(AppShapes.Control)
                    .background(Ink.fill)
            ) {
                if (imageModel != null) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Surface(
                    shape = AppShapes.Small,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = item.platform.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // 右上角克制删除小圆钮
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.48f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                ) {
                    IconButton(onClick = onDeleteClick, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = AppIcons.Trash,
                            contentDescription = "删除",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                if (isVideo) {
                    Surface(
                        shape = AppShapes.Small,
                        color = Color.Black.copy(alpha = 0.48f),
                        modifier = Modifier
                            .size(34.dp)
                            .align(Alignment.Center)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Video,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = AppShapes.Small,
                    color = Color.Black.copy(alpha = 0.52f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = item.mediaSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = Ink.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.authorHandle} · $relTime",
                style = MaterialTheme.typography.labelMedium,
                color = Ink.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
