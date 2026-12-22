package com.clean.twitterdownload.data.extractor

import com.clean.twitterdownload.data.local.NetworkClient
import com.clean.twitterdownload.domain.model.ExtractErrorKind
import com.clean.twitterdownload.domain.model.ExtractedMediaItem
import com.clean.twitterdownload.domain.model.ExtractedPost
import com.clean.twitterdownload.domain.model.MediaExtractionException
import com.clean.twitterdownload.domain.model.MediaKind
import com.clean.twitterdownload.domain.model.SocialPlatform
import com.clean.twitterdownload.domain.model.UrlDetector
import com.clean.twitterdownload.domain.model.VideoQualityOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.math.abs

/**
 * 统一多平台媒体直解调度器（默认 100% 免登录直解，仅在私密受限帖时按需附加用户本地 Cookie）。
 */
class SocialMediaExtractor {

    suspend fun extract(
        rawInput: String,
        xCookie: String = "",
        insCookie: String = ""
    ): ExtractedPost = withContext(Dispatchers.IO) {
        val rawUrl = UrlDetector.extractFirstUrl(rawInput)
            ?: throw MediaExtractionException(ExtractErrorKind.UNSUPPORTED_URL, "未检测到有效的网页链接")

        // 先对短链 (t.co / redd.it / instagr.am) 做一次重定向解析拿到真实长链
        val resolvedUrl = resolveShortUrlIfNeeded(rawUrl)
        val platform = UrlDetector.detectPlatform(resolvedUrl)

        try {
            when (platform) {
                SocialPlatform.X -> TwitterNativeExtractor.extract(resolvedUrl, xCookie)
                SocialPlatform.REDDIT -> RedditNativeExtractor.extract(resolvedUrl)
                SocialPlatform.INSTAGRAM -> InstagramNativeExtractor.extract(resolvedUrl, insCookie)
                SocialPlatform.THREADS -> ThreadsNativeExtractor.extract(resolvedUrl, insCookie)
                SocialPlatform.UNKNOWN -> throw MediaExtractionException(
                    ExtractErrorKind.UNSUPPORTED_URL,
                    "暂不支持该域名，仅支持 X、Instagram、Threads 与 Reddit"
                )
            }
        } catch (e: MediaExtractionException) {
            throw e
        } catch (e: IOException) {
            throw MediaExtractionException(
                ExtractErrorKind.NETWORK_UNREACHABLE,
                "网络连接超时，请检查手机 VPN / 代理是否可正常访问 ${platform.label}"
            )
        } catch (e: Exception) {
            throw MediaExtractionException(
                ExtractErrorKind.NO_MEDIA_FOUND,
                "解析异常：${e.message ?: "未知错误"}"
            )
        }
    }

    private fun resolveShortUrlIfNeeded(url: String): String {
        val lower = url.lowercase()
        val isShort = lower.contains("://t.co/") ||
            lower.contains("://redd.it/") ||
            lower.contains("/s/") || // reddit mobile share link /r/.../s/xxxx
            lower.contains("instagr.am/") ||
            lower.contains("instagram.com/share/") ||
            lower.contains("threads.net/t/") ||
            lower.contains("threads.com/t/")
        if (!isShort) return url

        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", NetworkClient.MOBILE_UA)
                .get()
                .build()
            NetworkClient.okHttp.newCall(req).execute().use { resp ->
                resp.request.url.toString()
            }
        }.getOrDefault(url)
    }
}

/**
 * X (Twitter) 免登录多通道高清解析器：
 * 通道 1（若用户主动配了本地 Cookie）：X GraphQL TweetResultByRestId（支持仅关注可见私密锁推）
 * 通道 2（免登录主力，支持 99% 公开推文 + NSFW 敏感视频 + 多清晰度 + 4图混合）：api.fxtwitter.com / api.vxtwitter.com JSON 接口
 * 通道 3（免登录官方兜底）：cdn.syndication.twimg.com 官方嵌入接口
 */
private object TwitterNativeExtractor {
    private val statusIdRegex = Regex("""(?:status|statuses)/(\d+)""", RegexOption.IGNORE_CASE)

    // X Web 官方公开 Bearer Token
    private const val PUBLIC_BEARER =
        "AAAAAAAAAAAAAAAAAAAAANRILgAAAAAAnNwIzUejRCOuH5E6I8xnZz4puTs%3D1Zv7ttfk8LF81IUq16cHjhLTvJu4FA33AGWWjCpTnA"

    fun extract(url: String, xCookie: String): ExtractedPost {
        val tweetId = statusIdRegex.find(url)?.groupValues?.getOrNull(1)
            ?: throw MediaExtractionException(ExtractErrorKind.UNSUPPORTED_URL, "无法从链接中识别推文 ID")

        // 1. 若用户本地配置了 Cookie，优先尝试带 Cookie 的官方 GraphQL（可解私密锁推）
        if (xCookie.contains("auth_token=") && xCookie.contains("ct0=")) {
            runCatching { extractViaAuthenticatedGraphQl(url, tweetId, xCookie) }
                .getOrNull()?.let { return it }
        }

        // 2. 免登录主力通道 A：FxTwitter 公开 API（原生返回完整多码率 variants、4K 原图以及 NSFW 公开推文，零广告零鉴权）
        runCatching { extractViaFxTwitter(url, tweetId) }
            .getOrNull()?.let { return it }

        // 3. 免登录官方通道 B：Twitter Syndication CDN 官方接口
        runCatching { extractViaSyndication(url, tweetId) }
            .getOrNull()?.let { return it }

        // 4. 免登录通道 C：VxTwitter 镜像兜底
        runCatching { extractViaVxTwitter(url, tweetId) }
            .getOrNull()?.let { return it }

        throw MediaExtractionException(
            kind = if (xCookie.isBlank()) ExtractErrorKind.AUTH_REQUIRED else ExtractErrorKind.NO_MEDIA_FOUND,
            message = if (xCookie.isBlank()) {
                "该推文可能不包含媒体，或属于私密锁推（可在设置中登录本地账号重试）"
            } else {
                "该推文不包含可下载的视频或图片"
            }
        )
    }

    private fun extractViaFxTwitter(sourceUrl: String, tweetId: String): ExtractedPost {
        val apiUrl = "https://api.fxtwitter.com/status/$tweetId"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", "TwitterDownloadAndroid/1.0")
            .get()
            .build()

        val body = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(body)
        if (root.optInt("code") != 200) error("code != 200")
        val tweet = root.getJSONObject("tweet")
        val authorObj = tweet.optJSONObject("author")
        val authorName = authorObj?.optString("name")?.ifBlank { "X User" } ?: "X User"
        val screenName = authorObj?.optString("screen_name")?.ifBlank { "x" } ?: "x"
        val text = tweet.optString("text", "")

        val mediaObj = tweet.optJSONObject("media")
            ?: throw MediaExtractionException(ExtractErrorKind.NO_MEDIA_FOUND, "该推文为纯文字推文，不包含视频或图片")

        val items = mutableListOf<ExtractedMediaItem>()
        val allArr = mediaObj.optJSONArray("all")
        if (allArr != null && allArr.length() > 0) {
            for (i in 0 until allArr.length()) {
                val m = allArr.getJSONObject(i)
                val type = m.optString("type")
                val idx = i + 1
                if (type == "photo") {
                    val rawImg = m.optString("url")
                    val origUrl = toTwitterOrigImageUrl(rawImg)
                    val w = m.optInt("width", 0)
                    val h = m.optInt("height", 0)
                    val dim = if (w > 0 && h > 0) "${w}×${h}" else "4K 原图"
                    items.add(
                        ExtractedMediaItem(
                            id = "${tweetId}_img_$idx",
                            index = idx,
                            title = if (allArr.length() > 1) "图片 P$idx · 原图" else "推文原图",
                            kind = MediaKind.IMAGE,
                            thumbnailUrl = rawImg,
                            subtitle = dim,
                            directImageUrl = origUrl,
                            suggestedFileName = "X_${screenName}_${tweetId}_$idx.jpg"
                        )
                    )
                } else if (type == "video" || type == "gif") {
                    val thumb = m.optString("thumbnail_url")
                    val durationSec = m.optDouble("duration", 0.0).toInt()
                    val variants = parseTwitterFormatsArray(m.optJSONArray("formats"), m.optString("url"), m.optInt("width"), m.optInt("height"))
                    val kind = if (type == "gif") MediaKind.GIF else MediaKind.VIDEO
                    val durText = if (durationSec > 0) formatSeconds(durationSec) else kind.label
                    val bestRes = variants.firstOrNull()?.label ?: "高清"
                    items.add(
                        ExtractedMediaItem(
                            id = "${tweetId}_vid_$idx",
                            index = idx,
                            title = if (kind == MediaKind.GIF) "动图 P$idx · 循环 MP4" else "推文视频${if (allArr.length() > 1) " P$idx" else ""}",
                            kind = kind,
                            thumbnailUrl = thumb.ifBlank { null },
                            subtitle = "$durText · $bestRes",
                            videoVariants = variants,
                            suggestedFileName = "X_${screenName}_${tweetId}_$idx.mp4"
                        )
                    )
                }
            }
        }

        if (items.isEmpty()) error("No media parsed from fxtwitter")
        return ExtractedPost(
            postId = tweetId,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.X,
            authorName = authorName,
            authorHandle = "@$screenName",
            textSnippet = text.ifBlank { "来自 @$screenName 的媒体推文" },
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }

    private fun extractViaSyndication(sourceUrl: String, tweetId: String): ExtractedPost {
        val token = ((tweetId.toDouble() / 1e15) * Math.PI).toString()
            .replace("0.", "")
            .replace(".", "")
            .take(10)
        val synUrl = "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&lang=zh&token=$token"
        val req = Request.Builder()
            .url(synUrl)
            .header("User-Agent", NetworkClient.DESKTOP_UA)
            .get()
            .build()

        val body = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Syndication HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(body)
        val user = root.optJSONObject("user")
        val authorName = user?.optString("name") ?: "X User"
        val screenName = user?.optString("screen_name") ?: "x"
        val text = root.optString("text", "")
        val mediaDetails = root.optJSONArray("mediaDetails") ?: error("No mediaDetails")

        val items = parseTwitterMediaEntities(tweetId, screenName, mediaDetails)
        if (items.isEmpty()) error("Empty syndication items")

        return ExtractedPost(
            postId = tweetId,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.X,
            authorName = authorName,
            authorHandle = "@$screenName",
            textSnippet = text.ifBlank { "来自 @$screenName 的推文" },
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }

    private fun extractViaVxTwitter(sourceUrl: String, tweetId: String): ExtractedPost {
        val req = Request.Builder()
            .url("https://api.vxtwitter.com/Twitter/status/$tweetId")
            .header("User-Agent", "TwitterDownloadAndroid/1.0")
            .get()
            .build()
        val body = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("vx HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(body)
        val authorName = root.optString("user_name", "X User")
        val screenName = root.optString("user_screen_name", "x")
        val text = root.optString("text", "")
        val extArr = root.optJSONArray("media_extended") ?: error("No media_extended")

        val items = mutableListOf<ExtractedMediaItem>()
        for (i in 0 until extArr.length()) {
            val m = extArr.getJSONObject(i)
            val idx = i + 1
            val type = m.optString("type")
            val mediaUrl = m.optString("url")
            if (type == "image") {
                items.add(
                    ExtractedMediaItem(
                        id = "${tweetId}_vx_img_$idx",
                        index = idx,
                        title = if (extArr.length() > 1) "图片 P$idx · 原图" else "推文原图",
                        kind = MediaKind.IMAGE,
                        thumbnailUrl = mediaUrl,
                        subtitle = "高清原图",
                        directImageUrl = toTwitterOrigImageUrl(mediaUrl),
                        suggestedFileName = "X_${screenName}_${tweetId}_$idx.jpg"
                    )
                )
            } else {
                val thumb = m.optString("thumbnail_url")
                val kind = if (type == "gif") MediaKind.GIF else MediaKind.VIDEO
                items.add(
                    ExtractedMediaItem(
                        id = "${tweetId}_vx_vid_$idx",
                        index = idx,
                        title = if (kind == MediaKind.GIF) "动图 P$idx" else "推文视频",
                        kind = kind,
                        thumbnailUrl = thumb.ifBlank { null },
                        subtitle = "高清直链",
                        videoVariants = listOf(
                            VideoQualityOption("最高画质", 0, 0, 0L, mediaUrl)
                        ),
                        suggestedFileName = "X_${screenName}_${tweetId}_$idx.mp4"
                    )
                )
            }
        }
        if (items.isEmpty()) error("Empty vx items")
        return ExtractedPost(
            postId = tweetId,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.X,
            authorName = authorName,
            authorHandle = "@$screenName",
            textSnippet = text,
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }

    private fun extractViaAuthenticatedGraphQl(sourceUrl: String, tweetId: String, cookie: String): ExtractedPost {
        val ct0 = Regex("""ct0=([^;]+)""").find(cookie)?.groupValues?.getOrNull(1)?.trim()
            ?: error("Missing ct0")
        val variables = JSONObject().apply {
            put("tweetId", tweetId)
            put("withCommunity", false)
            put("includePromotedContent", false)
            put("withVoice", false)
        }.toString()
        val features = JSONObject().apply {
            put("creator_subscriptions_tweet_preview_api_enabled", true)
            put("tweetypie_unmention_optimization_enabled", true)
            put("responsive_web_edit_tweet_api_enabled", true)
            put("graphql_is_translatable_rweb_tweet_is_translatable_enabled", true)
            put("view_counts_everywhere_api_enabled", true)
            put("longform_notetweets_consumption_enabled", true)
            put("freedom_of_speech_not_reach_fetch_enabled", true)
            put("standardized_nudges_misinfo", true)
            put("tweet_with_visibility_results_prefer_gql_limited_actions_policy_enabled", true)
            put("longform_notetweets_rich_text_read_enabled", true)
            put("longform_notetweets_inline_media_enabled", true)
            put("responsive_web_Enhance_cards_enabled", false)
        }.toString()

        val httpUrl = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host("x.com")
            .addPathSegments("i/api/graphql/0hWvDhmW8YQ-S_ib3azIrw/TweetResultByRestId")
            .addQueryParameter("variables", variables)
            .addQueryParameter("features", features)
            .build()

        val req = Request.Builder()
            .url(httpUrl)
            .header("User-Agent", NetworkClient.DESKTOP_UA)
            .header("Authorization", "Bearer $PUBLIC_BEARER")
            .header("x-csrf-token", ct0)
            .header("x-twitter-active-user", "yes")
            .header("x-twitter-auth-type", "OAuth2Session")
            .header("Cookie", cookie)
            .get()
            .build()

        val body = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("GQL HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val root = JSONObject(body)
        var result = root.optJSONObject("data")
            ?.optJSONObject("tweetResult")
            ?.optJSONObject("result") ?: error("No GQL result")
        if (result.optString("__typename") == "TweetWithVisibilityResults") {
            result = result.getJSONObject("tweet")
        }
        val legacy = result.getJSONObject("legacy")
        val userLegacy = result.optJSONObject("core")
            ?.optJSONObject("user_results")
            ?.optJSONObject("result")
            ?.optJSONObject("legacy")
        val authorName = userLegacy?.optString("name") ?: "X User"
        val screenName = userLegacy?.optString("screen_name") ?: "x"
        val fullText = legacy.optString("full_text", "")
        val mediaArr = legacy.optJSONObject("extended_entities")?.optJSONArray("media")
            ?: error("No extended_entities")

        val items = parseTwitterMediaEntities(tweetId, screenName, mediaArr)
        if (items.isEmpty()) error("Empty GQL media")
        return ExtractedPost(
            postId = tweetId,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.X,
            authorName = authorName,
            authorHandle = "@$screenName",
            textSnippet = fullText,
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }

    private fun parseTwitterMediaEntities(
        tweetId: String,
        screenName: String,
        mediaArr: JSONArray
    ): List<ExtractedMediaItem> {
        val items = mutableListOf<ExtractedMediaItem>()
        for (i in 0 until mediaArr.length()) {
            val m = mediaArr.getJSONObject(i)
            val idx = i + 1
            val type = m.optString("type")
            val mediaUrlHttps = m.optString("media_url_https")
            if (type == "photo") {
                items.add(
                    ExtractedMediaItem(
                        id = "${tweetId}_ent_img_$idx",
                        index = idx,
                        title = if (mediaArr.length() > 1) "图片 P$idx · 原图" else "推文原图",
                        kind = MediaKind.IMAGE,
                        thumbnailUrl = mediaUrlHttps,
                        subtitle = "4K 原画直链",
                        directImageUrl = toTwitterOrigImageUrl(mediaUrlHttps),
                        suggestedFileName = "X_${screenName}_${tweetId}_$idx.jpg"
                    )
                )
            } else if (type == "video" || type == "animated_gif") {
                val videoInfo = m.optJSONObject("video_info")
                val durationMs = videoInfo?.optLong("duration_millis", 0L) ?: 0L
                val variantsArr = videoInfo?.optJSONArray("variants")
                val variants = parseOfficialVariants(variantsArr)
                if (variants.isNotEmpty()) {
                    val kind = if (type == "animated_gif") MediaKind.GIF else MediaKind.VIDEO
                    val durStr = if (durationMs > 0) formatSeconds((durationMs / 1000).toInt()) else kind.label
                    items.add(
                        ExtractedMediaItem(
                            id = "${tweetId}_ent_vid_$idx",
                            index = idx,
                            title = if (kind == MediaKind.GIF) "动图 P$idx · MP4" else "推文视频${if (mediaArr.length() > 1) " P$idx" else ""}",
                            kind = kind,
                            thumbnailUrl = mediaUrlHttps.ifBlank { null },
                            subtitle = "$durStr · ${variants.first().label}",
                            videoVariants = variants,
                            suggestedFileName = "X_${screenName}_${tweetId}_$idx.mp4"
                        )
                    )
                }
            }
        }
        return items
    }

    private fun parseOfficialVariants(variantsArr: JSONArray?): List<VideoQualityOption> {
        if (variantsArr == null) return emptyList()
        val list = mutableListOf<VideoQualityOption>()
        for (i in 0 until variantsArr.length()) {
            val v = variantsArr.getJSONObject(i)
            if (v.optString("content_type") != "video/mp4") continue
            val url = v.optString("url")
            if (url.isBlank()) continue
            val bitrate = v.optLong("bitrate", 0L)
            val (w, h) = extractResolutionFromUrl(url)
            val shortSide = minOf(w, h).takeIf { it > 0 }
            val label = when {
                shortSide != null -> "${shortSide}p"
                bitrate > 2_000_000 -> "1080p"
                bitrate > 800_000 -> "720p"
                else -> "标清"
            }
            list.add(VideoQualityOption(label, w, h, bitrate, url))
        }
        return list.sortedByDescending { it.bitrate.coerceAtLeast((it.width * it.height).toLong()) }
            .distinctBy { it.label }
    }

    private fun parseTwitterFormatsArray(
        formatsArr: JSONArray?,
        fallbackUrl: String,
        fallbackW: Int,
        fallbackH: Int
    ): List<VideoQualityOption> {
        val list = mutableListOf<VideoQualityOption>()
        if (formatsArr != null) {
            for (i in 0 until formatsArr.length()) {
                val f = formatsArr.getJSONObject(i)
                val container = f.optString("container")
                val url = f.optString("url")
                if (url.isBlank()) continue
                if (container != "mp4" && !url.contains(".mp4")) continue
                val bitrate = f.optLong("bitrate", 0L)
                val (w, h) = extractResolutionFromUrl(url)
                val shortSide = minOf(w, h).takeIf { it > 0 }
                val label = when {
                    shortSide != null -> "${shortSide}p"
                    bitrate >= 2_000_000 -> "1080p"
                    bitrate >= 800_000 -> "720p"
                    bitrate > 0 -> "480p"
                    else -> "原画"
                }
                list.add(VideoQualityOption(label, w, h, bitrate, url))
            }
        }
        if (list.isEmpty() && fallbackUrl.isNotBlank()) {
            val shortSide = minOf(fallbackW, fallbackH).takeIf { it > 0 }
            val label = if (shortSide != null) "${shortSide}p 原画" else "最高画质"
            list.add(VideoQualityOption(label, fallbackW, fallbackH, Long.MAX_VALUE, fallbackUrl))
        }
        return list.sortedByDescending { it.bitrate.coerceAtLeast((it.width * it.height).toLong()) }
            .distinctBy { it.label }
    }

    private fun extractResolutionFromUrl(url: String): Pair<Int, Int> {
        val m = Regex("""/(\d{2,4})x(\d{2,4})/""").find(url)
        val w = m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val h = m?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        return w to h
    }

    private fun toTwitterOrigImageUrl(url: String): String {
        if (!url.contains("twimg.com")) return url
        val base = url.substringBefore("?")
        val ext = when {
            base.endsWith(".png", true) -> "png"
            base.endsWith(".webp", true) -> "webp"
            else -> "jpg"
        }
        val stripped = base.substringBeforeLast(".")
        return "$stripped?format=$ext&name=orig"
    }
}

/**
 * Reddit 100% 免登录直解器：
 * 请求帖子 .json 接口，自动支持：
 * 1. v.redd.it DASH 视频 + 自动探测 DASH MPD 真实独立音轨地址（供 MediaMuxer 硬件无损合成有声 MP4）
 * 2. Gallery 多图画廊帖子
 * 3. 单图 / GIF / 跨帖引用 (crosspost_parent_list)
 */
private object RedditNativeExtractor {
    fun extract(resolvedUrl: String): ExtractedPost {
        val cleanPath = resolvedUrl.substringBefore("?").trimEnd('/')
        val jsonUrl = if (cleanPath.endsWith(".json")) cleanPath else "$cleanPath.json?raw_json=1"

        val req = Request.Builder()
            .url(jsonUrl)
            .header("User-Agent", "android:com.clean.twitterdownload:v1.0 (by /u/clean_reader)")
            .header("Accept", "application/json")
            .get()
            .build()

        val body = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw MediaExtractionException(
                    ExtractErrorKind.NO_MEDIA_FOUND,
                    "Reddit 接口返回 HTTP ${resp.code}，请确认帖子为公开链接"
                )
            }
            resp.body?.string().orEmpty()
        }

        val arr = JSONArray(body)
        var postData = arr.getJSONObject(0)
            .getJSONObject("data")
            .getJSONArray("children")
            .getJSONObject(0)
            .getJSONObject("data")

        // 若是转发帖 (Crosspost)，钻取源帖媒体数据
        val crossList = postData.optJSONArray("crosspost_parent_list")
        if (crossList != null && crossList.length() > 0 && !hasDirectMedia(postData)) {
            postData = crossList.getJSONObject(0)
        }

        val postId = postData.optString("id", "reddit")
        val subreddit = postData.optString("subreddit_name_prefixed", "r/reddit")
        val author = postData.optString("author", "redditor")
        val title = postData.optString("title", "Reddit Post")
        val previewThumb = postData.optJSONObject("preview")
            ?.optJSONArray("images")
            ?.optJSONObject(0)
            ?.optJSONObject("source")
            ?.optString("url")
            ?.replace("&amp;", "&")

        val items = mutableListOf<ExtractedMediaItem>()

        // Case A: Reddit 托管视频 (v.redd.it DASH 音视频分离流)
        val redditVideo = postData.optJSONObject("secure_media")?.optJSONObject("reddit_video")
            ?: postData.optJSONObject("media")?.optJSONObject("reddit_video")
            ?: postData.optJSONObject("preview")?.optJSONObject("reddit_video_preview")

        if (redditVideo != null) {
            val fallbackUrl = redditVideo.optString("fallback_url").substringBefore("?")
            val dashMpdUrl = redditVideo.optString("dash_url").replace("&amp;", "&")
            val isGif = redditVideo.optBoolean("is_gif", false)
            val duration = redditVideo.optInt("duration", 0)
            val height = redditVideo.optInt("height", 1080)
            val width = redditVideo.optInt("width", 1920)
            val baseVideoDir = fallbackUrl.substringBeforeLast("/")

            val variants = parseRedditDashVariants(dashMpdUrl, baseVideoDir, fallbackUrl, width, height, isGif)
            items.add(
                ExtractedMediaItem(
                    id = "${postId}_rvid_1",
                    index = 1,
                    title = if (isGif) "Reddit 动图 · MP4" else "Reddit 视频${if (variants.firstOrNull()?.audioUrl != null) " (含独立音轨自动合流)" else ""}",
                    kind = if (isGif) MediaKind.GIF else MediaKind.VIDEO,
                    thumbnailUrl = previewThumb,
                    subtitle = "${if (duration > 0) formatSeconds(duration) else "DASH"} · ${variants.first().label}",
                    videoVariants = variants,
                    suggestedFileName = "Reddit_${author}_${postId}.mp4"
                )
            )
        }

        // Case B: Reddit 多图画廊 (is_gallery + gallery_data + media_metadata)
        if (items.isEmpty() && postData.optBoolean("is_gallery", false)) {
            val mediaMeta = postData.optJSONObject("media_metadata")
            val galleryItems = postData.optJSONObject("gallery_data")?.optJSONArray("items")
            if (mediaMeta != null) {
                val orderedIds = mutableListOf<String>()
                if (galleryItems != null) {
                    for (i in 0 until galleryItems.length()) {
                        orderedIds.add(galleryItems.getJSONObject(i).optString("media_id"))
                    }
                } else {
                    mediaMeta.keys().forEach { orderedIds.add(it) }
                }

                orderedIds.forEachIndexed { idx, mediaId ->
                    val meta = mediaMeta.optJSONObject(mediaId) ?: return@forEachIndexed
                    val sObj = meta.optJSONObject("s") ?: return@forEachIndexed
                    val imgUrl = (sObj.optString("u").ifBlank { sObj.optString("gif") })
                        .replace("&amp;", "&")
                    if (imgUrl.isNotBlank()) {
                        val w = sObj.optInt("x", 0)
                        val h = sObj.optInt("y", 0)
                        val isGif = sObj.optString("gif").isNotBlank()
                        val ext = if (isGif) "gif" else "jpg"
                        items.add(
                            ExtractedMediaItem(
                                id = "${postId}_gal_${idx + 1}",
                                index = idx + 1,
                                title = "画廊图片 P${idx + 1}",
                                kind = MediaKind.IMAGE,
                                thumbnailUrl = imgUrl,
                                subtitle = if (w > 0 && h > 0) "${w}×${h}" else "原图",
                                directImageUrl = imgUrl,
                                suggestedFileName = "Reddit_${author}_${postId}_${idx + 1}.$ext"
                            )
                        )
                    }
                }
            }
        }

        // Case C: 单张直链图片 (i.redd.it / i.imgur.com)
        if (items.isEmpty()) {
            val directUrl = postData.optString("url_overridden_by_dest")
                .ifBlank { postData.optString("url") }
                .replace("&amp;", "&")
            val lower = directUrl.lowercase()
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
                lower.endsWith(".webp") || lower.endsWith(".gif") || lower.contains("i.redd.it/")
            ) {
                val ext = if (lower.endsWith(".png")) "png" else if (lower.endsWith(".gif")) "gif" else "jpg"
                items.add(
                    ExtractedMediaItem(
                        id = "${postId}_img_1",
                        index = 1,
                        title = "帖子原图",
                        kind = MediaKind.IMAGE,
                        thumbnailUrl = previewThumb ?: directUrl,
                        subtitle = "原画直链",
                        directImageUrl = directUrl,
                        suggestedFileName = "Reddit_${author}_${postId}.$ext"
                    )
                )
            } else if (lower.endsWith(".mp4") || lower.endsWith(".gifv")) {
                val mp4Url = directUrl.replace(".gifv", ".mp4")
                items.add(
                    ExtractedMediaItem(
                        id = "${postId}_mp4_1",
                        index = 1,
                        title = "帖子视频",
                        kind = MediaKind.VIDEO,
                        thumbnailUrl = previewThumb,
                        subtitle = "MP4 直链",
                        videoVariants = listOf(VideoQualityOption("原画", 0, 0, 0L, mp4Url)),
                        suggestedFileName = "Reddit_${author}_${postId}.mp4"
                    )
                )
            }
        }

        if (items.isEmpty()) {
            throw MediaExtractionException(ExtractErrorKind.NO_MEDIA_FOUND, "该 Reddit 帖子不包含可下载的视频或图片")
        }

        return ExtractedPost(
            postId = postId,
            sourceUrl = resolvedUrl,
            platform = SocialPlatform.REDDIT,
            authorName = subreddit,
            authorHandle = "u/$author",
            textSnippet = title,
            coverUrl = items.firstOrNull()?.thumbnailUrl ?: previewThumb,
            items = items
        )
    }

    private fun hasDirectMedia(data: JSONObject): Boolean {
        return data.optJSONObject("secure_media")?.optJSONObject("reddit_video") != null ||
            data.optBoolean("is_gallery", false) ||
            data.optString("url_overridden_by_dest").contains("i.redd.it")
    }

    /**
     * 解析 Reddit DASHPlaylist.mpd XML，精确提取所有真实存在的视频分辨率文件与最高音质音频文件。
     */
    private fun parseRedditDashVariants(
        dashMpdUrl: String,
        baseDir: String,
        fallbackVideoUrl: String,
        fallbackW: Int,
        fallbackH: Int,
        isGif: Boolean
    ): List<VideoQualityOption> {
        var bestAudioUrl: String? = null
        val videoOptions = mutableListOf<VideoQualityOption>()

        if (dashMpdUrl.isNotBlank() && baseDir.startsWith("http")) {
            runCatching {
                val req = Request.Builder()
                    .url(dashMpdUrl)
                    .header("User-Agent", NetworkClient.MOBILE_UA)
                    .get()
                    .build()
                val mpdXml = NetworkClient.okHttp.newCall(req).execute().use { it.body?.string().orEmpty() }
                // 提取所有 <BaseURL>xxx.mp4</BaseURL>
                val baseUrls = Regex("""<BaseURL>([^<]+)</BaseURL>""")
                    .findAll(mpdXml)
                    .map { it.groupValues[1].trim() }
                    .toList()

                // 寻找最高码率音频轨（例如 DASH_AUDIO_128.mp4 / DASH_AUDIO_64.mp4 / DASH_audio.mp4 / CMAF_AUDIO_128.mp4）
                if (!isGif) {
                    val audioCandidates = baseUrls.filter { it.contains("audio", ignoreCase = true) }
                    val chosenAudio = audioCandidates.maxByOrNull { name ->
                        Regex("""(\d+)""").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 96
                    }
                    if (chosenAudio != null) {
                        bestAudioUrl = "$baseDir/$chosenAudio"
                    }
                }

                // 寻找视频轨（例如 DASH_1080.mp4 / DASH_720.mp4 / CMAF_1080.mp4）
                val videoCandidates = baseUrls.filter {
                    !it.contains("audio", ignoreCase = true) && it.endsWith(".mp4", ignoreCase = true)
                }
                videoCandidates.forEach { fileName ->
                    val res = Regex("""(\d{3,4})""").find(fileName)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val label = if (res > 0) "${res}p" else "原画"
                    videoOptions.add(
                        VideoQualityOption(
                            label = label,
                            width = 0,
                            height = res,
                            bitrate = res.toLong(),
                            videoUrl = "$baseDir/$fileName",
                            audioUrl = bestAudioUrl
                        )
                    )
                }
            }
        }

        if (videoOptions.isEmpty()) {
            val shortSide = minOf(fallbackW, fallbackH).takeIf { it > 0 } ?: fallbackH
            videoOptions.add(
                VideoQualityOption(
                    label = if (shortSide > 0) "${shortSide}p 原画" else "最高画质",
                    width = fallbackW,
                    height = fallbackH,
                    bitrate = shortSide.toLong(),
                    videoUrl = fallbackVideoUrl,
                    audioUrl = bestAudioUrl
                )
            )
        }

        return videoOptions.sortedByDescending { it.height.coerceAtLeast(1) }
            .distinctBy { it.label }
    }
}

/**
 * Instagram 轻量原生解析器：
 * 通道 1（免登录公开 Reels / 单图 / 轮播）：请求公开 Embed Captioned 页面与页面内嵌 JSON 数据，无需账号即可抓公开帖！
 * 通道 2（若携带本地 Cookie）：请求 Instagram Web API / 页面 JSON，可解受限轮播与高清原片。
 */
private object InstagramNativeExtractor {
    private val shortcodeRegex =
        Regex("""instagram\.com/(?:[^/]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)

    fun extract(url: String, insCookie: String): ExtractedPost {
        val shortcode = shortcodeRegex.find(url)?.groupValues?.getOrNull(1)
            ?: throw MediaExtractionException(ExtractErrorKind.UNSUPPORTED_URL, "无法从该 Instagram 链接识别帖子 ID")

        // 1. 若用户配置了本地 Instagram Cookie，优先调用带 Cookie 的高清详情接口
        if (insCookie.contains("sessionid=")) {
            runCatching { extractWithCookie(url, shortcode, insCookie) }
                .getOrNull()?.let { return it }
        }

        // 2. 免登录公开通道 A：请求公开 Embed 页面（解析 xdt_shortcode_media / video_url / display_url）
        runCatching { extractViaPublicEmbed(url, shortcode) }
            .getOrNull()?.let { return it }

        // 3. 免登录公开通道 B：Instagram GraphQL 公开 doc_id 查询
        runCatching { extractViaPublicGraphQl(url, shortcode) }
            .getOrNull()?.let { return it }

        throw MediaExtractionException(
            kind = ExtractErrorKind.AUTH_REQUIRED,
            message = if (insCookie.isBlank()) {
                "该 Instagram 帖子受登录墙保护，可在「设置 › Instagram 账号授权」本地登录后下载"
            } else {
                "未能提取到该 Instagram 帖子的媒体资源"
            }
        )
    }

    private fun extractViaPublicEmbed(sourceUrl: String, shortcode: String): ExtractedPost {
        val embedUrl = "https://www.instagram.com/p/$shortcode/embed/captioned/"
        val req = Request.Builder()
            .url(embedUrl)
            .header("User-Agent", NetworkClient.DESKTOP_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
            .build()

        val html = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Embed HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }

        // 尝试从 Embed HTML 中提取 contextJSON 数据块（包含完整轮播和多图/视频直链）
        val contextMatch = Regex("""window\.__additionalDataLoaded\([^,]+,\s*(\{.*?\})\);</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.getOrNull(1)
            ?: Regex(""""shortcode_media"\s*:\s*(\{.*\})\s*\}\s*\}""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.getOrNull(1)

        if (contextMatch != null) {
            runCatching {
                val json = JSONObject(contextMatch)
                val media = json.optJSONObject("shortcode_media") ?: json
                return parseShortcodeMediaJson(sourceUrl, shortcode, media)
            }.getOrNull()?.let { return it }
        }

        // 从转义的 JSON 字符串或 HTML 标签中直接抓取 video_url / EmbeddedMediaImage
        val unescaped = html
            .replace("""\/""", "/")
            .replace("""\u0026""", "&")
            .replace("&amp;", "&")

        val username = Regex("""class="UsernameText"[^>]*>([^<]+)<""").find(unescaped)?.groupValues?.getOrNull(1)
            ?: Regex(""""username"\s*:\s*"([^"]+)"""").find(unescaped)?.groupValues?.getOrNull(1)
            ?: "instagram"

        val caption = Regex("""class="Caption"[^>]*>.*?</a[^>]*>\s*([^<]+)""", RegexOption.DOT_MATCHES_ALL)
            .find(unescaped)?.groupValues?.getOrNull(1)?.trim()
            ?: "Instagram Post ($shortcode)"

        val items = mutableListOf<ExtractedMediaItem>()

        // 检查是否有 video_url
        val videoUrls = Regex(""""video_url"\s*:\s*"(https://[^"]+)"""")
            .findAll(unescaped)
            .map { it.groupValues[1] }
            .distinct()
            .toList()

        val displayUrls = Regex(""""display_url"\s*:\s*"(https://[^"]+)"""")
            .findAll(unescaped)
            .map { it.groupValues[1] }
            .distinct()
            .toList()

        if (videoUrls.isNotEmpty()) {
            videoUrls.forEachIndexed { idx, vUrl ->
                val thumb = displayUrls.getOrNull(idx) ?: displayUrls.firstOrNull()
                items.add(
                    ExtractedMediaItem(
                        id = "${shortcode}_igvid_${idx + 1}",
                        index = idx + 1,
                        title = if (videoUrls.size > 1) "Reels 视频 P${idx + 1}" else "Instagram 视频",
                        kind = MediaKind.VIDEO,
                        thumbnailUrl = thumb,
                        subtitle = "原画 MP4 直链",
                        videoVariants = listOf(VideoQualityOption("原画高清", 0, 0, 0L, vUrl)),
                        suggestedFileName = "INS_${username}_${shortcode}_${idx + 1}.mp4"
                    )
                )
            }
        } else if (displayUrls.isNotEmpty()) {
            displayUrls.forEachIndexed { idx, imgUrl ->
                items.add(
                    ExtractedMediaItem(
                        id = "${shortcode}_igimg_${idx + 1}",
                        index = idx + 1,
                        title = if (displayUrls.size > 1) "图片 P${idx + 1}" else "Instagram 原图",
                        kind = MediaKind.IMAGE,
                        thumbnailUrl = imgUrl,
                        subtitle = "高清原图",
                        directImageUrl = imgUrl,
                        suggestedFileName = "INS_${username}_${shortcode}_${idx + 1}.jpg"
                    )
                )
            }
        } else {
            // 最后尝试抓取 class="EmbeddedMediaImage" 的 src
            val embedImg = Regex("""class="EmbeddedMediaImage"[^>]+src="(https://[^"]+)"""")
                .find(unescaped)?.groupValues?.getOrNull(1)
            if (!embedImg.isNullOrBlank() && !html.contains("WatchOnInstagram")) {
                items.add(
                    ExtractedMediaItem(
                        id = "${shortcode}_igembed_1",
                        index = 1,
                        title = "Instagram 原图",
                        kind = MediaKind.IMAGE,
                        thumbnailUrl = embedImg,
                        subtitle = "原图直链",
                        directImageUrl = embedImg,
                        suggestedFileName = "INS_${username}_${shortcode}_1.jpg"
                    )
                )
            }
        }

        if (items.isEmpty()) error("Embed blocked or video hidden behind login")

        return ExtractedPost(
            postId = shortcode,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.INSTAGRAM,
            authorName = username,
            authorHandle = "@$username",
            textSnippet = caption,
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }

    private fun extractViaPublicGraphQl(sourceUrl: String, shortcode: String): ExtractedPost {
        val variables = JSONObject().put("shortcode", shortcode).toString()
        val formBody = okhttp3.FormBody.Builder()
            .add("variables", variables)
            .add("doc_id", "8845758582119845")
            .build()

        val req = Request.Builder()
            .url("https://www.instagram.com/graphql/query")
            .header("User-Agent", NetworkClient.DESKTOP_UA)
            .header("X-IG-App-ID", "936619743392459")
            .header("Referer", "https://www.instagram.com/p/$shortcode/")
            .post(formBody)
            .build()

        val body = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("IG GQL HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val media = JSONObject(body)
            .getJSONObject("data")
            .getJSONObject("xdt_shortcode_media")
        return parseShortcodeMediaJson(sourceUrl, shortcode, media)
    }

    private fun extractWithCookie(sourceUrl: String, shortcode: String, cookie: String): ExtractedPost {
        val variables = JSONObject().put("shortcode", shortcode).toString()
        val formBody = okhttp3.FormBody.Builder()
            .add("variables", variables)
            .add("doc_id", "8845758582119845")
            .build()
        val csrf = Regex("""csrftoken=([^;]+)""").find(cookie)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        val req = Request.Builder()
            .url("https://www.instagram.com/graphql/query")
            .header("User-Agent", NetworkClient.DESKTOP_UA)
            .header("X-IG-App-ID", "936619743392459")
            .header("X-CSRFToken", csrf)
            .header("Cookie", cookie)
            .post(formBody)
            .build()

        val body = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("IG Auth HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val media = JSONObject(body)
            .getJSONObject("data")
            .getJSONObject("xdt_shortcode_media")
        return parseShortcodeMediaJson(sourceUrl, shortcode, media)
    }

    private fun parseShortcodeMediaJson(
        sourceUrl: String,
        shortcode: String,
        media: JSONObject
    ): ExtractedPost {
        val owner = media.optJSONObject("owner")
        val username = owner?.optString("username") ?: "instagram"
        val fullName = owner?.optString("full_name")?.ifBlank { username } ?: username
        val caption = media.optJSONObject("edge_media_to_caption")
            ?.optJSONArray("edges")
            ?.optJSONObject(0)
            ?.optJSONObject("node")
            ?.optString("text")
            ?: "Instagram Post"

        val items = mutableListOf<ExtractedMediaItem>()
        val sidecar = media.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges")
        if (sidecar != null && sidecar.length() > 0) {
            for (i in 0 until sidecar.length()) {
                val node = sidecar.getJSONObject(i).getJSONObject("node")
                parseSingleIgNode(shortcode, username, node, i + 1, sidecar.length())?.let { items.add(it) }
            }
        } else {
            parseSingleIgNode(shortcode, username, media, 1, 1)?.let { items.add(it) }
        }

        if (items.isEmpty()) error("No IG items in shortcode_media")
        return ExtractedPost(
            postId = shortcode,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.INSTAGRAM,
            authorName = fullName,
            authorHandle = "@$username",
            textSnippet = caption,
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }

    private fun parseSingleIgNode(
        shortcode: String,
        username: String,
        node: JSONObject,
        index: Int,
        total: Int
    ): ExtractedMediaItem? {
        val isVideo = node.optBoolean("is_video", false)
        val displayUrl = node.optString("display_url")
        val dim = node.optJSONObject("dimensions")
        val w = dim?.optInt("width", 0) ?: 0
        val h = dim?.optInt("height", 0) ?: 0
        val dimStr = if (w > 0 && h > 0) "${w}×${h}" else "原画"

        return if (isVideo) {
            val videoUrl = node.optString("video_url")
            if (videoUrl.isBlank()) return null
            ExtractedMediaItem(
                id = "${shortcode}_node_vid_$index",
                index = index,
                title = if (total > 1) "轮播视频 P$index" else "Reels 视频",
                kind = MediaKind.VIDEO,
                thumbnailUrl = displayUrl.ifBlank { null },
                subtitle = "$dimStr · MP4 原片",
                videoVariants = listOf(VideoQualityOption("原画高清", w, h, 0L, videoUrl)),
                suggestedFileName = "INS_${username}_${shortcode}_$index.mp4"
            )
        } else {
            if (displayUrl.isBlank()) return null
            ExtractedMediaItem(
                id = "${shortcode}_node_img_$index",
                index = index,
                title = if (total > 1) "轮播原图 P$index" else "Instagram 原图",
                kind = MediaKind.IMAGE,
                thumbnailUrl = displayUrl,
                subtitle = dimStr,
                directImageUrl = displayUrl,
                suggestedFileName = "INS_${username}_${shortcode}_$index.jpg"
            )
        }
    }
}

/**
 * Threads (脆 - threads.com / threads.net) 免登录原生解析器：
 * 通道 1（免登录主力）：请求帖子网页提取内置 <script type="application/json" data-sjs> 中的 thread_items JSON，
 *   精准解析单视频多清晰度 (video_versions)、单图原画 (image_versions2) 与多图/视频混合轮播 (carousel_media)。
 * 通道 2（免登录兜底）：请求 /embed 公开嵌入页提取媒体标签直链。
 */
private object ThreadsNativeExtractor {
    private val postCodeRegex =
        Regex("""threads\.(?:com|net)/(?:@[^/]+/post|post|t)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val sjsScriptRegex =
        Regex("""<script\s+type="application/json"[^>]*data-sjs[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    fun extract(url: String, insCookie: String): ExtractedPost {
        val code = postCodeRegex.find(url)?.groupValues?.getOrNull(1)
            ?: throw MediaExtractionException(ExtractErrorKind.UNSUPPORTED_URL, "无法从该 Threads 链接中识别帖子 ID")

        // 1. 主通道：从 data-sjs SSR JSON 中提取完整 post 节点（完全免登录）
        runCatching { extractFromSjsPage(url, code, insCookie) }
            .getOrNull()?.let { return it }

        // 2. 备用通道：从公开 /embed 页面提取图片与视频源
        runCatching { extractFromEmbedPage(url, code) }
            .getOrNull()?.let { return it }

        throw MediaExtractionException(
            kind = ExtractErrorKind.NO_MEDIA_FOUND,
            message = "未能从该 Threads 帖子提取到视频或图片（请确认帖子包含媒体且为公开可见）"
        )
    }

    private fun extractFromSjsPage(sourceUrl: String, code: String, insCookie: String): ExtractedPost {
        val canonicalUrl = "https://www.threads.com/t/$code"
        val reqBuilder = Request.Builder()
            .url(canonicalUrl)
            .header("User-Agent", NetworkClient.DESKTOP_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Dest", "document")
            .get()

        if (insCookie.contains("sessionid=")) {
            reqBuilder.header("Cookie", insCookie)
        }

        val html = NetworkClient.okHttp.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Threads HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }

        val targetPostObj = sjsScriptRegex.findAll(html)
            .map { it.groupValues[1] }
            .filter { it.contains("\"thread_items\"") && it.contains(code) }
            .firstNotNullOfOrNull { rawJson ->
                runCatching { findTargetPostInJson(JSONObject(rawJson), code) }.getOrNull()
            } ?: error("Target post JSON node not found in data-sjs")

        val userObj = targetPostObj.optJSONObject("user")
        val username = userObj?.optString("username")?.ifBlank { "threads" } ?: "threads"
        val fullName = userObj?.optString("full_name")?.ifBlank { username } ?: username
        val captionText = targetPostObj.optJSONObject("caption")?.optString("text").orEmpty()

        val items = mutableListOf<ExtractedMediaItem>()
        val carousel = targetPostObj.optJSONArray("carousel_media")
        if (carousel != null && carousel.length() > 0) {
            for (i in 0 until carousel.length()) {
                val subNode = carousel.getJSONObject(i)
                parseThreadsMediaNode(code, username, subNode, i + 1, carousel.length())?.let { items.add(it) }
            }
        } else {
            parseThreadsMediaNode(code, username, targetPostObj, 1, 1)?.let { items.add(it) }
        }

        if (items.isEmpty()) {
            throw MediaExtractionException(ExtractErrorKind.NO_MEDIA_FOUND, "该 Threads 帖子为纯文字串文，不包含视频或图片")
        }

        return ExtractedPost(
            postId = code,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.THREADS,
            authorName = fullName,
            authorHandle = "@$username",
            textSnippet = captionText.ifBlank { "来自 @$username 的 Threads 串文" },
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }

    private fun findTargetPostInJson(node: Any?, targetCode: String): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.optString("code") == targetCode &&
                    (node.has("image_versions2") || node.has("video_versions") || node.has("carousel_media") || node.has("user"))
                ) {
                    return node
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    findTargetPostInJson(node.opt(k), targetCode)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findTargetPostInJson(node.opt(i), targetCode)?.let { return it }
                }
            }
        }
        return null
    }

    private fun parseThreadsMediaNode(
        code: String,
        username: String,
        mediaNode: JSONObject,
        index: Int,
        total: Int
    ): ExtractedMediaItem? {
        val origW = mediaNode.optInt("original_width", 0)
        val origH = mediaNode.optInt("original_height", 0)

        // 提取最高清封面/原图候选
        val candidates = mediaNode.optJSONObject("image_versions2")?.optJSONArray("candidates")
        var bestImageUrl: String? = null
        var bestImgW = origW
        var bestImgH = origH
        if (candidates != null && candidates.length() > 0) {
            var maxPixels = -1L
            for (i in 0 until candidates.length()) {
                val c = candidates.getJSONObject(i)
                val url = c.optString("url")
                if (url.isBlank()) continue
                val w = c.optInt("width", 0)
                val h = c.optInt("height", 0)
                val px = if (w > 0 && h > 0) w.toLong() * h.toLong() else (1_000_000L - i)
                if (px > maxPixels) {
                    maxPixels = px
                    bestImageUrl = url
                    if (w > 0 && h > 0) {
                        bestImgW = w
                        bestImgH = h
                    }
                }
            }
        }

        // 检查是否包含视频 (video_versions)
        val videoVersions = mediaNode.optJSONArray("video_versions")
        if (videoVersions != null && videoVersions.length() > 0) {
            val variants = mutableListOf<VideoQualityOption>()
            for (i in 0 until videoVersions.length()) {
                val v = videoVersions.getJSONObject(i)
                val vUrl = v.optString("url")
                if (vUrl.isBlank()) continue
                val w = v.optInt("width", origW)
                val h = v.optInt("height", origH)
                val shortSide = minOf(w, h).takeIf { it > 0 }
                val label = when {
                    shortSide != null -> "${shortSide}p"
                    i == 0 -> "原画高清"
                    else -> "标清 #$i"
                }
                variants.add(
                    VideoQualityOption(
                        label = label,
                        width = w,
                        height = h,
                        bitrate = (w.toLong() * h.toLong()).coerceAtLeast((100 - i).toLong()),
                        videoUrl = vUrl
                    )
                )
            }
            val sortedVariants = variants
                .sortedByDescending { it.bitrate }
                .distinctBy { it.label }

            if (sortedVariants.isNotEmpty()) {
                val dimStr = if (origW > 0 && origH > 0) "${origW}×${origH}" else sortedVariants.first().label
                return ExtractedMediaItem(
                    id = "${code}_th_vid_$index",
                    index = index,
                    title = if (total > 1) "串文视频 P$index" else "Threads 视频",
                    kind = MediaKind.VIDEO,
                    thumbnailUrl = bestImageUrl,
                    subtitle = "$dimStr · MP4 原片",
                    videoVariants = sortedVariants,
                    suggestedFileName = "Threads_${username}_${code}_$index.mp4"
                )
            }
        }

        // 纯图片节点
        if (!bestImageUrl.isNullOrBlank()) {
            val dimStr = if (bestImgW > 0 && bestImgH > 0) "${bestImgW}×${bestImgH}" else "高清原图"
            return ExtractedMediaItem(
                id = "${code}_th_img_$index",
                index = index,
                title = if (total > 1) "串文图片 P$index" else "Threads 原图",
                kind = MediaKind.IMAGE,
                thumbnailUrl = bestImageUrl,
                subtitle = dimStr,
                directImageUrl = bestImageUrl,
                suggestedFileName = "Threads_${username}_${code}_$index.jpg"
            )
        }
        return null
    }

    private fun extractFromEmbedPage(sourceUrl: String, code: String): ExtractedPost {
        val embedUrl = "https://www.threads.com/t/$code/embed"
        val req = Request.Builder()
            .url(embedUrl)
            .header("User-Agent", NetworkClient.DESKTOP_UA)
            .get()
            .build()
        val rawHtml = NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Embed HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val html = rawHtml.replace("&amp;", "&").replace("""\/""", "/")
        val username = Regex("""@([A-Za-z0-9._]+)""").find(html)?.groupValues?.getOrNull(1) ?: "threads"

        val items = mutableListOf<ExtractedMediaItem>()
        val videoUrls = Regex("""<source[^>]+src="(https://[^"]+\.mp4[^"]*)"|<video[^>]+src="(https://[^"]+)"""")
            .findAll(html)
            .map { it.groupValues[1].ifBlank { it.groupValues[2] } }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()

        val imageUrls = Regex("""<img[^>]+src="(https://scontent[^"]+)"[^>]*>""")
            .findAll(html)
            .map { it.groupValues[1] }
            .filterNot { it.contains("s150x150") || it.contains("p100x100") || it.contains("profile_pic") }
            .distinct()
            .toList()

        videoUrls.forEachIndexed { idx, vUrl ->
            items.add(
                ExtractedMediaItem(
                    id = "${code}_themb_vid_${idx + 1}",
                    index = idx + 1,
                    title = if (videoUrls.size > 1) "串文视频 P${idx + 1}" else "Threads 视频",
                    kind = MediaKind.VIDEO,
                    thumbnailUrl = imageUrls.getOrNull(idx) ?: imageUrls.firstOrNull(),
                    subtitle = "MP4 直链",
                    videoVariants = listOf(VideoQualityOption("原画", 0, 0, 0L, vUrl)),
                    suggestedFileName = "Threads_${username}_${code}_${idx + 1}.mp4"
                )
            )
        }
        if (items.isEmpty()) {
            imageUrls.forEachIndexed { idx, iUrl ->
                items.add(
                    ExtractedMediaItem(
                        id = "${code}_themb_img_${idx + 1}",
                        index = idx + 1,
                        title = if (imageUrls.size > 1) "串文图片 P${idx + 1}" else "Threads 原图",
                        kind = MediaKind.IMAGE,
                        thumbnailUrl = iUrl,
                        subtitle = "高清原图",
                        directImageUrl = iUrl,
                        suggestedFileName = "Threads_${username}_${code}_${idx + 1}.jpg"
                    )
                )
            }
        }

        if (items.isEmpty()) error("No media in Threads embed")
        return ExtractedPost(
            postId = code,
            sourceUrl = sourceUrl,
            platform = SocialPlatform.THREADS,
            authorName = username,
            authorHandle = "@$username",
            textSnippet = "Threads 串文 ($code)",
            coverUrl = items.firstOrNull()?.thumbnailUrl,
            items = items
        )
    }
}

private fun formatSeconds(totalSec: Int): String {
    val m = abs(totalSec) / 60
    val s = abs(totalSec) % 60
    return "%02d:%02d".format(m, s)
}
