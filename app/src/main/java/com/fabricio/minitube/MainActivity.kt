package com.fabricio.minitube

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.CancellationException

private val Accent = Color(0xFFE62117)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent { MiniTubeApp() }
    }
}

@Composable
fun MiniTubeApp() {
    var tab by remember { mutableStateOf("Início") }
    var selected by remember { mutableStateOf<Video?>(null) }
    var query by remember { mutableStateOf("") }
    var dark by remember { mutableStateOf(false) }

    // Ícones da barra de status e dos botões do celular: pretos no tema claro, brancos no escuro
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    var home by remember { mutableStateOf<List<Video>>(emptyList()) }
    var homeLoading by remember { mutableStateOf(true) }
    var homeError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    var results by remember { mutableStateOf<List<Video>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf(0 to "") }

    LaunchedEffect(reload) {
        homeLoading = true
        homeError = null
        try {
            home = YouTubeApi.popular()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            homeError = e.message ?: "Erro ao carregar vídeos"
        }
        homeLoading = false
    }

    LaunchedEffect(search) {
        val q = search.second
        if (q.isBlank()) return@LaunchedEffect
        searching = true
        searchError = null
        try {
            results = YouTubeApi.search(q)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            searchError = e.message ?: "Erro na pesquisa"
        }
        searching = false
    }

    val scheme = if (dark) darkColorScheme(primary = Accent) else lightColorScheme(primary = Accent)
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (selected != null) {
                VideoPlayerScreen(selected!!, onBack = { selected = null })
            } else {
                Scaffold(
                    topBar = {
                        Column(Modifier.background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                            Row(
                                Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.PlayCircleFilled, null, tint = Accent, modifier = Modifier.size(30.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("MiniTube", fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { dark = !dark }) {
                                    Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "Alternar tema")
                                }
                                IconButton(onClick = { tab = "Pesquisar" }) { Icon(Icons.Default.Search, "Pesquisar") }
                                IconButton(onClick = { tab = "Perfil" }) { Icon(Icons.Default.AccountCircle, "Perfil") }
                            }
                            if (tab == "Pesquisar") {
                                OutlinedTextField(
                                    value = query, onValueChange = { query = it },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                                    placeholder = { Text("Pesquisar no YouTube") },
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Default.Search, null) },
                                    shape = RoundedCornerShape(24.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { search = (search.first + 1) to query.trim() })
                                )
                            }
                        }
                    },
                    bottomBar = {
                        NavigationBar {
                            val destinations = listOf(
                                Triple("Início", Icons.Default.Home, "Início"),
                                Triple("Shorts", Icons.Default.PlayArrow, "Shorts"),
                                Triple("Inscrições", Icons.Default.Subscriptions, "Inscrições"),
                                Triple("Biblioteca", Icons.Default.VideoLibrary, "Biblioteca")
                            )
                            destinations.forEach { (label, icon, value) ->
                                NavigationBarItem(
                                    selected = tab == value, onClick = { tab = value },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, fontSize = 10.sp) }
                                )
                            }
                        }
                    }
                ) { padding ->
                    val mod = Modifier.padding(padding)
                    when (tab) {
                        "Shorts" -> ShortsScreen(mod)
                        "Inscrições" -> EmptyState("Seus canais favoritos aparecerão aqui", Icons.Default.Subscriptions, mod)
                        "Biblioteca" -> EmptyState("Seu histórico e suas playlists aparecerão aqui", Icons.Default.VideoLibrary, mod)
                        "Perfil" -> EmptyState("Entre para acompanhar seu conteúdo", Icons.Default.AccountCircle, mod)
                        "Pesquisar" -> {
                            if (search.second.isBlank()) EmptyState("Digite algo e toque em pesquisar", Icons.Default.Search, mod)
                            else FeedContent(mod, searching, searchError, results,
                                onRetry = { search = (search.first + 1) to search.second }, onSelect = { selected = it })
                        }
                        else -> FeedContent(mod, homeLoading, homeError, home,
                            onRetry = { reload++ }, onSelect = { selected = it })
                    }
                }
            }
        }
    }
}

@Composable
fun FeedContent(
    modifier: Modifier, loading: Boolean, error: String?, videos: List<Video>,
    onRetry: () -> Unit, onSelect: (Video) -> Unit
) {
    when {
        loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        error != null -> Column(
            modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.ErrorOutline, null, modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text(error, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Tentar de novo") }
        }
        else -> VideoFeed(modifier, videos, onSelect)
    }
}

@Composable
fun VideoFeed(modifier: Modifier = Modifier, videos: List<Video>, onSelect: (Video) -> Unit) {
    LazyColumn(modifier.fillMaxSize()) {
        items(videos, key = { it.id }) { video ->
            Column(Modifier.fillMaxWidth().clickable { onSelect(video) }.padding(bottom = 18.dp)) {
                Box(Modifier.fillMaxWidth().height(205.dp).background(Color(0xFF263B56))) {
                    AsyncImage(
                        model = video.thumbnail, contentDescription = video.title,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                    if (video.duration.isNotEmpty()) {
                        Surface(Modifier.align(Alignment.BottomEnd).padding(8.dp), color = Color.Black.copy(alpha = .8f), shape = RoundedCornerShape(4.dp)) {
                            Text(video.duration, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                        Text(video.channel.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(video.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${video.channel} • ${video.stats}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
        }
        if (videos.isEmpty()) item { EmptyState("Nenhum vídeo encontrado", Icons.Default.Search) }
    }
}

@Composable
fun ShortsScreen(modifier: Modifier = Modifier) {
    var index by remember { mutableIntStateOf(0) }
    val clips = listOf("Descubra novos jogos!", "Dicas rápidas para Android", "Pixel art em poucos segundos")
    Box(modifier.fillMaxSize().background(Color(0xFF171717))) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.PlayCircleFilled, null, tint = Color.White, modifier = Modifier.size(76.dp))
            Spacer(Modifier.height(20.dp))
            Text(clips[index], color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Short ${index + 1} • demonstração", color = Color.LightGray)
            Spacer(Modifier.height(22.dp))
            Button(onClick = { index = (index + 1) % clips.size }) { Text("Próximo Short") }
        }
        Text("SHORTS", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopStart).padding(20.dp))
    }
}

@Composable
fun EmptyState(message: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, modifier = Modifier.size(58.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun VideoPlayerScreen(video: Video, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") }
            Text("MiniTube", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        AndroidView(
            factory = { ctx ->
                YouTubePlayerView(ctx).apply {
                    lifecycleOwner.lifecycle.addObserver(this)
                    addYouTubePlayerListener(object : AbstractYouTubePlayerListener() {
                        override fun onReady(youTubePlayer: YouTubePlayer) {
                            youTubePlayer.loadVideo(video.id, 0f)
                        }
                    })
                }
            },
            onRelease = { it.release() },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        )
        LazyColumn(Modifier.padding(horizontal = 16.dp)) {
            item {
                Spacer(Modifier.height(12.dp))
                Text(video.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(video.stats, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                        Text(video.channel.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(video.channel, fontWeight = FontWeight.SemiBold)
                        Text("Canal", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AssistChip(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "https://youtu.be/${video.id}")
                        }
                        context.startActivity(Intent.createChooser(send, "Compartilhar"))
                    }, label = { Text("Compartilhar") }, leadingIcon = { Icon(Icons.Default.Share, null) })
                }
                Spacer(Modifier.height(16.dp))
                Text("Descrição", fontWeight = FontWeight.Bold)
                Text(video.description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
