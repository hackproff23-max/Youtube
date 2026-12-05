package com.fabricio.minitube

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.CancellationException

val MiniPlayerHeight = 102.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(
    initial: Video, related: List<Video>, subscribed: Boolean,
    minimized: Boolean, onMinimize: () -> Unit, onExpand: () -> Unit,
    onClose: () -> Unit, onSelect: (Video) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var video by remember { mutableStateOf(initial) }
    var comments by remember { mutableStateOf<List<Comment>?>(null) }
    var commentsError by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showDescription by remember { mutableStateOf(false) }
    val link = "https://www.youtube.com/watch?v=${initial.id}"

    LaunchedEffect(Unit) {
        if (initial.channelId.isEmpty()) {
            try { YouTubeApi.video(initial.id)?.let { video = it } }
            catch (e: Exception) { if (e is CancellationException) throw e }
        }
    }
    LaunchedEffect(Unit) {
        try { comments = YouTubeApi.comments(initial.id) }
        catch (e: Exception) {
            if (e is CancellationException) throw e
            commentsError = true
        }
    }

    val prefs = remember { context.getSharedPreferences("minitube", Context.MODE_PRIVATE) }
    var fullscreen by remember { mutableStateOf(false) }
    var stretch by remember { mutableStateOf(prefs.getBoolean("stretch", true)) }
    val activity = context as Activity
    val view = LocalView.current

    DisposableEffect(fullscreen) {
        // Guarda o valor deste efeito: no onDispose, "fullscreen" já tem o valor novo
        val applied = fullscreen
        val bars = WindowCompat.getInsetsController(activity.window, view)
        if (fullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (applied) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                bars.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    BackHandler(enabled = !minimized) { if (fullscreen) fullscreen = false else onMinimize() }

    Box(Modifier.fillMaxSize()) {
    Column(
        if (minimized) Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 53.dp)
            .fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
        else Modifier.fillMaxSize()
            .background(if (fullscreen) Color.Black else MaterialTheme.colorScheme.background)
            .pointerInput(Unit) { detectTapGestures { } } // não deixa o toque passar para a tela de trás
            .then(if (fullscreen) Modifier else Modifier.navigationBarsPadding())
    ) {
        // Faixa atrás da barra de status, sem cobrir o player oficial
        if (!fullscreen && !minimized) Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding().height(40.dp)
        ) {
            IconButton(onClick = onMinimize) { Icon(Icons.Default.KeyboardArrowDown, "Fechar") }
        }
        Row(
            if (fullscreen) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
        BoxWithConstraints(
            when {
                fullscreen -> Modifier.fillMaxSize()
                minimized -> Modifier.width(180.dp).height(MiniPlayerHeight)
                else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            },
            contentAlignment = Alignment.Center
        ) {
            // Maior área 16:9 que cabe; no modo esticar, a imagem é ampliada até as bordas sem cortar
            val width = minOf(maxWidth, maxHeight * (16f / 9f))
            val height = width * (9f / 16f)
            val scaleW = if (fullscreen && stretch) maxWidth / width else 1f
            val scaleH = if (fullscreen && stretch) maxHeight / height else 1f
            AndroidView(
                factory = { ctx ->
                    YouTubePlayerView(ctx).apply {
                        lifecycleOwner.lifecycle.addObserver(this)
                        addYouTubePlayerListener(object : AbstractYouTubePlayerListener() {
                            override fun onReady(youTubePlayer: YouTubePlayer) {
                                youTubePlayer.loadVideo(initial.id, 0f)
                            }
                        })
                    }
                },
                update = { it.scaleX = scaleW; it.scaleY = scaleH },
                onRelease = { it.release() },
                modifier = Modifier.size(width, height)
            )
            // Botão de expandir dentro do player, à esquerda do ícone de som
            if (!fullscreen && !minimized) IconButton(
                onClick = { fullscreen = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 131.dp)
            ) { Icon(Icons.Default.Fullscreen, "Tela cheia", tint = Color.White, modifier = Modifier.size(30.dp)) }
            if (fullscreen) Column(Modifier.align(Alignment.CenterStart).padding(8.dp)) {
                FullButton(Icons.Default.FullscreenExit, "Sair da tela cheia") { fullscreen = false }
                Spacer(Modifier.height(8.dp))
                FullButton(Icons.Default.AspectRatio, if (stretch) "Ajustar" else "Esticar") {
                    stretch = !stretch
                    prefs.edit().putBoolean("stretch", stretch).apply()
                }
            }
        }
        if (minimized) {
            Column(Modifier.weight(1f).clickable(onClick = onExpand).padding(8.dp)) {
                Text(video.title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.channel, fontSize = 11.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onExpand) { Icon(Icons.Default.KeyboardArrowUp, "Abrir") }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Fechar") }
        }
        }
        if (!fullscreen && !minimized) LazyColumn(Modifier.weight(1f)) {
            item {
                Column(Modifier.fillMaxWidth().clickable { showDescription = true }.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(video.title, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    val likes = if (video.likes.isEmpty()) "" else " • ${video.likes} gostei"
                    Text("${video.channel} • ${video.stats}$likes ...mais", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Avatar(video.avatar, video.channel, 40.dp)
                    Button(onClick = {
                        openUrl(context, if (video.channelId.isEmpty()) link else "https://www.youtube.com/channel/${video.channelId}")
                    }) { Text(if (subscribed) "Inscrito" else "Inscrever-se") }
                    Pill(Icons.Outlined.ThumbUp, video.likes.ifEmpty { "Gostei" }) { openUrl(context, link) }
                    Pill(Icons.Outlined.ThumbDown, null) { openUrl(context, link) }
                    Pill(Icons.Default.Share, "Compartilhar") { shareVideo(context, video.id) }
                    Pill(Icons.Default.OpenInNew, "YouTube") { openUrl(context, link) }
                }
                Column(
                    Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { showComments = true }.padding(12.dp)
                ) {
                    Text("Comentários ${video.comments}", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    val first = comments?.firstOrNull()
                    when {
                        commentsError -> Text("Comentários indisponíveis", fontSize = 13.sp)
                        comments == null -> Text("Carregando...", fontSize = 13.sp)
                        first == null -> Text("Nenhum comentário", fontSize = 13.sp)
                        else -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(first.avatar, first.author, 28.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(first.text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            items(related, key = { it.id }) { v -> VideoCard(v) { onSelect(v) } }
        }
    }
    }

    if (showDescription && !fullscreen && !minimized) {
        ModalBottomSheet(onDismissRequest = { showDescription = false }) {
            LazyColumn(Modifier.fillMaxHeight(0.7f).padding(horizontal = 16.dp)) {
                item {
                    Text(video.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(video.stats, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Text(video.description, fontSize = 14.sp)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
    if (showComments && !fullscreen && !minimized) {
        ModalBottomSheet(onDismissRequest = { showComments = false }) {
            LazyColumn(Modifier.fillMaxHeight(0.7f).padding(horizontal = 16.dp)) {
                item { Text("Comentários ${video.comments}", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                items(comments.orEmpty()) { c ->
                    Row(Modifier.padding(top = 16.dp)) {
                        Avatar(c.avatar, c.author, 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(c.author, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(c.text, fontSize = 14.sp)
                            Text("${c.likes} gostei", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item {
                    TextButton(onClick = { openUrl(context, link) }) { Text("Comentar no YouTube") }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun Pill(icon: ImageVector, label: String?, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label ?: "Não gostei", Modifier.size(20.dp))
        if (label != null) {
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp)
        }
    }
}

@Composable
private fun FullButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .5f))) {
        Icon(icon, label, tint = Color.White)
    }
}
