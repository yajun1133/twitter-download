package com.clean.twitterdownload.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.clean.twitterdownload.data.local.AppPreferencesRepository
import com.clean.twitterdownload.data.local.NetworkClient
import com.clean.twitterdownload.domain.model.DownloadRecord
import com.clean.twitterdownload.domain.model.ExtractedMediaItem
import com.clean.twitterdownload.domain.model.ExtractedPost
import com.clean.twitterdownload.domain.model.MediaKind
import com.clean.twitterdownload.domain.model.SocialPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * 全局后台下载与相册归档调度中心（主界面与系统分享半屏弹窗共享同一任务队列，切回原应用后依然稳定下载并弹系统通知）。
 */
object MediaDownloadCenter {
    private const val CHANNEL_ID = "twitter_download_channel"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeTasks = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val activeTasks: StateFlow<List<DownloadRecord>> = _activeTasks.asStateFlow()

    fun removeActiveTask(id: String) {
        _activeTasks.update { list -> list.filterNot { it.id == id } }
    }

    fun clearFinishedTasks() {
        _activeTasks.update { list -> list.filter { !it.isFailed && it.progress < 1f } }
    }

    fun pruneDeletedActiveTasks(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            _activeTasks.update { list ->
                list.filter { task ->
                    if (task.progress < 1f || task.isFailed) true
                    else com.clean.twitterdownload.data.local.isMediaStoreUriAlive(appContext, task.localUri)
                }
            }
        }
    }

    fun enqueuePostSelection(
        context: Context,
        post: ExtractedPost,
        qualityIndex: Int
    ) {
        val appContext = context.applicationContext
        val repo = AppPreferencesRepository(appContext)
        ensureNotificationChannel(appContext)

        val selectedItems = post.items.filter { it.selected }
        if (selectedItems.isEmpty()) return

        selectedItems.forEach { item ->
            val taskId = "${post.postId}_${item.id}_${System.currentTimeMillis()}"
            val chosenVariant = if (item.videoVariants.isNotEmpty()) {
                item.videoVariants[qualityIndex.coerceIn(0, item.videoVariants.lastIndex)]
            } else null

            val isVideo = item.kind.isVideo
            val folder = if (isVideo) {
                "${Environment.DIRECTORY_MOVIES}/TwitterDownload/${post.platform.folderName}"
            } else {
                "${Environment.DIRECTORY_PICTURES}/TwitterDownload/${post.platform.folderName}"
            }
            val mimeType = when {
                isVideo -> "video/mp4"
                item.suggestedFileName.endsWith(".png", true) -> "image/png"
                item.suggestedFileName.endsWith(".gif", true) -> "image/gif"
                item.suggestedFileName.endsWith(".webp", true) -> "image/webp"
                else -> "image/jpeg"
            }
            val summary = chosenVariant?.label ?: item.subtitle

            val initialRecord = DownloadRecord(
                id = taskId,
                postId = post.postId,
                platform = post.platform,
                authorHandle = post.authorHandle,
                title = post.textSnippet.replace("\n", " ").trim().ifBlank { item.title }.take(38),
                mediaSummary = summary,
                thumbnailUrl = item.thumbnailUrl ?: post.coverUrl,
                localUri = null,
                mimeType = mimeType,
                progress = 0.02f,
                statusText = "连接中...",
                savedFolder = folder,
                createdAtMillis = System.currentTimeMillis()
            )
            _activeTasks.update { listOf(initialRecord) + it }

            scope.launch {
                val notifId = (taskId.hashCode() and 0x7FFFFFFF)
                try {
                    val savedUri: Uri = if (isVideo && chosenVariant != null) {
                        if (!chosenVariant.audioUrl.isNullOrBlank()) {
                            downloadAndMuxRedditVideo(
                                context = appContext,
                                videoUrl = chosenVariant.videoUrl,
                                audioUrl = chosenVariant.audioUrl,
                                fileName = item.suggestedFileName,
                                relativeFolder = folder
                            ) { prog, stage ->
                                updateTaskProgress(taskId, prog, stage)
                                postProgressNotification(appContext, notifId, item.title, stage, (prog * 100).toInt())
                            }
                        } else {
                            downloadDirectToMediaStore(
                                context = appContext,
                                url = chosenVariant.videoUrl,
                                fileName = item.suggestedFileName,
                                mimeType = mimeType,
                                isVideo = true,
                                relativeFolder = folder,
                                platform = post.platform
                            ) { prog ->
                                val pct = (prog * 100).toInt()
                                updateTaskProgress(taskId, prog, "下载中 $pct%")
                                postProgressNotification(appContext, notifId, item.title, "下载中 $pct%", pct)
                            }
                        }
                    } else {
                        val imgUrl = item.directImageUrl
                            ?: error("缺少图片直链")
                        downloadDirectToMediaStore(
                            context = appContext,
                            url = imgUrl,
                            fileName = item.suggestedFileName,
                            mimeType = mimeType,
                            isVideo = false,
                            relativeFolder = folder,
                            platform = post.platform
                        ) { prog ->
                            val pct = (prog * 100).toInt()
                            updateTaskProgress(taskId, prog, "下载中 $pct%")
                        }
                    }

                    val completed = initialRecord.copy(
                        localUri = savedUri.toString(),
                        progress = 1f,
                        statusText = "已存入相册"
                    )
                    _activeTasks.update { list ->
                        list.map { if (it.id == taskId) completed else it }
                    }
                    repo.prependDownloadRecord(completed)
                    postFinishedNotification(appContext, notifId, "${post.platform.label} 媒体已存入相册", item.suggestedFileName, false)
                } catch (e: Exception) {
                    val errMsg = e.message?.take(32) ?: "下载失败"
                    _activeTasks.update { list ->
                        list.map {
                            if (it.id == taskId) {
                                it.copy(progress = 0f, isFailed = true, statusText = "失败: $errMsg")
                            } else it
                        }
                    }
                    postFinishedNotification(appContext, notifId, "下载失败", errMsg, true)
                }
            }
        }
    }

    private fun updateTaskProgress(taskId: String, progress: Float, statusText: String) {
        _activeTasks.update { list ->
            list.map {
                if (it.id == taskId) it.copy(progress = progress.coerceIn(0.02f, 0.99f), statusText = statusText)
                else it
            }
        }
    }

    private suspend fun downloadDirectToMediaStore(
        context: Context,
        url: String,
        fileName: String,
        mimeType: String,
        isVideo: Boolean,
        relativeFolder: String,
        platform: SocialPlatform,
        onProgress: (Float) -> Unit
    ): Uri = withContext(Dispatchers.IO) {
        val referer = when (platform) {
            SocialPlatform.X -> "https://x.com/"
            SocialPlatform.INSTAGRAM -> "https://www.instagram.com/"
            SocialPlatform.THREADS -> "https://www.threads.com/"
            SocialPlatform.REDDIT -> "https://www.reddit.com/"
            SocialPlatform.UNKNOWN -> url
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkClient.MOBILE_UA)
            .header("Referer", referer)
            .get()
            .build()

        val resolver = context.contentResolver
        val targetUri = createPendingMediaStoreUri(context, fileName, mimeType, isVideo, relativeFolder)

        try {
            NetworkClient.okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("响应内容为空")
                val totalBytes = body.contentLength()

                resolver.openOutputStream(targetUri)?.use { out ->
                    streamWithProgress(body.byteStream(), out, totalBytes, onProgress)
                } ?: error("无法打开系统相册写入流")
            }
            publishPendingMediaStoreUri(context, targetUri)
            targetUri
        } catch (e: Exception) {
            runCatching { resolver.delete(targetUri, null, null) }
            throw e
        }
    }

    /**
     * Reddit DASH 音视频分离流：分别下载视频分片与音频分片至私有缓存目录，再用 Android 硬件级 MediaMuxer 0 损耗合成单个有声 MP4 写入相册。
     */
    private suspend fun downloadAndMuxRedditVideo(
        context: Context,
        videoUrl: String,
        audioUrl: String,
        fileName: String,
        relativeFolder: String,
        onProgress: (Float, String) -> Unit
    ): Uri = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "reddit_mux").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val videoTemp = File(cacheDir, "v_$stamp.mp4")
        val audioTemp = File(cacheDir, "a_$stamp.mp4")
        val muxedTemp = File(cacheDir, "muxed_$stamp.mp4")

        try {
            // 1. 下载视频流 (0% -> 70%)
            downloadUrlToFile(videoUrl, videoTemp) { p ->
                onProgress(p * 0.70f, "下载视频轨 ${(p * 100).toInt()}%")
            }

            // 2. 下载音频流 (70% -> 88%)；若音频 403/404 无声视频则优雅回退单视频轨
            val hasValidAudio = runCatching {
                downloadUrlToFile(audioUrl, audioTemp) { p ->
                    onProgress(0.70f + p * 0.18f, "下载音频轨 ${(p * 100).toInt()}%")
                }
                audioTemp.exists() && audioTemp.length() > 512L
            }.getOrDefault(false)

            // 3. 原生 MediaMuxer 零重编码无损合并 (88% -> 96%)
            val finalSourceFile = if (hasValidAudio) {
                onProgress(0.90f, "无损合成音视频...")
                muxVideoAndAudio(videoTemp, audioTemp, muxedTemp)
                muxedTemp
            } else {
                videoTemp
            }

            // 4. 写入系统公共相册 MediaStore
            onProgress(0.97f, "写入相册...")
            val resolver = context.contentResolver
            val targetUri = createPendingMediaStoreUri(context, fileName, "video/mp4", true, relativeFolder)
            try {
                resolver.openOutputStream(targetUri)?.use { out ->
                    finalSourceFile.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                } ?: error("相册写入失败")
                publishPendingMediaStoreUri(context, targetUri)
                targetUri
            } catch (e: Exception) {
                runCatching { resolver.delete(targetUri, null, null) }
                throw e
            }
        } finally {
            runCatching { videoTemp.delete() }
            runCatching { audioTemp.delete() }
            runCatching { muxedTemp.delete() }
        }
    }

    private fun downloadUrlToFile(url: String, dest: File, onProgress: (Float) -> Unit) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkClient.MOBILE_UA)
            .get()
            .build()
        NetworkClient.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("Empty body")
            FileOutputStream(dest).use { out ->
                streamWithProgress(body.byteStream(), out, body.contentLength(), onProgress)
            }
        }
    }

    private fun streamWithProgress(
        input: java.io.InputStream,
        output: OutputStream,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ) {
        val buf = ByteArray(32 * 1024)
        var downloaded = 0L
        var lastEmit = 0L
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            output.write(buf, 0, read)
            downloaded += read
            val now = System.currentTimeMillis()
            if (now - lastEmit > 120) {
                lastEmit = now
                val p = if (totalBytes > 0) (downloaded.toFloat() / totalBytes.toFloat()) else 0.5f
                onProgress(p.coerceIn(0.02f, 0.98f))
            }
        }
        output.flush()
    }

    /**
     * 使用 Android 原生硬件级 MediaExtractor + MediaMuxer 合并 MP4 视频轨与 AAC 音频轨（0 额外体积开销、1 秒内完成）。
     */
    private fun muxVideoAndAudio(videoFile: File, audioFile: File, outputFile: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            var videoTrackIndexSrc = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrackIndexSrc = i
                    videoFormat = fmt
                    break
                }
            }

            var audioTrackIndexSrc = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndexSrc = i
                    audioFormat = fmt
                    break
                }
            }

            if (videoTrackIndexSrc < 0 || videoFormat == null) {
                videoFile.copyTo(outputFile, overwrite = true)
                return
            }
            if (audioTrackIndexSrc < 0 || audioFormat == null) {
                videoFile.copyTo(outputFile, overwrite = true)
                return
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            videoExtractor.selectTrack(videoTrackIndexSrc)
            audioExtractor.selectTrack(audioTrackIndexSrc)

            if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                muxer.setOrientationHint(videoFormat.getInteger(MediaFormat.KEY_ROTATION))
            }

            val muxVideoTrack = muxer.addTrack(videoFormat)
            val muxAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(1024 * 1024) // 1MB buffer
            val bufferInfo = MediaCodec.BufferInfo()

            // Copy video samples
            while (true) {
                bufferInfo.offset = 0
                bufferInfo.size = videoExtractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) break
                bufferInfo.presentationTimeUs = videoExtractor.sampleTime
                bufferInfo.flags = mapSampleFlags(videoExtractor.sampleFlags)
                muxer.writeSampleData(muxVideoTrack, buffer, bufferInfo)
                videoExtractor.advance()
            }

            // Copy audio samples
            while (true) {
                bufferInfo.offset = 0
                bufferInfo.size = audioExtractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) break
                bufferInfo.presentationTimeUs = audioExtractor.sampleTime
                bufferInfo.flags = mapSampleFlags(audioExtractor.sampleFlags)
                muxer.writeSampleData(muxAudioTrack, buffer, bufferInfo)
                audioExtractor.advance()
            }

            muxer.stop()
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            runCatching { muxer?.release() }
        }
    }

    private fun mapSampleFlags(extractorFlags: Int): Int {
        var codecFlags = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }

    private fun createPendingMediaStoreUri(
        context: Context,
        fileName: String,
        mimeType: String,
        isVideo: Boolean,
        relativeFolder: String
    ): Uri {
        val collection = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        return context.contentResolver.insert(collection, values)
            ?: error("系统相册拒绝创建媒体条目")
    }

    private fun publishPendingMediaStoreUri(context: Context, uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(uri, values, null, null)
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "媒体下载通知",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示后台视频与原图下载进度"
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun postProgressNotification(
        context: Context,
        id: Int,
        title: String,
        subText: String,
        progressPct: Int
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(subText)
            .setProgress(100, progressPct.coerceIn(0, 100), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { nm.notify(id, notif) }
    }

    private fun postFinishedNotification(
        context: Context,
        id: Int,
        title: String,
        text: String,
        isError: Boolean
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(
                if (isError) android.R.drawable.stat_notify_error
                else android.R.drawable.stat_sys_download_done
            )
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setOngoing(false)
            .build()
        runCatching { nm.notify(id, notif) }
    }
}
