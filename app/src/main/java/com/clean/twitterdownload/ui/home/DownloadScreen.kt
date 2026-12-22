package com.clean.twitterdownload.ui.home

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.clean.twitterdownload.domain.model.DownloadRecord
import com.clean.twitterdownload.domain.model.ExtractedPost
import com.clean.twitterdownload.ui.components.ChoiceCard
import com.clean.twitterdownload.ui.components.FlatCard
import com.clean.twitterdownload.ui.components.GroupTitle
import com.clean.twitterdownload.ui.components.HidingTopBar
import com.clean.twitterdownload.ui.components.IconTile
import com.clean.twitterdownload.ui.components.InsetDivider
import com.clean.twitterdownload.ui.components.ListRow
import com.clean.twitterdownload.ui.components.LocalTabBarInset
import com.clean.twitterdownload.ui.components.PageTopGap
import com.clean.twitterdownload.ui.components.PillButton
import com.clean.twitterdownload.ui.components.PrimaryGraphiteButton
import com.clean.twitterdownload.ui.components.SegmentedControl
import com.clean.twitterdownload.ui.components.StatusBadge
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.AccentBlue
import com.clean.twitterdownload.ui.theme.AppShapes
import com.clean.twitterdownload.ui.theme.Ink
import com.clean.twitterdownload.ui.theme.StatusError
import com.clean.twitterdownload.ui.theme.StatusSuccess

@Composable
fun DownloadScreen(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    previewPost: ExtractedPost?,
    errorMessage: String?,
    isParsing: Boolean,
    onParseClick: (String) -> Unit,
    onToggleItem: (String) -> Unit,
    onEnqueueDownload: (Int) -> Unit,
    activeTasks: List<DownloadRecord>,
    onRemoveTask: (String) -> Unit,
    onClearFinishedTasks: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    val bottomInset = LocalTabBarInset.current
    var selectedQualityIndex by remember(previewPost?.sourceUrl) { mutableIntStateOf(0) }

    HidingTopBar(
        title = "Twitter Download",
        scrolled = scrolled,
        trailing = {
            StatusBadge("免登录 · 零广告", StatusSuccess)
        }
    ) { topPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = topPadding + PageTopGap,
                bottom = bottomInset + 20.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. 链接输入与一键粘贴并解析卡片
            item {
                FlatCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "粘贴分享链接",
                            style = MaterialTheme.typography.titleMedium,
                            color = Ink.primary,
                            modifier = Modifier.weight(1f)
                        )
                        PillButton(
                            text = "粘贴并解析",
                            onClick = {
                                val clipText = readClipboardText(context)
                                if (!clipText.isNullOrBlank()) {
                                    onUrlChange(clipText)
                                    onParseClick(clipText)
                                } else {
                                    Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Surface(
                        shape = AppShapes.Control,
                        color = Ink.fill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.Link,
                                contentDescription = null,
                                tint = Ink.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.weight(1f)) {
                                if (urlInput.isEmpty()) {
                                    Text(
                                        text = "支持 X / INS / Threads / Reddit 链接...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Ink.tertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = urlInput,
                                    onValueChange = onUrlChange,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink.primary),
                                    cursorBrush = SolidColor(Ink.primary),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (urlInput.isNotEmpty()) {
                                IconButton(
                                    onClick = { onUrlChange("") },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = "清空",
                                        tint = Ink.secondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusError
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    PrimaryGraphiteButton(
                        text = "解析媒体资源",
                        busy = isParsing,
                        enabled = urlInput.isNotBlank(),
                        onClick = { onParseClick(urlInput) }
                    )
                }
            }

            // 2. 真实解析结果卡片（带真实封面预览、多分辨率选择与多图勾选）
            item {
                AnimatedVisibility(
                    visible = previewPost != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    previewPost?.let { post ->
                        Column {
                            GroupTitle(
                                title = "解析结果 · ${post.platform.label}",
                                trailing = {
                                    if (post.requiresAudioMerge) {
                                        StatusBadge("音画自动无损合流", AccentBlue)
                                    }
                                }
                            )
                            FlatCard(contentPadding = PaddingValues(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconTile(AppIcons.Video)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = post.authorName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Ink.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = post.authorHandle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Ink.secondary
                                        )
                                    }
                                    StatusBadge(post.platform.label, Ink.primary)
                                }

                                if (post.textSnippet.isNotBlank()) {
                                    Text(
                                        text = post.textSnippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Ink.secondary,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 10.dp)
                                    )
                                }

                                // 真实媒体封面预览
                                if (!post.coverUrl.isNullOrBlank()) {
                                    Spacer(Modifier.height(12.dp))
                                    AsyncImage(
                                        model = post.coverUrl,
                                        contentDescription = "媒体预览",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(AppShapes.Control)
                                            .background(Ink.fill)
                                    )
                                }

                                Spacer(Modifier.height(12.dp))

                                val variants = post.primaryVideoVariants
                                if (variants.size > 1) {
                                    val safeIdx = selectedQualityIndex.coerceIn(0, variants.lastIndex)
                                    SegmentedControl(
                                        options = variants.map { it.label },
                                        selected = safeIdx,
                                        onSelect = { selectedQualityIndex = it }
                                    )
                                    Spacer(Modifier.height(12.dp))
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    post.items.forEach { media ->
                                        ChoiceCard(
                                            title = media.title,
                                            subtitle = "${media.kind.label} · ${media.subtitle}",
                                            selected = media.selected,
                                            onSelect = { onToggleItem(media.id) }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(14.dp))

                                val selectedCount = post.items.count { it.selected }
                                val qualityTag = variants
                                    .getOrNull(selectedQualityIndex.coerceIn(0, (variants.size - 1).coerceAtLeast(0)))
                                    ?.label
                                PrimaryGraphiteButton(
                                    text = if (selectedCount > 0) {
                                        "保存至系统相册 ($selectedCount 项${if (qualityTag != null) " · $qualityTag" else ""})"
                                    } else {
                                        "请至少勾选一项媒体"
                                    },
                                    enabled = selectedCount > 0,
                                    onClick = { onEnqueueDownload(selectedQualityIndex) }
                                )
                            }
                        }
                    }
                }
            }

            // 3. 实时下载传输队列（点击已完成项直接打开相册原片，支持单条移除与一键清理已完成）
            if (activeTasks.isNotEmpty()) {
                item {
                    val hasFinished = activeTasks.any { it.isFailed || it.progress >= 1f }
                    GroupTitle(
                        title = "本次下载任务 · ${activeTasks.size}",
                        trailing = {
                            if (hasFinished) {
                                PillButton("清除已完成") {
                                    onClearFinishedTasks()
                                }
                            }
                        }
                    )
                    FlatCard {
                        activeTasks.forEachIndexed { index, task ->
                            if (index > 0) InsetDivider()
                            Column {
                                ListRow(
                                    title = task.title,
                                    subtitle = "${task.platform.label} · ${task.authorHandle} · ${task.mediaSummary}",
                                    leading = {
                                        IconTile(
                                            when {
                                                task.isFailed -> AppIcons.Close
                                                task.progress >= 1f -> AppIcons.Check
                                                else -> AppIcons.Download
                                            }
                                        )
                                    },
                                    onClick = if (task.localUri != null) {
                                        { openMediaUri(context, task.localUri, task.mimeType) }
                                    } else null,
                                    trailing = {
                                        StatusBadge(
                                            text = task.statusText,
                                            color = when {
                                                task.isFailed -> StatusError
                                                task.progress >= 1f -> StatusSuccess
                                                else -> AccentBlue
                                            }
                                        )
                                        if (task.isFailed || task.progress >= 1f) {
                                            Spacer(Modifier.width(4.dp))
                                            IconButton(
                                                onClick = { onRemoveTask(task.id) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = AppIcons.Close,
                                                    contentDescription = "移除记录",
                                                    tint = Ink.tertiary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                )
                                if (!task.isFailed && task.progress < 1f) {
                                    LinearProgressIndicator(
                                        progress = { task.progress },
                                        color = AccentBlue,
                                        trackColor = Ink.fill,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 60.dp, end = 16.dp, bottom = 10.dp)
                                            .height(3.dp)
                                            .clip(AppShapes.Small)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. 快捷使用提示
            item {
                GroupTitle(title = "快捷下载姿势")
                FlatCard {
                    ListRow(
                        title = "在 X / INS / Threads / Reddit 点击「系统分享」",
                        subtitle = "面板中选择 Twitter Download，无需离开原应用即可滑出半屏下载卡直存相册",
                        leading = { IconTile(AppIcons.ExternalLink) }
                    )
                }
            }
        }
    }
}

fun readClipboardText(context: Context): String? {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

fun openMediaUri(context: Context, uriString: String, mimeType: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(uriString), mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "请在手机系统相册中查看该文件", Toast.LENGTH_SHORT).show()
    }
}
