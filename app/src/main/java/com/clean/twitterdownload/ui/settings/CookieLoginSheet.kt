package com.clean.twitterdownload.ui.settings

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.clean.twitterdownload.domain.model.SocialPlatform
import com.clean.twitterdownload.ui.components.PillButton
import com.clean.twitterdownload.ui.components.PrimaryGraphiteButton
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.AppShapes
import com.clean.twitterdownload.ui.theme.Ink

/**
 * 可选本地安全 WebView 登录弹窗：Cookie 100% 仅保存在用户手机本地，严禁上传任何外部服务器。
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookieLoginSheet(
    platform: SocialPlatform,
    hasExistingCookie: Boolean,
    onSaveCookie: (String) -> Unit,
    onClearCookie: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val loginUrl = when (platform) {
        SocialPlatform.X -> "https://x.com/i/flow/login"
        SocialPlatform.INSTAGRAM -> "https://www.instagram.com/accounts/login/"
        else -> "https://x.com"
    }
    val cookieDomains = when (platform) {
        SocialPlatform.X -> listOf("https://x.com", "https://twitter.com")
        SocialPlatform.INSTAGRAM -> listOf("https://www.instagram.com", "https://instagram.com")
        else -> emptyList()
    }

    var latestCookie by remember { mutableStateOf("") }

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
                .fillMaxHeight(0.88f)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${platform.label} 本地登录（可选）",
                        style = MaterialTheme.typography.titleLarge,
                        color = Ink.primary
                    )
                    Text(
                        text = "凭据仅存于本机沙盒，登录完成后点底部「提取并保存」",
                        style = MaterialTheme.typography.labelMedium,
                        color = Ink.secondary
                    )
                }
                if (hasExistingCookie) {
                    PillButton("清除已存凭据") {
                        val cm = CookieManager.getInstance()
                        cm.removeAllCookies(null)
                        onClearCookie()
                    }
                    Spacer(Modifier.width(6.dp))
                }
                IconButton(onClick = onDismiss) {
                    Icon(AppIcons.Close, contentDescription = "关闭", tint = Ink.secondary)
                }
            }

            Spacer(Modifier.height(10.dp))

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(AppShapes.Card),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                val cm = CookieManager.getInstance()
                                val merged = cookieDomains
                                    .mapNotNull { cm.getCookie(it) }
                                    .joinToString("; ")
                                if (merged.isNotBlank()) {
                                    latestCookie = merged
                                }
                            }
                        }
                        loadUrl(loginUrl)
                    }
                }
            )

            Spacer(Modifier.height(12.dp))

            PrimaryGraphiteButton(
                text = "提取当前登录态并保存在本机",
                onClick = {
                    val cm = CookieManager.getInstance()
                    cm.flush()
                    val merged = cookieDomains
                        .mapNotNull { cm.getCookie(it) }
                        .distinct()
                        .joinToString("; ")
                        .ifBlank { latestCookie }
                    if (merged.isNotBlank()) {
                        onSaveCookie(merged)
                    } else {
                        onDismiss()
                    }
                }
            )
        }
    }
}
