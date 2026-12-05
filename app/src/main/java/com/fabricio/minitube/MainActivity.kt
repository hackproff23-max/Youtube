package com.fabricio.minitube

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val Accent = Color(0xFFE62117)
private const val YT_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"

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

    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("minitube", Context.MODE_PRIVATE) }
    var token by remember { mutableStateOf<String?>(null) }
    var profile by remember { mutableStateOf<Profile?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }
    var subs by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var liked by remember { mutableStateOf<List<Video>>(emptyList()) }
    var accountLoading by remember { mutableStateOf(false) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var openChannel by remember { mutableStateOf<Channel?>(null) }
    var channelVideos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var channelLoading by remember { mutableStateOf(false) }
    var channelError by remember { mutableStateOf<String?>(null) }

    fun onAuthorized(r: AuthorizationResult) {
        val t = r.accessToken
        if (t != null) {
            token = t
            authError = null
            prefs.edit().putBoolean("signed", true).apply()
        } else authError = "O Google não devolveu o acesso."
    }

    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        try {
            onAuthorized(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(res.data))
        } catch (e: Exception) {
            authError = e.message ?: "Login cancelado"
        }
    }

    fun signIn(interactive: Boolean) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(YT_SCOPE))).build()
        Identity.getAuthorizationClient(context).authorize(request)
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    if (interactive) authLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else onAuthorized(r)
            }
            .addOnFailureListener { if (interactive) authError = it.message ?: "Falha no login" }
    }

    fun signOut() {
        token = null; profile = null; subs = emptyList(); liked = emptyList(); openChannel = null
        prefs.edit().putBoolean("signed", false).apply()
    }

    LaunchedEffect(Unit) { if (prefs.getBoolean("signed", false)) signIn(false) }

    LaunchedEffect(token) {
        val t = token ?: return@LaunchedEffect
        accountLoading = true
        accountError = null
        try {
            subs = YouTubeApi.subscriptions(t)
            liked = YouTubeApi.liked(t)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            accountError = e.message ?: "Erro ao carregar sua conta"
        }
        profile = try { YouTubeApi.profile(t) } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
        accountLoading = false
    }

    LaunchedEffect(openChannel) {
        val ch = openChannel ?: return@LaunchedEffect
        val t = token ?: return@LaunchedEffect
        channelLoading = true
        channelError = null
        channelVideos = emptyList()
        try {
            channelVideos = YouTubeApi.channelVideos(ch.id, t)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            channelError = e.message ?: "Erro ao carregar o canal"
        }
        channelLoading = false
    }

    BackHandler(enabled = selected != null || openChannel != null) {
        if (selected != null) selected = null else openChannel = null
    }

    var home by remember { mutableStateOf<List<Video>>(emptyList()) }
    var homeLoading by remember { mutableStateOf(true) }
    var homeError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    var shorts by remember { mutableStateOf<List<Video>>(emptyList()) }
    var shortsLoading by remember { mutableStateOf(false) }
    var shortsError by remember { mutableStateOf<String?>(null) }
    var shortsReload by remember { mutableIntStateOf(0) }

    var results by remember { mutableStateOf<List<Video>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf(SearchRequest()) }
    var filters by remember { mutableStateOf(SearchFilters()) }
    var showFilters by remember { mutableStateOf(false) }
    var nextPage by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var moreError by remember { mutableStateOf<String?>(null) }
    val searchList = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun runSearch(text: String, f: SearchFilters) {
        filters = f
        search = SearchRequest(search.id + 1, text, f)
    }

    fun loadMore() {
        val page = nextPage ?: return
        if (loadingMore) return
        val request = search
        loadingMore = true
        moreError = null
        scope.launch {
            try {
                val r = YouTubeApi.search(request.query, request.filters, page)
                if (search.id == request.id) {
                    results = (results + r.videos).distinctBy { it.id }
                    nextPage = r.nextPage
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (search.id == request.id) moreError = e.message ?: "Erro ao carregar mais"
            }
            if (search.id == request.id) loadingMore = false
        }
    }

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

    LaunchedEffect(tab, shortsReload) {
        if (tab != "Shorts" || (shorts.isNotEmpty() && shortsError == null)) return@LaunchedEffect
        shortsLoading = true
        shortsError = null
        try {
            shorts = YouTubeApi.shorts()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            shortsError = e.message ?: "Erro ao carregar Shorts"
        }
        shortsLoading = false
    }

    LaunchedEffect(search) {
        if (search.id == 0) return@LaunchedEffect
        searching = true
        searchError = null
        results = emptyList()
        nextPage = null
        loadingMore = false
        moreError = null
        searchList.scrollToItem(0)
        try {
            val r = YouTubeApi.search(search.query, search.filters)
            results = r.videos.distinctBy { it.id }
            nextPage = r.nextPage
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            searchError = e.message ?: "Erro na pesquisa"
        }
        searching = false
    }

    val focus = LocalFocusManager.current
    val scheme = if (dark) darkColorScheme(primary = Accent) else lightColorScheme(primary = Accent)
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (showFilters) {
                FilterSheet(filters, onDismiss = { showFilters = false }) { f ->
                    showFilters = false
                    filters = f
                    if (query.isNotBlank() || f.activeCount > 0) runSearch(query.trim(), f)
                    else search = SearchRequest()
                }
            }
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
                                MiniTubeLogo(width = 34.dp)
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
                                    trailingIcon = {
                                        IconButton(onClick = { showFilters = true }) {
                                            BadgedBox(badge = { if (filters.activeCount > 0) Badge { Text("${filters.activeCount}") } }) {
                                                Icon(Icons.Default.Tune, "Filtros")
                                            }
                                        }
                                    },
                                    keyboardActions = KeyboardActions(onSearch = {
                                        focus.clearFocus()
                                        if (query.isNotBlank() || filters.activeCount > 0) runSearch(query.trim(), filters)
                                    })
                                )
                                QuickFilterBar(filters, onOpen = { showFilters = true }) { f ->
                                    filters = f
                                    if (query.isNotBlank() || f.activeCount > 0) runSearch(query.trim(), f)
                                    else search = SearchRequest()
                                }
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
                        "Shorts" -> ShortsScreen(mod, shortsLoading, shortsError, shorts, onRetry = { shortsReload++ })
                        "Inscrições" -> when {
                            token == null -> SignInPrompt("Entre para ver seus canais inscritos", authError, mod) { signIn(true) }
                            openChannel != null -> Column(mod.fillMaxSize()) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { openChannel = null }) { Icon(Icons.Default.ArrowBack, "Voltar") }
                                    Text(openChannel!!.title, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                FeedContent(Modifier, channelLoading, channelError, channelVideos,
                                    onRetry = { val c = openChannel; openChannel = null; openChannel = c }, onSelect = { selected = it })
                            }
                            accountLoading -> Box(mod.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            accountError != null -> EmptyState(accountError!!, Icons.Default.ErrorOutline, mod)
                            else -> ChannelList(mod, subs) { openChannel = it }
                        }
                        "Biblioteca" -> when {
                            token == null -> SignInPrompt("Entre para ver os vídeos que você curtiu", authError, mod) { signIn(true) }
                            else -> FeedContent(mod, accountLoading, accountError, liked,
                                onRetry = { val t = token; token = null; token = t }, onSelect = { selected = it })
                        }
                        "Perfil" -> ProfileScreen(mod, profile, token != null, authError, onSignIn = { signIn(true) }, onSignOut = { signOut() })
                        "Pesquisar" -> {
                            if (search.id == 0) EmptyState("Digite algo ou escolha um filtro", Icons.Default.Search, mod)
                            else FeedContent(mod, searching, searchError, results,
                                onRetry = { runSearch(search.query, search.filters) }, onSelect = { selected = it },
                                listState = searchList,
                                footer = if (nextPage == null) null else ({
                                    LoadMore(loadingMore, moreError) { loadMore() }
                                }))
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
    onRetry: () -> Unit, onSelect: (Video) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    footer: (@Composable () -> Unit)? = null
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
        else -> VideoFeed(modifier, videos, onSelect, listState, footer)
    }
}

@Composable
fun VideoFeed(
    modifier: Modifier = Modifier, videos: List<Video>, onSelect: (Video) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    footer: (@Composable () -> Unit)? = null
) {
    LazyColumn(modifier.fillMaxSize(), state = listState) {
        items(videos, key = { it.id }) { video ->
            Column(Modifier.fillMaxWidth().clickable { onSelect(video) }.padding(bottom = 18.dp)) {
                Box(Modifier.fillMaxWidth().height(205.dp).background(Color(0xFF263B56))) {
                    AsyncImage(
                        model = video.thumbnail, contentDescription = video.title,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                    if (video.duration.isNotEmpty()) {
                        Surface(Modifier.align(Alignment.BottomEnd).padding(8.dp), color = if (video.live == "live") Accent else Color.Black.copy(alpha = .8f), shape = RoundedCornerShape(4.dp)) {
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
        if (videos.isEmpty()) item { EmptyState("Nenhum vídeo encontrado", Icons.Default.Search, Modifier.padding(vertical = 48.dp)) }
        if (footer != null) item { footer() }
    }
}

@Composable
fun ShortsScreen(modifier: Modifier, loading: Boolean, error: String?, videos: List<Video>, onRetry: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    when {
        loading -> Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        error != null -> Column(
            modifier.fillMaxSize().background(Color.Black).padding(24.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.ErrorOutline, null, modifier = Modifier.size(52.dp), tint = Color.LightGray)
            Spacer(Modifier.height(12.dp))
            Text(error, color = Color.LightGray)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Tentar de novo") }
        }
        videos.isEmpty() -> Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text("Nenhum Short encontrado", color = Color.LightGray)
        }
        else -> {
            val pager = rememberPagerState(pageCount = { videos.size })
            VerticalPager(state = pager, modifier = modifier.fillMaxSize().background(Color.Black)) { page ->
                val video = videos[page]
                val active = page == pager.currentPage && !pager.isScrollInProgress
                var ytPlayer by remember(video.id) { mutableStateOf<YouTubePlayer?>(null) }
                var playing by remember(video.id) { mutableStateOf(true) }
                Box(Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = video.thumbnail, contentDescription = null,
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
                    )
                    if (active) {
                        AndroidView(
                            factory = { ctx ->
                                YouTubePlayerView(ctx).apply {
                                    lifecycleOwner.lifecycle.addObserver(this)
                                    addYouTubePlayerListener(object : AbstractYouTubePlayerListener() {
                                        override fun onReady(youTubePlayer: YouTubePlayer) {
                                            ytPlayer = youTubePlayer
                                            youTubePlayer.loadVideo(video.id, 0f)
                                        }
                                        override fun onStateChange(
                                            youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState
                                        ) {
                                            when (state) {
                                                PlayerConstants.PlayerState.ENDED -> {
                                                    youTubePlayer.seekTo(0f)
                                                    youTubePlayer.play()
                                                }
                                                PlayerConstants.PlayerState.PLAYING -> playing = true
                                                PlayerConstants.PlayerState.PAUSED -> playing = false
                                                else -> {}
                                            }
                                        }
                                    })
                                }
                            },
                            onRelease = { it.release() },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    // Camada transparente: deixa o deslize vertical trocar de Short e o toque pausar/continuar
                    Box(
                        Modifier.fillMaxSize().pointerInput(video.id) {
                            detectTapGestures(onTap = {
                                val p = ytPlayer
                                if (p != null) { if (playing) p.pause() else p.play() }
                            })
                        }
                    )
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .75f))))
                            .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 20.dp)
                    ) {
                        Column {
                            Text(video.channel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(video.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        "SHORTS", color = Color.White, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(20.dp)
                    )
                }
            }
        }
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
            MiniTubeLogo(width = 28.dp)
            Spacer(Modifier.width(6.dp))
            Text("MiniTube", fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-1).sp)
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

@Composable
fun SignInPrompt(message: String, error: String?, modifier: Modifier = Modifier, onSignIn: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.AccountCircle, null, modifier = Modifier.size(58.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onSignIn) { Text("Entrar com Google") }
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
    }
}

@Composable
fun ProfileScreen(
    modifier: Modifier, profile: Profile?, signedIn: Boolean, error: String?,
    onSignIn: () -> Unit, onSignOut: () -> Unit
) {
    if (!signedIn) {
        SignInPrompt("Entre para acompanhar seu conteúdo", error, modifier, onSignIn)
        return
    }
    Column(modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(32.dp))
        if (profile != null && profile.thumbnail.isNotEmpty()) {
            AsyncImage(model = profile.thumbnail, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.size(96.dp).clip(CircleShape))
        } else {
            Icon(Icons.Default.AccountCircle, null, modifier = Modifier.size(96.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(14.dp))
        Text(profile?.name ?: "Conta conectada", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onSignOut) { Text("Sair") }
    }
}

@Composable
fun ChannelList(modifier: Modifier, channels: List<Channel>, onOpen: (Channel) -> Unit) {
    if (channels.isEmpty()) {
        EmptyState("Você ainda não tem inscrições", Icons.Default.Subscriptions, modifier)
        return
    }
    LazyColumn(modifier.fillMaxSize()) {
        items(channels, key = { it.id }) { ch ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(ch) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(model = ch.thumbnail, contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape))
                Spacer(Modifier.width(14.dp))
                Text(ch.title, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// Logo do MiniTube: retângulo arredondado com triângulo de play (preto no tema claro, branco no escuro)
@Composable
fun MiniTubeLogo(modifier: Modifier = Modifier, width: Dp = 32.dp) {
    val body = MaterialTheme.colorScheme.onSurface
    val triangle = MaterialTheme.colorScheme.surface
    Canvas(modifier.size(width, width * 0.7f)) {
        drawRoundRect(body, cornerRadius = CornerRadius(size.height * 0.3f))
        val play = Path().apply {
            moveTo(size.width * 0.40f, size.height * 0.28f)
            lineTo(size.width * 0.40f, size.height * 0.72f)
            lineTo(size.width * 0.68f, size.height * 0.50f)
            close()
        }
        drawPath(play, triangle)
    }
}
