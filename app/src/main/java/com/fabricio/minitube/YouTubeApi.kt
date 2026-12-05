package com.fabricio.minitube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class Video(
    val id: String,
    val title: String,
    val channel: String,
    val stats: String,
    val duration: String,
    val thumbnail: String,
    val description: String,
    val seconds: Int = 0
)

data class Channel(val id: String, val title: String, val thumbnail: String)

data class Profile(val name: String, val thumbnail: String)

object YouTubeApi {
    private const val BASE = "https://www.googleapis.com/youtube/v3"
    private const val DETAILS = "part=snippet,contentDetails,statistics"

    suspend fun popular(): List<Video> = withContext(Dispatchers.IO) {
        parseVideos(get("$BASE/videos?$DETAILS&chart=mostPopular&regionCode=BR&maxResults=24"))
    }

    suspend fun shorts(): List<Video> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode("#shorts", "UTF-8")
        val found = JSONObject(
            get("$BASE/search?part=snippet&type=video&videoDuration=short&videoEmbeddable=true&maxResults=25&regionCode=BR&q=$q")
        ).getJSONArray("items")
        val ids = (0 until found.length())
            .map { found.getJSONObject(it).getJSONObject("id").getString("videoId") }
        if (ids.isEmpty()) emptyList()
        else parseVideos(get("$BASE/videos?$DETAILS&id=${ids.joinToString(",")}"))
            .filter { it.seconds in 1..60 }
            .shuffled()
    }

    suspend fun search(query: String): List<Video> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query, "UTF-8")
        val found = JSONObject(
            get("$BASE/search?part=snippet&type=video&videoEmbeddable=true&maxResults=20&regionCode=BR&q=$q")
        ).getJSONArray("items")
        val ids = (0 until found.length())
            .map { found.getJSONObject(it).getJSONObject("id").getString("videoId") }
        if (ids.isEmpty()) emptyList()
        else parseVideos(get("$BASE/videos?$DETAILS&id=${ids.joinToString(",")}"))
    }

    suspend fun profile(token: String): Profile = withContext(Dispatchers.IO) {
        val item = JSONObject(get("$BASE/channels?part=snippet&mine=true", token))
            .getJSONArray("items").getJSONObject(0).getJSONObject("snippet")
        Profile(item.getString("title"), thumbOf(item))
    }

    suspend fun subscriptions(token: String): List<Channel> = withContext(Dispatchers.IO) {
        val items = JSONObject(get("$BASE/subscriptions?part=snippet&mine=true&order=alphabetical&maxResults=50", token))
            .getJSONArray("items")
        (0 until items.length()).map {
            val sn = items.getJSONObject(it).getJSONObject("snippet")
            Channel(sn.getJSONObject("resourceId").getString("channelId"), sn.getString("title"), thumbOf(sn))
        }
    }

    suspend fun liked(token: String): List<Video> = withContext(Dispatchers.IO) {
        parseVideos(get("$BASE/videos?$DETAILS&myRating=like&maxResults=25", token))
    }

    suspend fun channelVideos(channelId: String, token: String): List<Video> = withContext(Dispatchers.IO) {
        val found = JSONObject(
            get("$BASE/search?part=snippet&type=video&order=date&maxResults=20&channelId=$channelId", token)
        ).getJSONArray("items")
        val ids = (0 until found.length())
            .map { found.getJSONObject(it).getJSONObject("id").getString("videoId") }
        if (ids.isEmpty()) emptyList()
        else parseVideos(get("$BASE/videos?$DETAILS&id=${ids.joinToString(",")}", token))
    }

    private fun thumbOf(sn: JSONObject): String {
        val thumbs = sn.optJSONObject("thumbnails") ?: return ""
        return listOf("high", "medium", "default")
            .firstOrNull { thumbs.has(it) }
            ?.let { thumbs.getJSONObject(it).getString("url") }.orEmpty()
    }

    private fun get(url: String, token: String? = null): String {
        val conn: HttpURLConnection
        if (token == null) {
            val key = BuildConfig.YOUTUBE_API_KEY
            if (key.isBlank()) throw IOException("Chave da API do YouTube não configurada (YOUTUBE_API_KEY).")
            conn = URL("$url&key=$key").openConnection() as HttpURLConnection
        } else {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.setRequestProperty("Authorization", "Bearer $token")
        }
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        try {
            val ok = conn.responseCode in 200..299
            val body = (if (ok) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) {
                val msg = runCatching { JSONObject(body).getJSONObject("error").getString("message") }
                    .getOrDefault("Erro ${conn.responseCode}")
                throw IOException(msg)
            }
            return body
        } finally {
            conn.disconnect()
        }
    }

    private fun parseVideos(json: String): List<Video> {
        val items = JSONObject(json).getJSONArray("items")
        return (0 until items.length()).map { i ->
            val item = items.getJSONObject(i)
            val sn = item.getJSONObject("snippet")
            val thumbs = sn.getJSONObject("thumbnails")
            val thumb = listOf("high", "medium", "default")
                .firstOrNull { thumbs.has(it) }
                ?.let { thumbs.getJSONObject(it).getString("url") }.orEmpty()
            val views = item.optJSONObject("statistics")?.optString("viewCount")?.toLongOrNull()
            Video(
                id = item.getString("id"),
                title = sn.getString("title"),
                channel = sn.getString("channelTitle"),
                stats = listOfNotNull(
                    views?.let { "${formatViews(it)} de visualizações" },
                    timeAgo(sn.optString("publishedAt"))
                ).joinToString(" • "),
                duration = formatDuration(item.getJSONObject("contentDetails").optString("duration")),
                seconds = isoSeconds(item.getJSONObject("contentDetails").optString("duration")),
                thumbnail = thumb,
                description = sn.optString("description")
            )
        }
    }

    private fun formatViews(v: Long): String = when {
        v >= 1_000_000_000 -> "%.1f bi".format(Locale("pt", "BR"), v / 1e9)
        v >= 1_000_000 -> "%.1f mi".format(Locale("pt", "BR"), v / 1e6)
        v >= 1_000 -> "${v / 1000} mil"
        else -> "$v"
    }

    private fun isoSeconds(iso: String): Int {
        val m = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matchEntire(iso) ?: return 0
        val h = m.groupValues[1].toIntOrNull() ?: 0
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val sec = m.groupValues[3].toIntOrNull() ?: 0
        return h * 3600 + min * 60 + sec
    }

    private fun formatDuration(iso: String): String {
        val m = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matchEntire(iso) ?: return ""
        val h = m.groupValues[1].toIntOrNull() ?: 0
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val s = m.groupValues[3].toIntOrNull() ?: 0
        return if (h > 0) "%d:%02d:%02d".format(h, min, s) else "%d:%02d".format(min, s)
    }

    private fun timeAgo(iso: String): String? {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        val t = runCatching { fmt.parse(iso)?.time }.getOrNull() ?: return null
        val min = (System.currentTimeMillis() - t) / 60000
        return when {
            min < 60 -> "há ${maxOf(min, 1)} min"
            min < 60 * 24 -> "há ${min / 60} h"
            min < 60 * 24 * 7 -> "há ${min / (60 * 24)} dias"
            min < 60 * 24 * 30 -> "há ${min / (60 * 24 * 7)} semanas"
            min < 60 * 24 * 365 -> "há ${min / (60 * 24 * 30)} meses"
            else -> "há ${min / (60 * 24 * 365)} anos"
        }
    }
}
