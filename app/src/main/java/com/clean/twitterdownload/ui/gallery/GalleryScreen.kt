package com.clean.twitterdownload.ui.gallery

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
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
import com.clean.twitterdownload.ui.components.SegmentedControl
import com.clean.twitterdownload.ui.home.openMediaUri
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.AppShapes
import com.clean.twitterdownload.ui.theme.Ink

@Composable
fun GalleryScreen(historyItems: List<DownloadRecord>) {
    val context = LocalContext.current
    val filters = listOf("全部", "X", "Instagram", "Reddit")
    var selectedFilter by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    val bottomInset = LocalTabBarInset.current

    val filtered = remember(historyItems, selectedFilter) {
        when (selectedFilter) {
            1 -> historyItems.filter { it.platform == SocialPlatform.X }
            2 -> historyItems.filter { it.platform == SocialPlatform.INSTAGRAM }
            3 -> historyItems.filter { it.platform == SocialPlatform.REDDIT }
            else -> historyItems
        }
    }

    HidingTopBar(
        title = "画廊",
        scrolled = scrolled,
        trailing = {
            Text(
                text = "${filtered.size} 项已存相册",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.secondary
            )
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
                                text = "从 X、Instagram 或 Reddit 保存的视频与原图会归档在此处",
                                style = MaterialTheme.typography.bodySmall,
                                color = Ink.secondary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            } else {
                item {
                    GroupTitle(title = "点按卡片直接调用系统相册/播放器查看")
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
}

@Composable
private fun GalleryMediaCard(
    item: DownloadRecord,
    onClick: () -> Unit,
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
            .clickable(onClick = onClick)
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
