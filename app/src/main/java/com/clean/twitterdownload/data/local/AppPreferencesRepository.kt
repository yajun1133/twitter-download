package com.clean.twitterdownload.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clean.twitterdownload.domain.model.DownloadRecord
import com.clean.twitterdownload.domain.model.SocialPlatform
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private val Context.dataStore by preferencesDataStore(name = "twitter_download_prefs")

data class UserPrefs(
    val themeMode: Int = 0, // 0=SYSTEM, 1=LIGHT, 2=DARK
    val autoCheckClipboard: Boolean = true,
    val silentBestDownloadOnShare: Boolean = false,
    val xCookie: String = "",
    val insCookie: String = ""
) {
    val hasXCookie: Boolean get() = xCookie.contains("auth_token=") || xCookie.length > 20
    val hasInsCookie: Boolean get() = insCookie.contains("sessionid=") || insCookie.length > 20
}

class AppPreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = intPreferencesKey("theme_mode")
        val AUTO_CLIPBOARD = booleanPreferencesKey("auto_clipboard")
        val SILENT_SHARE = booleanPreferencesKey("silent_share")
        val X_COOKIE = stringPreferencesKey("x_cookie_local")
        val INS_COOKIE = stringPreferencesKey("ins_cookie_local")
        val HISTORY_JSON = stringPreferencesKey("download_history_json")
    }

    val prefsFlow: Flow<UserPrefs> = context.dataStore.data.map { p ->
        UserPrefs(
            themeMode = p[Keys.THEME_MODE] ?: 0,
            autoCheckClipboard = p[Keys.AUTO_CLIPBOARD] ?: true,
            silentBestDownloadOnShare = p[Keys.SILENT_SHARE] ?: false,
            xCookie = p[Keys.X_COOKIE].orEmpty(),
            insCookie = p[Keys.INS_COOKIE].orEmpty()
        )
    }

    val historyFlow: Flow<List<DownloadRecord>> = context.dataStore.data.map { p ->
        parseHistoryJson(p[Keys.HISTORY_JSON].orEmpty())
    }

    suspend fun currentPrefs(): UserPrefs = prefsFlow.first()

    suspend fun setThemeMode(mode: Int) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun setAutoClipboard(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CLIPBOARD] = enabled }
    }

    suspend fun setSilentShare(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SILENT_SHARE] = enabled }
    }

    suspend fun savePlatformCookie(platform: SocialPlatform, cookie: String) {
        context.dataStore.edit {
            when (platform) {
                SocialPlatform.X -> it[Keys.X_COOKIE] = cookie
                SocialPlatform.INSTAGRAM -> it[Keys.INS_COOKIE] = cookie
                else -> {}
            }
        }
    }

    suspend fun prependDownloadRecord(record: DownloadRecord) {
        context.dataStore.edit { prefs ->
            val current = parseHistoryJson(prefs[Keys.HISTORY_JSON].orEmpty()).toMutableList()
            current.removeAll { it.id == record.id }
            current.add(0, record)
            val trimmed = current.take(200)
            prefs[Keys.HISTORY_JSON] = encodeHistoryJson(trimmed)
        }
    }

    suspend fun removeRecord(id: String) {
        context.dataStore.edit { prefs ->
            val current = parseHistoryJson(prefs[Keys.HISTORY_JSON].orEmpty())
                .filterNot { it.id == id }
            prefs[Keys.HISTORY_JSON] = encodeHistoryJson(current)
        }
    }

    suspend fun clearAllRecords() {
        context.dataStore.edit { prefs ->
            prefs[Keys.HISTORY_JSON] = "[]"
        }
    }

    /**
     * 自动同步系统相册状态：若用户在手机系统相册/文件管理中已删除该图片或视频（或者移入回收站），
     * 自动清理对应的失效下载记录，返回被清理的 ID 集合。
     */
    suspend fun pruneDeletedMediaRecords(): Set<String> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val removedIds = mutableSetOf<String>()
        context.dataStore.edit { prefs ->
            val current = parseHistoryJson(prefs[Keys.HISTORY_JSON].orEmpty())
            if (current.isEmpty()) return@edit
            val alive = current.filter { rec ->
                val exists = isMediaStoreUriAlive(context, rec.localUri)
                if (!exists) removedIds.add(rec.id)
                exists
            }
            if (removedIds.isNotEmpty()) {
                prefs[Keys.HISTORY_JSON] = encodeHistoryJson(alive)
            }
        }
        removedIds
    }

    private fun parseHistoryJson(raw: String): List<DownloadRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        DownloadRecord(
                            id = o.optString("id"),
                            postId = o.optString("postId"),
                            platform = runCatching {
                                SocialPlatform.valueOf(o.optString("platform", "X"))
                            }.getOrDefault(SocialPlatform.X),
                            authorHandle = o.optString("authorHandle"),
                            title = o.optString("title"),
                            mediaSummary = o.optString("mediaSummary"),
                            thumbnailUrl = o.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                            localUri = o.optString("localUri").takeIf { it.isNotBlank() },
                            mimeType = o.optString("mimeType", "video/mp4"),
                            progress = 1f,
                            statusText = "已存入相册",
                            savedFolder = o.optString("savedFolder"),
                            createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeHistoryJson(list: List<DownloadRecord>): String {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("postId", r.postId)
                    put("platform", r.platform.name)
                    put("authorHandle", r.authorHandle)
                    put("title", r.title)
                    put("mediaSummary", r.mediaSummary)
                    put("thumbnailUrl", r.thumbnailUrl.orEmpty())
                    put("localUri", r.localUri.orEmpty())
                    put("mimeType", r.mimeType)
                    put("savedFolder", r.savedFolder)
                    put("createdAtMillis", r.createdAtMillis)
                }
            )
        }
        return arr.toString()
    }
}

fun isMediaStoreUriAlive(context: Context, uriString: String?): Boolean {
    if (uriString.isNullOrBlank()) return false
    return runCatching {
        val uri = android.net.Uri.parse(uriString)
        val projection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            arrayOf(android.provider.MediaStore.MediaColumns._ID, android.provider.MediaStore.MediaColumns.IS_TRASHED)
        } else {
            arrayOf(android.provider.MediaStore.MediaColumns._ID)
        }
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@runCatching false
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                val trashIdx = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.IS_TRASHED)
                if (trashIdx >= 0 && cursor.getInt(trashIdx) == 1) {
                    return@runCatching false
                }
            }
            true
        } ?: false
    }.getOrDefault(false)
}

object NetworkClient {
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    // 默认走系统代理 / 系统 VPN 隧道，自动兼容海外媒体平台访问
    val okHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
