package com.dally.book
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import com.yandex.authsdk.YandexAuthLoginOptions
import com.yandex.authsdk.YandexAuthOptions
import com.yandex.authsdk.YandexAuthResult
import com.yandex.authsdk.YandexAuthSdk

class MainViewModel : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }
    private var prefs: android.content.SharedPreferences? = null
    private val _catalog = MutableStateFlow<List<StoryMeta>>(emptyList())
    val catalog: StateFlow<List<StoryMeta>> = _catalog
    private val _unlocked = MutableStateFlow(setOf("premium_all"))
    val unlocked: StateFlow<Set<String>> = _unlocked
    private val _read = MutableStateFlow(setOf<Int>())
    val read: StateFlow<Set<Int>> = _read
    private val _fav = MutableStateFlow(setOf<Int>())
    val fav: StateFlow<Set<Int>> = _fav
    private val _dark = MutableStateFlow(false)
    val dark: StateFlow<Boolean> = _dark
    private val _yandexLoggedIn = MutableStateFlow(false)
    val yandexLoggedIn: StateFlow<Boolean> = _yandexLoggedIn
    private val _yandexToken = MutableStateFlow<String?>(null)
    val yandexToken: StateFlow<String?> = _yandexToken
    private val _yandexUserName = MutableStateFlow<String?>(null)
    val yandexUserName: StateFlow<String?> = _yandexUserName
    private val _yandexUserEmail = MutableStateFlow<String?>(null)
    val yandexUserEmail: StateFlow<String?> = _yandexUserEmail
    private val storyCache = mutableMapOf<Int, Story>()

    fun init(context: android.content.Context) {
        prefs = context.getSharedPreferences("dally_prefs", android.content.Context.MODE_PRIVATE)
        _fav.value = prefs!!.getStringSet("fav", emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
        _read.value = prefs!!.getStringSet("read", emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
        _unlocked.value = prefs!!.getStringSet("unlocked", setOf("premium_all")).orEmpty().toSet()
        _dark.value = prefs!!.getBoolean("dark", false)
        val savedToken = prefs!!.getString("yandex_token", null)
        if (savedToken != null) {
            _yandexToken.value = savedToken
            _yandexLoggedIn.value = true
            _yandexUserName.value = prefs!!.getString("yandex_name", null)
            _yandexUserEmail.value = prefs!!.getString("yandex_email", null)
        }
        try {
            val raw = context.assets.open("content/catalog.json").bufferedReader().use { it.readText() }
            val cleaned = cleanJson(Json.parseToJsonElement(raw))
            _catalog.value = json.decodeFromString(cleaned.toString())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun cleanJson(el: JsonElement): JsonElement = when (el) {
        is JsonObject -> JsonObject(el.entries.associate { (k, v) -> k.trim() to cleanJson(v) })
        is JsonArray -> JsonArray(el.map { cleanJson(it) })
        is JsonPrimitive -> if (el.isString) JsonPrimitive(el.content.trim()) else el
    }

    fun loadStory(context: android.content.Context, id: Int): Story? {
        if (storyCache.containsKey(id)) return storyCache[id]
        return try {
            val meta = _catalog.value.find { it.id == id } ?: return null
            val fileName = if (id > 99) "content/stories/story_$id.json"
            else "content/stories/story_${id.toString().padStart(2, '0')}.json"
            val raw = context.assets.open(fileName).bufferedReader().use { it.readText() }
            val cleaned = cleanJson(Json.parseToJsonElement(raw))
            val framesData: StoryFrames = json.decodeFromString(cleaned.toString())
            val fullStory = Story(
                id = meta.id, title = meta.title, moral = meta.moral, color = meta.color,
                free = meta.free, tags = meta.tags, minutes = meta.minutes, chars = meta.chars,
                private = meta.private, audio = meta.audio,
                frames = framesData.frames, chapters = framesData.chapters,
                isNew = meta.isNew, type = meta.type
            )
            storyCache[id] = fullStory
            fullStory
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun toggleFav(id: Int) {
        _fav.value = if (id in _fav.value) _fav.value - id else _fav.value + id
        prefs?.edit()?.putStringSet("fav", _fav.value.map { it.toString() }.toSet())?.apply()
    }

    fun markRead(id: Int) {
        _read.value = _read.value + id
        prefs?.edit()?.putStringSet("read", _read.value.map { it.toString() }.toSet())?.apply()
    }

    fun toggleDark() {
        _dark.value = !_dark.value
        prefs?.edit()?.putBoolean("dark", _dark.value)?.apply()
    }

    fun unlock(productId: String) {
        _unlocked.value = _unlocked.value + productId
        prefs?.edit()?.putStringSet("unlocked", _unlocked.value)?.apply()
    }

    fun saveStoryState(storyId: Int, position: Long, frameIndex: Int) {
        prefs?.edit()?.apply {
            putLong("story_pos_$storyId", position)
            putInt("story_frame_$storyId", frameIndex)
            apply()
        }
    }

    fun loadStoryState(storyId: Int): Pair<Long, Int> {
        val pos = prefs?.getLong("story_pos_$storyId", 0L) ?: 0L
        val frame = prefs?.getInt("story_frame_$storyId", 0) ?: 0
        return Pair(pos, frame)
    }

    fun saveYandexToken(token: String) {
        _yandexToken.value = token
        _yandexLoggedIn.value = true
        prefs?.edit()?.putString("yandex_token", token)?.apply()
    }

    fun loadYandexProfile(token: String) {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            try {
                val url = URL("https://login.yandex.ru/info?format=json")
                val conn = url.openConnection() as HttpURLConnection
                conn.setRequestProperty("Authorization", "OAuth $token")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                val response = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonObj = Json.parseToJsonElement(response) as JsonObject
                val name = (jsonObj["display_name"] as? JsonPrimitive)?.content
                    ?: (jsonObj["real_name"] as? JsonPrimitive)?.content
                    ?: (jsonObj["login"] as? JsonPrimitive)?.content
                val email = (jsonObj["default_email"] as? JsonPrimitive)?.content
                withContext(Dispatchers.Main) {
                    _yandexUserName.value = name
                    _yandexUserEmail.value = email
                    prefs?.edit()?.apply {
                        putString("yandex_name", name)
                        putString("yandex_email", email)
                    }?.apply()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun logoutYandex() {
        _yandexToken.value = null
        _yandexLoggedIn.value = false
        _yandexUserName.value = null
        _yandexUserEmail.value = null
        prefs?.edit()?.apply {
            remove("yandex_token")
            remove("yandex_name")
            remove("yandex_email")
        }?.apply()
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var yandexSdk: YandexAuthSdk
    private lateinit var yandexLauncher: ActivityResultLauncher<YandexAuthLoginOptions>
    private lateinit var appViewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appViewModel = ViewModelProvider(this)[MainViewModel::class.java]
        appViewModel.init(applicationContext)
        yandexSdk = YandexAuthSdk.create(YandexAuthOptions(this))
        yandexLauncher = registerForActivityResult(yandexSdk.contract) { result ->
            when (result) {
                is YandexAuthResult.Success -> {
                    val token = result.token.value
                    android.util.Log.d("YandexAuth", "Token: $token")
                    appViewModel.saveYandexToken(token)
                    appViewModel.loadYandexProfile(token)
                    android.widget.Toast.makeText(this, "Вход выполнен", android.widget.Toast.LENGTH_SHORT).show()
                }
                is YandexAuthResult.Failure -> {
                    android.util.Log.e("YandexAuth", "Error: ${result.exception.message}")
                    android.widget.Toast.makeText(this, "Ошибка: ${result.exception.message}", android.widget.Toast.LENGTH_LONG).show()
                }
                YandexAuthResult.Cancelled -> {
                    android.widget.Toast.makeText(this, "Вход отменён", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
        setContent {
            val dark by appViewModel.dark.collectAsState()
            MaterialTheme(colorScheme = appColors(dark)) {
                AppScreen(vm = appViewModel, context = applicationContext, onYandexLogin = { startYandexLogin() })
            }
        }
    }

    private fun startYandexLogin() {
        yandexLauncher.launch(YandexAuthLoginOptions())
    }
}

// ================= МИНИ-ПЛЕЕР =================
@Composable
fun MiniPlayerBar(
    player: StoryPlayer,
    storyTitle: String?,
    storyAudioPath: String?,
    coverColor: String?,
    onOpenPlayer: () -> Unit
) {
    val isPlaying by player.playing.collectAsState()
    val position by player.currentPosition.collectAsState()
    val duration by player.duration.collectAsState()
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    var wasPlayingBeforeDrag by remember { mutableStateOf(false) }

    LaunchedEffect(isDragged) {
        if (isDragged) {
            wasPlayingBeforeDrag = isPlaying
            player.pause()
        } else if (wasPlayingBeforeDrag) {
            if (storyAudioPath != null) {
                player.play(storyAudioPath)
            }
            wasPlayingBeforeDrag = false
        }
    }

    if (storyTitle == null && position <= 0 && duration <= 0) return

    Surface(
        modifier = Modifier.fillMaxWidth().height(110.dp).clickable { onOpenPlayer() },
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(modifier = Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(coverColor?.let { parseColorSafe(it) } ?: Color.Gray))
                Spacer(Modifier.width(12.dp))
                Text(text = storyTitle ?: "Воспроизведение...", fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Surface(shape = RoundedCornerShape(50), color = coverColor?.let { parseColorSafe(it) } ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp).clickable {
                    if (isPlaying) player.pause()
                    else if (storyAudioPath != null) player.play(storyAudioPath)
                }) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(if (isPlaying) "⏸" else "▶", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (duration > 0) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = formatTime(position), fontSize = 11.sp, color = Color.Gray, modifier = Modifier.width(38.dp), textAlign = TextAlign.Center)
                    Slider(value = position.toFloat().coerceIn(0f, duration.toFloat()), onValueChange = { newPos -> player.seekTo(newPos.toLong()) }, valueRange = 0f..duration.toFloat(), interactionSource = interactionSource, modifier = Modifier.weight(1f).height(24.dp))
                    Text(text = formatTime(duration), fontSize = 11.sp, color = Color.Gray, modifier = Modifier.width(38.dp), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
fun AppScreen(vm: MainViewModel, context: android.content.Context, onYandexLogin: () -> Unit) {
    val catalog by vm.catalog.collectAsState()
    val unlocked by vm.unlocked.collectAsState()
    val read by vm.read.collectAsState()
    val fav by vm.fav.collectAsState()
    val dark by vm.dark.collectAsState()
    val yandexLoggedIn by vm.yandexLoggedIn.collectAsState()
    val yandexUserName by vm.yandexUserName.collectAsState()
    val yandexUserEmail by vm.yandexUserEmail.collectAsState()
    var currentStoryId by remember { mutableStateOf<Int?>(null) }
    var currentShelf by remember { mutableStateOf<String?>(null) }
    var showFamily by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    val player = remember { StoryPlayer(context) }
    val cacheManager = remember { MediaCacheManager(context) }
    LaunchedEffect(player) { player.cacheManager = cacheManager }
    DisposableEffect(Unit) { onDispose { player.release() } }
    var miniPlayerTitle by remember { mutableStateOf<String?>(null) }
    var miniPlayerColor by remember { mutableStateOf<String?>(null) }
    var miniPlayerAudioPath by remember { mutableStateOf<String?>(null) }

    val actions = StoryActions(
        onOpen = { meta ->
            if (vm.loadStory(context, meta.id) != null) {
                currentStoryId = meta.id
                miniPlayerTitle = meta.title
                miniPlayerColor = meta.color
                miniPlayerAudioPath = meta.audio
            }
        },
        onPaywall = { android.widget.Toast.makeText(context, "Покупки скоро появятся!", android.widget.Toast.LENGTH_SHORT).show() },
        onFav = { vm.toggleFav(it) },
        onShelf = { currentShelf = it },
        onFamily = { showFamily = true },
        onCustom = { },
        onPlayAll = { stories ->
            val tracks = stories.map { it.audio }
            player.playPlaylist(tracks)
            if (stories.isNotEmpty()) {
                currentStoryId = stories.first().id
                miniPlayerTitle = stories.first().title
                miniPlayerColor = stories.first().color
                miniPlayerAudioPath = stories.first().audio
            }
        },
        onAbout = { showAbout = true }
    )

    if (currentStoryId != null) {
        val story = vm.loadStory(context, currentStoryId!!)
        if (story != null) {
            val (savedPos, savedFrame) = vm.loadStoryState(currentStoryId!!)
            ReaderScreen(story = story, player = player, dark = dark, savedPosition = savedPos, savedFrameIndex = savedFrame, onSaveState = { pos, frame -> currentStoryId?.let { id -> if (pos >= 0 && frame >= 0) vm.saveStoryState(id, pos, frame) } }, onToggleDark = { vm.toggleDark() }, onBack = { currentStoryId = null }, onRead = { vm.markRead(it) })
            return
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f)) {
            if (currentShelf != null) {
                val key = currentShelf!!
                val filtered = when (key) {
                    "new" -> catalog.filter { it.isNew }
                    "fav" -> catalog.filter { it.id in fav }
                    "read" -> catalog.filter { it.id in read }
                    "big" -> catalog.filter { it.type.trim() == "big" }
                    else -> catalog.filter { s -> s.tags.any { it.trim() == key } }
                }
                ShelfScreen(key, filtered, unlocked, read, fav, actions) { currentShelf = null }
            } else if (showFamily) {
                FamilyScreen(catalog.filter { it.private }, unlocked, read, fav, actions) { showFamily = false }
            } else {
                HomeScreen(catalog.filter { !it.private }, unlocked, read, fav, catalog.count { it.private }, actions)
            }
        }
        Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
            if (yandexLoggedIn) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(36.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Text(text = (yandexUserName?.firstOrNull()?.uppercase() ?: "Я"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(text = yandexUserName ?: "Пользователь Яндекс", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (yandexUserEmail != null) Text(text = yandexUserEmail!!, fontSize = 11.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { vm.logoutYandex() }) { Text("Выйти") }
                }
            } else {
                Button(onClick = { onYandexLogin() }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text("Войти через Яндекс") }
            }
        }
        MiniPlayerBar(player = player, storyTitle = miniPlayerTitle, storyAudioPath = miniPlayerAudioPath, coverColor = miniPlayerColor, onOpenPlayer = {
            if (miniPlayerAudioPath != null) {
                val story = catalog.find { it.audio == miniPlayerAudioPath }
                if (story != null) currentStoryId = story.id
            }
        })
    }
    if (showAbout) AboutDialog(onDismiss = { showAbout = false })
}