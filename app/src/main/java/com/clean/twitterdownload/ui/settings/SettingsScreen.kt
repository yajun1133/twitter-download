package com.clean.twitterdownload.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.clean.twitterdownload.data.local.UserPrefs
import com.clean.twitterdownload.domain.model.SocialPlatform
import com.clean.twitterdownload.ui.components.Chevron
import com.clean.twitterdownload.ui.components.CompactSwitch
import com.clean.twitterdownload.ui.components.FlatCard
import com.clean.twitterdownload.ui.components.GroupTitle
import com.clean.twitterdownload.ui.components.HidingTopBar
import com.clean.twitterdownload.ui.components.IconTile
import com.clean.twitterdownload.ui.components.InsetDivider
import com.clean.twitterdownload.ui.components.ListRow
import com.clean.twitterdownload.ui.components.LocalTabBarInset
import com.clean.twitterdownload.ui.components.PageTopGap
import com.clean.twitterdownload.ui.components.SegmentedControl
import com.clean.twitterdownload.ui.components.StatusBadge
import com.clean.twitterdownload.ui.components.TrailingValue
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.Ink
import com.clean.twitterdownload.ui.theme.StatusSuccess

enum class ThemePreference(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("纯黑深色")
}

@Composable
fun SettingsScreen(
    prefs: UserPrefs,
    onThemeChange: (ThemePreference) -> Unit,
    onAutoClipboardChange: (Boolean) -> Unit,
    onSilentShareChange: (Boolean) -> Unit,
    onSaveCookie: (SocialPlatform, String) -> Unit
) {
    val listState = rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    val bottomInset = LocalTabBarInset.current
    var loginSheetPlatform by remember { mutableStateOf<SocialPlatform?>(null) }

    val themePref = ThemePreference.entries.getOrElse(prefs.themeMode) { ThemePreference.SYSTEM }

    HidingTopBar(
        title = "设置",
        scrolled = scrolled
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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. 外观模式
            item {
                GroupTitle(title = "外观与视觉")
                FlatCard(contentPadding = PaddingValues(16.dp)) {
                    Text(
                        text = "主题色彩",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink.primary,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    SegmentedControl(
                        options = ThemePreference.entries.map { it.label },
                        selected = themePref.ordinal,
                        onSelect = { onThemeChange(ThemePreference.entries[it]) }
                    )
                }
            }

            // 2. 下载与相册归档
            item {
                GroupTitle(title = "下载与相册归档")
                FlatCard {
                    ListRow(
                        title = "打开应用自动检查剪贴板",
                        subtitle = "检测到 X / INS / Threads / Reddit 链接时自动填入输入框",
                        leading = { IconTile(AppIcons.Clipboard) },
                        onClick = { onAutoClipboardChange(!prefs.autoCheckClipboard) },
                        trailing = {
                            CompactSwitch(
                                checked = prefs.autoCheckClipboard,
                                onCheckedChange = onAutoClipboardChange
                            )
                        }
                    )
                    InsetDivider()
                    ListRow(
                        title = "系统分享一键静默最高画质下载",
                        subtitle = "开启后在 X / Reddit 点分享直接入队下载，无需再点确认",
                        leading = { IconTile(AppIcons.Download) },
                        onClick = { onSilentShareChange(!prefs.silentBestDownloadOnShare) },
                        trailing = {
                            CompactSwitch(
                                checked = prefs.silentBestDownloadOnShare,
                                onCheckedChange = onSilentShareChange
                            )
                        }
                    )
                    InsetDivider()
                    ListRow(
                        title = "Reddit 音视频分离自动合流",
                        subtitle = "Android 原生硬件 MediaMuxer 零损耗合成有声 MP4",
                        leading = { IconTile(AppIcons.Merge) },
                        trailing = {
                            StatusBadge("内置已启用", StatusSuccess)
                        }
                    )
                    InsetDivider()
                    ListRow(
                        title = "相册分类存储路径",
                        subtitle = "视频存 Movies/TwitterDownload，图片存 Pictures/TwitterDownload",
                        leading = { IconTile(AppIcons.Folder) },
                        trailing = {
                            TrailingValue("系统相册直存")
                        }
                    )
                }
            }

            // 3. 可选高级功能：本地账号 Cookie（明确告知日常公开内容免登录）
            item {
                GroupTitle(title = "可选进阶 · 私密受限内容本地凭据（日常公开推文免登录）")
                FlatCard {
                    ListRow(
                        title = "X (Twitter) 本地凭据（可选）",
                        subtitle = "公开视频与 NSFW 推文默认免登录直下；仅「关注可见锁推」需要登录",
                        leading = { IconTile(AppIcons.Key) },
                        onClick = { loginSheetPlatform = SocialPlatform.X },
                        trailing = {
                            if (prefs.hasXCookie) {
                                StatusBadge("本机已配置", StatusSuccess)
                            } else {
                                TrailingValue("免登直连中")
                            }
                            Chevron()
                        }
                    )
                    InsetDivider()
                    ListRow(
                        title = "Instagram / Threads 本地凭据（可选）",
                        subtitle = "公开帖子免登录直下；遇到强制登录墙或快拍时可在此登录（双平台共用）",
                        leading = { IconTile(AppIcons.Key) },
                        onClick = { loginSheetPlatform = SocialPlatform.INSTAGRAM },
                        trailing = {
                            if (prefs.hasInsCookie) {
                                StatusBadge("本机已配置", StatusSuccess)
                            } else {
                                TrailingValue("免登直连中")
                            }
                            Chevron()
                        }
                    )
                }
            }

            item {
                Text(
                    text = "Twitter Download v1.0 · 纯净零广告 · 所有数据仅留在本机",
                    style = MaterialTheme.typography.labelMedium,
                    color = Ink.tertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )
            }
        }
    }

    loginSheetPlatform?.let { targetPlatform ->
        val existing = if (targetPlatform == SocialPlatform.X) prefs.hasXCookie else prefs.hasInsCookie
        CookieLoginSheet(
            platform = targetPlatform,
            hasExistingCookie = existing,
            onSaveCookie = { cookie ->
                onSaveCookie(targetPlatform, cookie)
                loginSheetPlatform = null
            },
            onClearCookie = {
                onSaveCookie(targetPlatform, "")
                loginSheetPlatform = null
            },
            onDismiss = { loginSheetPlatform = null }
        )
    }
}
