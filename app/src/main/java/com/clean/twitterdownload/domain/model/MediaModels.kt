package com.clean.twitterdownload.domain.model

enum class SocialPlatform(val label: String, val folderName: String) {
    X("X", "X"),
    INSTAGRAM("Instagram", "Instagram"),
    THREADS("Threads", "Threads"),
    REDDIT("Reddit", "Reddit"),
    UNKNOWN("未知链接", "Other")
}

enum class MediaKind(val label: String, val isVideo: Boolean) {
    VIDEO("视频", true),
    GIF("动图 MP4", true),
    IMAGE("原图", false)
}

enum class ExtractErrorKind {
    NETWORK_UNREACHABLE,
    AUTH_REQUIRED,
    NO_MEDIA_FOUND,
    UNSUPPORTED_URL
}

class MediaExtractionException(
    val kind: ExtractErrorKind,
    override val message: String
) : Exception(message)

data class VideoQualityOption(
    val label: String,
    val width: Int,
    val height: Int,
    val bitrate: Long = 0L,
    val videoUrl: String,
    val audioUrl: String? = null // Non-null for Reddit DASH separate audio track
)

data class ExtractedMediaItem(
    val id: String,
    val index: Int,
    val title: String,
    val kind: MediaKind,
    val thumbnailUrl: String?,
    val subtitle: String,
    val directImageUrl: String? = null,
    val videoVariants: List<VideoQualityOption> = emptyList(),
    val suggestedFileName: String,
    val selected: Boolean = true
) {
    val requiresAudioMux: Boolean
        get() = videoVariants.any { !it.audioUrl.isNullOrBlank() }
}

data class ExtractedPost(
    val postId: String,
    val sourceUrl: String,
    val platform: SocialPlatform,
    val authorName: String,
    val authorHandle: String,
    val textSnippet: String,
    val coverUrl: String?,
    val items: List<ExtractedMediaItem>
) {
    val requiresAudioMerge: Boolean
        get() = items.any { it.requiresAudioMux }

    val primaryVideoVariants: List<VideoQualityOption>
        get() = items.firstOrNull { it.videoVariants.isNotEmpty() }?.videoVariants.orEmpty()
}

data class DownloadRecord(
    val id: String,
    val postId: String,
    val platform: SocialPlatform,
    val authorHandle: String,
    val title: String,
    val mediaSummary: String,
    val thumbnailUrl: String?,
    val localUri: String?, // content:// MediaStore URI once completed
    val mimeType: String,
    val progress: Float, // 0f..1f
    val statusText: String,
    val isFailed: Boolean = false,
    val savedFolder: String,
    val createdAtMillis: Long
)

object UrlDetector {
    private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        return urlRegex.find(rawText)?.value
            ?.trimEnd('.', ',', ')', ']', '"', '\'', '；', '。', '！')
    }

    fun detectPlatform(url: String): SocialPlatform {
        val lower = url.lowercase()
        return when {
            lower.contains("x.com/") || lower.contains("twitter.com/") ||
                lower.contains("t.co/") || lower.contains("fxtwitter.com/") ||
                lower.contains("vxtwitter.com/") || lower.contains("fixupx.com/") -> SocialPlatform.X
            lower.contains("threads.net/") || lower.contains("threads.com/") -> SocialPlatform.THREADS
            lower.contains("instagram.com/") || lower.contains("instagr.am/") -> SocialPlatform.INSTAGRAM
            lower.contains("reddit.com/") || lower.contains("redd.it/") -> SocialPlatform.REDDIT
            else -> SocialPlatform.UNKNOWN
        }
    }
}
