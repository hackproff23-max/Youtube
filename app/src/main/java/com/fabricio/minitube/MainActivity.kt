package com.fabricio.minitube

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

private val Accent = Color(0xFFE62117)
private val demoVideos = listOf(
    Video("Como criar seu próprio aplicativo Android", "Dev Brasil", "124 mil visualizações • há 2 dias", "12:48", Color(0xFF263B56)),
    Video("Os melhores jogos para Android fraco", "Mobile Gamer", "82 mil visualizações • há 1 semana", "18:32", Color(0xFF355B45)),
    Video("Construindo um mundo do zero", "Pixel Studio", "45 mil visualizações • há 3 dias", "09:16", Color(0xFF68445A)),
    Video("Gameplay: aventura em mundo aberto", "Player Max", "210 mil visualizações • há 5 dias", "21:04", Color(0xFF76552D))
)
data class Video(val title: String, val channel: String, val stats: String, val duration: String, val color: Color)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MiniTubeApp() }
    }
}

@Composable
fun MiniTubeApp() {
    var tab by remember { mutableStateOf("Início") }
    var selected by remember { mutableStateOf<Video?>(null) }
    var query by remember { mutableStateOf("") }
    var dark by remember { mutableStateOf(false) }
    val scheme = if (dark) darkColorScheme(primary = Accent) else lightColorScheme(primary = Accent)
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (selected != null) {
                VideoPlayerScreen(selected!!, onBack = { selected = null })
            } else {
                Scaffold(
                    topBar = {
                        Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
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
                                    placeholder = { Text("Pesquisar vídeos") },
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Default.Search, null) },
                                    shape = RoundedCornerShape(24.dp)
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
                    when (tab) {
                        "Shorts" -> ShortsScreen(Modifier.padding(padding))
                        "Inscrições" -> EmptyState("Seus canais favoritos aparecerão aqui", Icons.Default.Subscriptions, Modifier.padding(padding))
                        "Biblioteca" -> EmptyState("Seu histórico e suas playlists aparecerão aqui", Icons.Default.VideoLibrary, Modifier.padding(padding))
                        "Pesquisar" -> VideoFeed(Modifier.padding(padding), demoVideos.filter {
                            it.title.contains(query, true) || it.channel.contains(query, true)
                        }, onSelect = { selected = it })
                        "Perfil" -> EmptyState("Entre para acompanhar seu conteúdo", Icons.Default.AccountCircle, Modifier.padding(padding))
                        else -> VideoFeed(Modifier.padding(padding), demoVideos, onSelect = { selected = it })
                    }
                }
            }
        }
    }
}

@Composable
fun VideoFeed(modifier: Modifier = Modifier, videos: List<Video>, onSelect: (Video) -> Unit) {
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Todos", "Jogos", "Música", "Ao vivo", "Tecnologia").forEachIndexed { index, item ->
                    Surface(color = if (index == 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(9.dp)) {
                        Text(item, color = if (index == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp), fontSize = 13.sp)
                    }
                }
            }
        }
        items(videos) { video ->
            Column(Modifier.fillMaxWidth().clickable { onSelect(video) }.padding(bottom = 18.dp)) {
                Box(Modifier.fillMaxWidth().height(205.dp).background(video.color), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayCircleFilled, null, tint = Color.White.copy(alpha = .9f), modifier = Modifier.size(58.dp))
                    Surface(Modifier.align(Alignment.BottomEnd).padding(8.dp), color = Color.Black.copy(alpha = .8f), shape = RoundedCornerShape(4.dp)) {
                        Text(video.duration, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(38.dp).background(video.color, CircleShape), contentAlignment = Alignment.Center) {
                        Text(video.channel.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(video.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${video.channel} • ${video.stats}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.MoreVert, null)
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
    val context = androidx.compose.ui.platform.LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri("https://storage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"))
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Voltar") }
            Text("MiniTube", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { this.player = player } },
            modifier = Modifier.fillMaxWidth().height(230.dp)
        )
        Column(Modifier.padding(16.dp)) {
            Text(video.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(video.stats, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(video.color, CircleShape), contentAlignment = Alignment.Center) {
                    Text(video.channel.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(video.channel, fontWeight = FontWeight.SemiBold)
                    Text("Canal", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = {}) { Text("Inscrever-se") }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AssistChip(onClick = {}, label = { Text("Gostei") }, leadingIcon = { Icon(Icons.Default.ThumbUp, null) })
                AssistChip(onClick = {}, label = { Text("Compartilhar") }, leadingIcon = { Icon(Icons.Default.Share, null) })
                AssistChip(onClick = {}, label = { Text("Salvar") }, leadingIcon = { Icon(Icons.Default.BookmarkAdd, null) })
            }
            Spacer(Modifier.height(16.dp))
            Text("Descrição", fontWeight = FontWeight.Bold)
            Text("Este é um vídeo de demonstração do MiniTube. O catálogo será conectado a uma fonte de vídeos nas próximas etapas.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
    }
}
