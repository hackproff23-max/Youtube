package com.fabricio.minitube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.TimeZone

data class Video(
    val id: String,
    val title: String,
    val channel: String,
    val stats: String,
    val duration: String,
    val thumbnail: String,
    val description: String,
    val seconds: Int = 0,
    val live: String = "",
    val channelId: String = "",
    val avatar: String = "",
    val likes: String = "",
    val comments: String = "",
    val categoryId: String = "",
    val published: String = ""
)

data class Comment(val author: String, val avatar: String, val text: String, val likes: Int)

data class SearchPage(val videos: List<Video>, val nextPage: String?)

data class Channel(val id: String, val title: String, val thumbnail: String)

data class Profile(val name: String, val thumbnail: String, val handle: String = "", val id: String = "")

object YouTubeApi {
    private const val BASE = "https://www.googleapis.com/youtube/v3"
    private const val DETAILS = "part=snippet,contentDetails,statistics"

    suspend fun popular(category: String? = null): List<Video> = withContext(Dispatchers.IO) {
        val extra = if (category == null) "" else "&videoCategoryId=$category"
        withAvatars(parseVideos(get("$BASE/videos?$DETAILS&chart=mostPopular&regionCode=BR&maxResults=24$extra")))
    }

    private val avatars = ConcurrentHashMap<String, String>()

    // Fotos dos canais (1 unidade de cota por lista)
    private fun withAvatars(videos: List<Video>, token: String? = null): List<Video> {
        val missing = videos.map { it.channelId }.distinct().filter { it.isNotEmpty() && !avatars.containsKey(it) }
        missing.chunked(50).forEach { ids ->
            runCatching {
                val items = JSONObject(get("$BASE/channels?part=snippet&maxResults=50&id=${ids.joinToString(",")}", token))
                    .getJSONArray("items")
                for (i in 0 until items.length()) {
                    val item = items.getJSONObject(i)
                    avatars[item.getString("id")] = thumbOf(item.getJSONObject("snippet"))
                }
            }
        }
        return videos.map { it.copy(avatar = avatars[it.channelId].orEmpty()) }
    }

    suspend fun shorts(): List<Video> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode("#shorts", "UTF-8")
        val found = JSONObject(
            get("$BASE/search?part=snippet&type=video&videoDuration=short&videoEmbeddable=true&maxResults=25&regionCode=BR&q=$q")
        ).getJSONArray("items")
        val ids = (0 until found.length())
            .map { found.getJSONObject(it).getJSONObject("id").getString("videoId") }
        if (ids.isEmpty()) emptyList()
        else withAvatars(parseVideos(get("$BASE/videos?$DETAILS&id=${ids.joinToString(",")}"))
            .filter { it.seconds in 1..60 }
            .shuffled())
    }

    // Cache em memória (10 min): repetir a mesma pesquisa não gasta cota
    private val cache = ConcurrentHashMap<String, Pair<Long, SearchPage>>()

    suspend fun search(query: String, filters: SearchFilters, page: String? = null): SearchPage = withContext(Dispatchers.IO) {
        val key = "$query|$filters|$page"
        cache[key]?.let { (time, saved) ->
            if (System.currentTimeMillis() - time < 10 * 60_000) return@withContext saved
        }
        val url = StringBuilder("$BASE/search?part=snippet&type=video&videoEmbeddable=true&maxResults=20")
        if (query.isNotBlank()) url.append("&q=").append(URLEncoder.encode(query, "UTF-8"))
        filters.params().forEach { (name, value) ->
            url.append('&').append(name).append('=').append(URLEncoder.encode(value, "UTF-8"))
        }
        if (page != null) url.append("&pageToken=").append(page)
        val response = JSONObject(get(url.toString()))
        val found = response.getJSONArray("items")
        val ids = (0 until found.length())
            .map { found.getJSONObject(it).getJSONObject("id").getString("videoId") }
        val videos = if (ids.isEmpty()) emptyList()
        else withAvatars(parseVideos(get("$BASE/videos?$DETAILS&id=${ids.joinToString(",")}")))
        val result = SearchPage(videos, response.optString("nextPageToken").ifBlank { null })
        cache[key] = System.currentTimeMillis() to result
        result
    }

    // Feed "Para você": envios recentes dos canais que a pessoa segue ou assiste
    // + vídeos em alta das categorias preferidas. Cerca de 35 unidades de cota.
    suspend fun forYou(subs: List<Channel>, liked: List<Video>, history: List<Video>): List<Video> = coroutineScope {
        val watched = history.map { it.id }.toSet()
        val affinity = (liked + history).map { it.channelId }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount()
        val categories = (liked + history).map { it.categoryId }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
        val followed = subs.map { it.id }.toSet()
        // Primeiro os canais preferidos, depois um sorteio dos outros inscritos
        val favorites = affinity.entries.sortedByDescending { it.value }.map { it.key }.take(12)
        val channels = (favorites + followed.shuffled()).distinct().take(25)

        val uploads = channels.map { id ->
            async(Dispatchers.IO) {
                runCatching {
                    // A lista de envios de um canal "UC..." tem o id "UU..." (1 unidade)
                    val items = JSONObject(get("$BASE/playlistItems?part=contentDetails&maxResults=5&playlistId=UU${id.drop(2)}"))
                        .getJSONArray("items")
                    (0 until items.length()).map { items.getJSONObject(it).getJSONObject("contentDetails").getString("videoId") }
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten().filter { it !in watched }.distinct()

        withContext(Dispatchers.IO) {
            val fromChannels = uploads.chunked(50).flatMap { parseVideos(get("$BASE/videos?$DETAILS&id=${it.joinToString(",")}")) }
            val fromCategories = categories.flatMap { c ->
                runCatching {
                    parseVideos(get("$BASE/videos?$DETAILS&chart=mostPopular&regionCode=BR&maxResults=15&videoCategoryId=$c"))
                }.getOrDefault(emptyList())
            }
            val all = (fromChannels + fromCategories).distinctBy { it.id }.filter { it.id !in watched }
            val newest = all.sortedByDescending { it.published }.map { it.id }
            val scores = all.associate { v ->
                val recency = 6.0 * (1 - newest.indexOf(v.id).toDouble() / all.size)
                val follow = if (v.channelId in followed) 4.0 else 0.0
                val channel = minOf(affinity[v.channelId] ?: 0, 5).toDouble()
                val category = if (v.categoryId in categories) 2.0 else 0.0
                v.id to recency + follow + channel + category + Math.random() * 2
            }
            val ranked = all.sortedByDescending { scores[it.id] }
                .groupBy { it.channelId }.values.flatMap { it.take(3) }
                .sortedByDescending { scores[it.id] }.take(60)
            if (ranked.isEmpty()) popular() else withAvatars(ranked)
        }
    }

    // 1 unidade de cota
    suspend fun comments(videoId: String): List<Comment> = withContext(Dispatchers.IO) {
        val items = JSONObject(get("$BASE/commentThreads?part=snippet&order=relevance&textFormat=plainText&maxResults=30&videoId=$videoId"))
            .getJSONArray("items")
        (0 until items.length()).map {
            val c = items.getJSONObject(it).getJSONObject("snippet")
                .getJSONObject("topLevelComment").getJSONObject("snippet")
            Comment(c.optString("authorDisplayName"), c.optString("authorProfileImageUrl"),
                c.optString("textDisplay"), c.optInt("likeCount"))
        }
    }

    // Completa dados de vídeos salvos no histórico
    suspend fun video(id: String): Video? = withContext(Dispatchers.IO) {
        withAvatars(parseVideos(get("$BASE/videos?$DETAILS&id=$id"))).firstOrNull()
    }

    suspend fun profile(token: String): Profile = withContext(Dispatchers.IO) {
        val item = JSONObject(get("$BASE/channels?part=snippet&mine=true", token))
            .getJSONArray("items").getJSONObject(0)
        val sn = item.getJSONObject("snippet")
        Profile(sn.getString("title"), thumbOf(sn), sn.optString("customUrl"), item.getString("id"))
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
        withAvatars(parseVideos(get("$BASE/videos?$DETAILS&myRating=like&maxResults=25", token)), token)
    }

    suspend fun channelVideos(channelId: String, token: String): List<Video> = withContext(Dispatchers.IO) {
        val found = JSONObject(
            get("$BASE/search?part=snippet&type=video&order=date&maxResults=20&channelId=$channelId", token)
        ).getJSONArray("items")
        val ids = (0 until found.length())
            .map { found.getJSONObject(it).getJSONObject("id").getString("videoId") }
        if (ids.isEmpty()) emptyList()
        else withAvatars(parseVideos(get("$BASE/videos?$DETAILS&id=${ids.joinToString(",")}", token)), token)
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
            val live = sn.optString("liveBroadcastContent")
            Video(
                id = item.getString("id"),
                title = sn.getString("title"),
                channel = sn.getString("channelTitle"),
                stats = listOfNotNull(
                    views?.let { "${formatViews(it)} de visualizações" },
                    timeAgo(sn.optString("publishedAt"))
                ).joinToString(" • "),
                duration = when (live) {
                    "live" -> "AO VIVO"
                    "upcoming" -> "EM BREVE"
                    else -> formatDuration(item.getJSONObject("contentDetails").optString("duration"))
                },
                live = live,
                channelId = sn.optString("channelId"),
                categoryId = sn.optString("categoryId"),
                published = sn.optString("publishedAt"),
                comments = item.optJSONObject("statistics")?.optString("commentCount")?.toLongOrNull()?.let { formatViews(it) }.orEmpty(),
                likes = item.optJSONObject("statistics")?.optString("likeCount")?.toLongOrNull()?.let { formatViews(it) }.orEmpty(),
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
            min < 60 * 24 * 7 -> if (min < 60 * 48) "há 1 dia" else "há ${min / (60 * 24)} dias"
            min < 60 * 24 * 30 -> "há ${min / (60 * 24 * 7)} semanas"
            min < 60 * 24 * 365 -> "há ${min / (60 * 24 * 30)} meses"
            else -> "há ${min / (60 * 24 * 365)} anos"
        }
    }
}
