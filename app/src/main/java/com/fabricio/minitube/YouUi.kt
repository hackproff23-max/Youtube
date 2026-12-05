package com.fabricio.minitube

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.json.JSONArray
import org.json.JSONObject

enum class HomeChip(val label: String, val category: String? = null) {
    HOME("Para você"), TRENDING("Em alta"), SUBS("Inscrições"), MUSIC("Música", "10"), LIVE("Ao vivo"),
    GAMES("Jogos", "20"), SPORTS("Esportes", "17"), NEWS("Notícias", "25")
}

// Histórico de vídeos e de pesquisas, salvo só no aparelho
class LocalStore(private val prefs: SharedPreferences) {
    fun searches(): List<String> = runCatching {
        val a = JSONArray(prefs.getString("searches", "[]"))
        (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun saveSearches(list: List<String>): List<String> {
        prefs.edit().putString("searches", JSONArray(list).toString()).apply()
        return list
    }

    fun addSearch(q: String) = saveSearches((listOf(q) + searches().filter { it != q }).take(30))
    fun removeSearch(q: String) = saveSearches(searches().filter { it != q })

    fun history(): List<Video> = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Video(
                o.getString("id"), o.getString("title"), o.getString("channel"), o.optString("stats"),
                o.optString("duration"), o.optString("thumbnail"), o.optString("description"),
                avatar = o.optString("avatar"), channelId = o.optString("channelId"),
                categoryId = o.optString("categoryId")
            )
        }
    }.getOrDefault(emptyList())

    fun addHistory(v: Video): List<Video> {
        val list = (listOf(v) + history().filter { it.id != v.id }).take(50)
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("title", it.title).put("channel", it.channel)
                .put("stats", it.stats).put("duration", it.duration).put("thumbnail", it.thumbnail)
                .put("description", it.description).put("avatar", it.avatar)
                .put("channelId", it.channelId).put("categoryId", it.categoryId))
        }
        prefs.edit().putString("history", a.toString()).apply()
        return list
    }

    fun clearHistory(): List<Video> {
        prefs.edit().remove("history").apply()
        return emptyList()
    }
}

fun openUrl(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

fun shareVideo(context: Context, id: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "https://youtu.be/$id")
    }
    context.startActivity(Intent.createChooser(send, "Compartilhar"))
}

@Composable
fun Avatar(url: String, name: String, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
        if (url.isNotEmpty()) AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun HomeTopBar(dark: Boolean, onTheme: () -> Unit, onSearch: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniTubeLogo(width = 34.dp)
        Spacer(Modifier.width(6.dp))
        Text("MiniTube", fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onTheme) { Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "Tema") }
        IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Pesquisar") }
    }
}

@Composable
fun HomeChips(selected: HomeChip, onPick: (HomeChip) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        HomeChip.values().forEach {
            Text(
                it.label, fontSize = 15.sp,
                modifier = Modifier.clip(CircleShape)
                    .background(if (it == selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable { onPick(it) }.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun BottomBar(tab: String, black: Boolean, profile: Profile?, onPick: (String) -> Unit) {
    val back = if (black) Color.Black else MaterialTheme.colorScheme.surface
    val front = if (black) Color.White else MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().background(back).navigationBarsPadding()) {
        HorizontalDivider(color = front.copy(alpha = .12f))
        Row(Modifier.fillMaxWidth().height(52.dp)) {
            @Composable
            fun item(name: String, icon: ImageVector) {
                Box(Modifier.weight(1f).fillMaxHeight().clickable { onPick(name) }, contentAlignment = Alignment.Center) {
                    Icon(icon, name, tint = front, modifier = Modifier.size(28.dp))
                }
            }
            item("Início", if (tab == "Início") Icons.Filled.Home else Icons.Outlined.Home)
            item("Shorts", if (tab == "Shorts") Icons.Filled.Bolt else Icons.Default.OfflineBolt)
            item("Pesquisar", Icons.Default.Search)
            Box(Modifier.weight(1f).fillMaxHeight().clickable { onPick("Você") }, contentAlignment = Alignment.Center) {
                if (profile != null) Avatar(profile.thumbnail, profile.name, if (tab == "Você") 30.dp else 26.dp)
                else Icon(Icons.Default.AccountCircle, "Você", tint = front, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
fun VideoCard(video: Video, onClick: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(bottom = 12.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(video.thumbnail, video.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (video.duration.isNotEmpty()) DurationTag(video, Modifier.align(Alignment.BottomEnd))
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp), verticalAlignment = Alignment.Top) {
            Avatar(video.avatar, video.channel, 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(video.title, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${video.channel} • ${video.stats}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mais") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Compartilhar") }, onClick = { menu = false; shareVideo(context, video.id) })
                    DropdownMenuItem(text = { Text("Abrir no YouTube") }, onClick = { menu = false; openUrl(context, "https://youtu.be/${video.id}") })
                }
            }
        }
    }
}

@Composable
private fun DurationTag(video: Video, modifier: Modifier) {
    Text(
        video.duration, color = Color.White, fontSize = 11.sp,
        modifier = modifier.padding(6.dp).clip(RoundedCornerShape(4.dp))
            .background(if (video.live == "live") Accent else Color.Black.copy(alpha = .8f))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

@Composable
fun SearchBar(
    query: String, onChange: (String) -> Unit, onBack: () -> Unit, onSubmit: () -> Unit,
    onVoice: (String) -> Unit, filterCount: Int, onFilters: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isBlank()) focus.requestFocus() }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && text != null) onVoice(text)
    }
    Row(Modifier.fillMaxWidth().padding(end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") }
        TextField(
            value = query, onValueChange = onChange, singleLine = true,
            modifier = Modifier.weight(1f).focusRequester(focus),
            placeholder = { Text("Pesquisar") }, shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() })
        )
        IconButton(onClick = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            runCatching { voice.launch(intent) }
        }) { Icon(Icons.Default.Mic, "Pesquisar por voz") }
        IconButton(onClick = onFilters) {
            BadgedBox(badge = { if (filterCount > 0) Badge { Text("$filterCount") } }) { Icon(Icons.Default.Tune, "Filtros") }
        }
    }
}

@Composable
fun SearchHistory(items: List<String>, onPick: (String) -> Unit, onFill: (String) -> Unit, onRemove: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(items) { q ->
            Row(Modifier.fillMaxWidth().clickable { onPick(q) }.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.History, null)
                Spacer(Modifier.width(22.dp))
                Text(q, Modifier.weight(1f), fontSize = 16.sp, maxLines = 2)
                IconButton(onClick = { onRemove(q) }) { Icon(Icons.Default.Close, "Apagar") }
                IconButton(onClick = { onFill(q) }) { Icon(Icons.Default.NorthWest, "Usar texto") }
            }
        }
    }
}

@Composable
fun YouScreen(
    modifier: Modifier, profile: Profile?, signedIn: Boolean, error: String?,
    history: List<Video>, liked: List<Video>, dark: Boolean, onTheme: () -> Unit, onSearch: () -> Unit,
    onSignIn: () -> Unit, onSignOut: () -> Unit, onClearHistory: () -> Unit, onSelect: (Video) -> Unit
) {
    val context = LocalContext.current
    Column(modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = onTheme) { Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "Tema") }
            IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Pesquisar") }
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(profile?.thumbnail.orEmpty(), profile?.name ?: "V", 72.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(profile?.name ?: if (signedIn) "Conta conectada" else "Você", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (!profile?.handle.isNullOrEmpty()) Text(profile!!.handle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (signedIn) {
                if (profile != null) Button(onClick = { openUrl(context, "https://www.youtube.com/channel/${profile.id}") }, modifier = Modifier.weight(1f)) { Text("Ver canal") }
                FilledTonalButton(onClick = onSignOut, modifier = Modifier.weight(1f)) { Text("Sair") }
            } else Button(onClick = onSignIn, modifier = Modifier.weight(1f)) { Text("Entrar com Google") }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        Shelf("Histórico", history, "Os vídeos que você assistir aparecem aqui", onSelect)
        if (history.isNotEmpty()) TextButton(onClick = onClearHistory, modifier = Modifier.padding(start = 6.dp)) { Text("Limpar histórico") }
        if (signedIn) Shelf("Vídeos curtidos", liked, "Nenhum vídeo curtido carregado", onSelect)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Shelf(title: String, videos: List<Video>, empty: String, onSelect: (Video) -> Unit) {
    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 10.dp))
    if (videos.isEmpty()) {
        Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        return
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(videos) { v ->
            Column(Modifier.width(150.dp).clickable { onSelect(v) }) {
                Box(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    AsyncImage(v.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    if (v.duration.isNotEmpty()) DurationTag(v, Modifier.align(Alignment.BottomEnd))
                }
                Text(v.title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(v.channel, fontSize = 12.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun BoxScope.ShortOverlay(video: Video, onSearch: () -> Unit) {
    val context = LocalContext.current
    val link = "https://www.youtube.com/shorts/${video.id}"
    IconButton(onClick = onSearch, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
        Icon(Icons.Default.Search, "Pesquisar", tint = Color.White)
    }
    Column(
        Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 90.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Action(Icons.Default.FavoriteBorder, video.likes.ifEmpty { "Curtir" }) { openUrl(context, link) }
        Action(Icons.Default.ChatBubbleOutline, "Comentários") { openUrl(context, link) }
        Action(Icons.Default.Share, "Enviar") { shareVideo(context, video.id) }
    }
    Column(
        Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .75f))))
            .padding(start = 14.dp, end = 90.dp, top = 30.dp, bottom = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(video.avatar, video.channel, 36.dp)
            Spacer(Modifier.width(10.dp))
            Text(video.channel, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(8.dp))
        Text(video.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(32.dp))
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}
