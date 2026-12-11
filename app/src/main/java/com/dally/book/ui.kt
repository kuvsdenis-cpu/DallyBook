package com.dally.book
import android.content.Context
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ================= ХЕЛПЕРЫ =================
@Composable
fun cloudBitmap(name: String): androidx.compose.ui.graphics.ImageBitmap? {
    val ctx = LocalContext.current
    val cacheManager = remember { MediaCacheManager(ctx) }
    var bitmap by remember(name) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var isLoading by remember(name) { mutableStateOf(true) }
    LaunchedEffect(name) {
        if (name.isBlank()) { isLoading = false; return@LaunchedEffect }
        val cachedPath = cacheManager.getCachedPath("images", name)
        if (cachedPath != null) {
            bitmap = BitmapFactory.decodeFile(cachedPath)?.asImageBitmap()
            isLoading = false
            return@LaunchedEffect
        }
        val downloadedPath = cacheManager.downloadFile("images", name)
        if (downloadedPath != null) {
            bitmap = BitmapFactory.decodeFile(downloadedPath)?.asImageBitmap()
        }
        isLoading = false
    }
    return if (isLoading) {
        remember {
            android.graphics.Bitmap.createBitmap(100, 100, android.graphics.Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.LTGRAY)
            }.asImageBitmap()
        }
    } else {
        bitmap
    }
}

fun parseColorSafe(s: String): Color = try {
    Color(android.graphics.Color.parseColor(s))
} catch (e: Exception) {
    Color(0xFFCCCCCC)
}

fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(java.util.Locale.getDefault(), "%02d:%02d", minutes, seconds)
}

// ================= ДОМ =================
@Composable
fun HomeScreen(
    catalog: List<StoryMeta>, unlocked: Set<String>, read: Set<Int>, fav: Set<Int>,
    familyCount: Int, actions: StoryActions
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("dally_prefs", Context.MODE_PRIVATE) }
    val categories = TAG_META.map { (tag, meta) ->
        tag to catalog.filter { s -> s.tags.any { it.trim() == tag.trim() } }
    }.filter { it.second.isNotEmpty() }
    val homeScrollState = rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) {
        androidx.compose.foundation.ScrollState(0)
    }
    Column(Modifier.fillMaxSize().verticalScroll(homeScrollState).background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("🌙 DallyBook", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SparksBadge(prefs)
                if (familyCount > 0) {
                    Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF7E57C2), modifier = Modifier.clickable { actions.onFamily() }) {
                        Text("👨‍👩‍👦 Семья", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF2196F3), modifier = Modifier.clickable { actions.onAbout() }) {
                    Text("ℹ️", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
        cloudBitmap("cover.jpg")?.let { bmp ->
            Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(170.dp).padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)))
        }
        Text("Категории", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
        val configuration = LocalConfiguration.current
        val screenWidth = configuration.screenWidthDp.dp
        val columns = if (screenWidth > 600.dp) 3 else 2
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            LazyVerticalGridWrapper(columns, categories, catalog, fav, actions, ctx)
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { actions.onCustom(); Toast.makeText(ctx, "Скоро: история про вашего ребёнка ✨", Toast.LENGTH_SHORT).show() }, modifier = Modifier.fillMaxWidth().padding(16.dp), colors = ButtonDefaults.buttonColors(Color(0xFFFF7043))) {
            Text("🎁 История про вашего ребёнка", fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
fun LazyVerticalGridWrapper(columns: Int, categories: List<Pair<String, List<StoryMeta>>>, catalog: List<StoryMeta>, fav: Set<Int>, actions: StoryActions, ctx: Context) {
    val gridItems = mutableListOf<Triple<String, String, List<StoryMeta>>>()
    val innerStories = catalog.filter { s -> s.tags.any { it.trim() == "inner" } }
    if (innerStories.isNotEmpty()) gridItems.add(Triple("inner", "🌌 Даллий и тайны тела", innerStories))
    val newStories = catalog.filter { it.isNew }
    if (newStories.isNotEmpty()) gridItems.add(Triple("new", "🆕 Новинки", newStories))
    val bigStories = catalog.filter { it.type.trim() == "big" }
    if (bigStories.isNotEmpty()) gridItems.add(Triple("big", "📚 Большие", bigStories))
    val favStories = catalog.filter { it.id in fav }
    if (favStories.isNotEmpty()) gridItems.add(Triple("fav", "❤️ Избранное", favStories))
    categories.forEach { (tag, list) -> gridItems.add(Triple(tag, TAG_META[tag]?.name ?: tag, list)) }
    val rows = gridItems.chunked(columns)
    Column {
        rows.forEach { rowItems ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                rowItems.forEach { item -> CategoryCard(item.first, item.second, item.third, actions, modifier = Modifier.weight(1f).padding(end = 8.dp)) }
                repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f).padding(end = 8.dp)) }
            }
        }
    }
}

@Composable
fun CategoryCard(key: String, title: String, stories: List<StoryMeta>, actions: StoryActions, modifier: Modifier = Modifier) {
    val coverStory = stories.firstOrNull()
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp, modifier = modifier.height(120.dp).clickable { actions.onShelf(key) }) {
        Box {
            if (coverStory != null) {
                Box(Modifier.fillMaxSize().background(parseColorSafe(coverStory.color)))
                cloudBitmap(coverStory.cover)?.let { bmp ->
                    Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(0.6f))
                }
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)), contentAlignment = Alignment.Center) {
                Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
            }
            Text("${stories.size}", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(0.5f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
    }
}

// ================= ПОЛКА =================
@Composable
fun ShelfScreen(key: String, list: List<StoryMeta>, unlocked: Set<String>, read: Set<Int>, fav: Set<Int>, actions: StoryActions, onBack: () -> Unit) {
    val title = if (key == "inner") "🌌 Даллий и тайны тела" else SPECIAL_NAMES[key] ?: TAG_META[key]?.name ?: key
    BackHandler { onBack() }
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val columns = if (screenWidth > 600.dp) 3 else 2
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { onBack() }) {
                Text("←", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            }
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).weight(1f))
            Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF66BB6A), modifier = Modifier.clickable { actions.onPlayAll(list) }) {
                Text("▶ Всё", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        val rows = list.chunked(columns)
        val shelfScrollState = rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) }
        Column(Modifier.verticalScroll(shelfScrollState).padding(horizontal = 16.dp)) {
            rows.forEach { rowItems ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    rowItems.forEach { s -> StoryCard(s, unlocked, read, fav, actions, modifier = Modifier.weight(1f).padding(end = 8.dp)) }
                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f).padding(end = 8.dp)) }
                }
            }
        }
    }
}

@Composable
fun StoryCard(s: StoryMeta, unlocked: Set<String>, read: Set<Int>, fav: Set<Int>, actions: StoryActions, modifier: Modifier = Modifier) {
    val locked = !isUnlocked(s, unlocked)
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, modifier = modifier) {
        Column {
            Box(Modifier.fillMaxWidth().height(90.dp).background(parseColorSafe(s.color)).clickable { if (locked) actions.onPaywall() else actions.onOpen(s) }) {
                cloudBitmap(s.cover)?.let { bmp ->
                    Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                if (locked) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) { Text("🔒", fontSize = 26.sp) }
                if (s.isNew) Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFFF5252), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) { Text("NEW", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) }
                if (s.id in read) Text("✅", fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 8.dp, end = 8.dp)) {
                Text(s.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(if (s.id in fav) "❤️" else "🤍", fontSize = 14.sp, modifier = Modifier.clickable { actions.onFav(s.id) })
            }
            Text("⏱ ${s.minutes} мин", fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
        }
    }
}

@Composable
fun FamilyScreen(list: List<StoryMeta>, unlocked: Set<String>, read: Set<Int>, fav: Set<Int>, actions: StoryActions, onBack: () -> Unit) {
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF7E57C2), modifier = Modifier.clickable { onBack() }) {
                Text("←", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            }
            Text("👨‍👩‍👦 Семейная полка", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(start = 12.dp))
        }
        Text("Любимые герои семьи — только для своих.", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
        val shelfScrollState = rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) }
        Column(Modifier.verticalScroll(shelfScrollState).padding(horizontal = 16.dp)) {
            list.forEach { s -> Row(Modifier.padding(vertical = 6.dp)) { StoryCard(s, unlocked, read, fav, actions) } }
        }
    }
}

// ================= ЧИТАЛКА =================
@Composable
fun ReaderScreen(
    story: Story, player: StoryPlayer, dark: Boolean,
    savedPosition: Long, savedFrameIndex: Int,
    onSaveState: (Long, Int) -> Unit, onToggleDark: () -> Unit,
    onBack: () -> Unit, onRead: (Int) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val unifiedFrames = remember(story) { story.flattenChapters() }
    val chapterStartIndices = remember(story) {
        val indices = mutableListOf<Int>()
        var currentIdx = 0
        for (chapter in story.chapters) {
            indices.add(currentIdx)
            currentIdx += chapter.frames.size
        }
        indices
    }
    val pagerState = rememberPagerState(
        initialPage = if (savedFrameIndex < unifiedFrames.size) savedFrameIndex else 0,
        pageCount = { unifiedFrames.size }
    )
    val isPlaying by player.playing.collectAsState()
    val duration by player.duration.collectAsState()
    val position by player.currentPosition.collectAsState()
    val loadState by player.loadState.collectAsState()
    var showCampfire by remember { mutableStateOf(false) }
    var showCinemaMode by remember { mutableStateOf(false) }
    val allImgs = unifiedFrames.map { it.img }.filter { it.isNotBlank() }
    var fullStart by remember { mutableStateOf<Int?>(null) }
    val sliderInteractionSource = remember { MutableInteractionSource() }
    val isDragging by sliderInteractionSource.collectIsDraggedAsState()
    var sliderPosition by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(position, isDragging) {
        if (!isDragging) sliderPosition = position.toFloat()
    }
    LaunchedEffect(story.id) {
        if (story.audio.isNotBlank()) player.playFromCloud(story.audio)
    }
    LaunchedEffect(duration, savedPosition) {
        if (duration > 0 && savedPosition > 0 && position < 1000L) {
            player.seekTo(savedPosition)
            sliderPosition = savedPosition.toFloat()
        }
    }
    LaunchedEffect(position) {
        val targetIndex = unifiedFrames.indexOfLast { it.timeOffsetMs <= position && it.timeOffsetMs != -1L }
        if (targetIndex != -1 && targetIndex != pagerState.currentPage) pagerState.scrollToPage(targetIndex)
    }
    DisposableEffect(Unit) { onDispose { onSaveState(position, pagerState.currentPage) } }
    BackHandler { onSaveState(position, pagerState.currentPage); onBack() }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).background(parseColorSafe(story.color).copy(alpha = 0.12f))) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = parseColorSafe(story.color), modifier = Modifier.clickable { onSaveState(position, pagerState.currentPage); onBack() }) {
                    Text("←", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                }
                Text(story.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF455A64), modifier = Modifier.padding(start = 6.dp).clickable { onToggleDark() }) {
                    Text(if (dark) "☀️" else "🌙", fontSize = 14.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            if (story.chapters.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    story.chapters.forEachIndexed { index, chapter ->
                        val startIdx = chapterStartIndices.getOrElse(index) { 0 }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (pagerState.currentPage >= startIdx && (index == story.chapters.size - 1 || pagerState.currentPage < chapterStartIndices[index + 1])) parseColorSafe(story.color) else Color(0xFFE0E0E0),
                            modifier = Modifier.padding(end = 6.dp).clickable { scope.launch { pagerState.animateScrollToPage(startIdx) } }
                        ) {
                            Text(
                                chapter.title.ifBlank { "Гл. ${index + 1}" },
                                color = if (pagerState.currentPage >= startIdx && (index == story.chapters.size - 1 || pagerState.currentPage < chapterStartIndices[index + 1])) Color.White else Color.DarkGray,
                                fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
            if (story.audio.isNotBlank()) {
                Column(Modifier.padding(top = 8.dp)) {
                    // Индикатор загрузки
                    when (val state = loadState) {
                        is AudioLoadState.Loading -> {
                            val progress = state.progress
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("⬇️ Загрузка аудио...", fontSize = 12.sp, color = Color.Gray)
                                    Text("${(progress * 100).toInt()}%", fontSize = 12.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                                }
                                LinearProgressIndicator(
                                    progress = progress,
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    color = parseColorSafe(story.color)
                                )
                            }
                        }
                        is AudioLoadState.Error -> {
                            Text("❌ ${state.message}", fontSize = 12.sp, color = Color.Red, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        else -> {}
                    }
                    if (duration > 0) {
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(text = formatTime(position), fontSize = 12.sp, color = Color.Gray, modifier = Modifier.width(44.dp), textAlign = TextAlign.Center)
                            Slider(
                                value = sliderPosition.coerceIn(0f, duration.toFloat()),
                                onValueChange = { newPos -> sliderPosition = newPos },
                                onValueChangeFinished = { player.seekTo(sliderPosition.toLong()) },
                                valueRange = 0f..duration.toFloat(),
                                interactionSource = sliderInteractionSource,
                                modifier = Modifier.weight(1f)
                            )
                            Text(text = formatTime(duration), fontSize = 12.sp, color = Color.Gray, modifier = Modifier.width(44.dp), textAlign = TextAlign.Center)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.size(48.dp).clickable { player.skipBackward() }) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) { Text("⏪", fontSize = 20.sp) }
                        }
                        Surface(shape = RoundedCornerShape(50), color = Color(0xFF9C27B0), shadowElevation = 2.dp, modifier = Modifier.size(48.dp).clickable { showCinemaMode = true }) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) { Text("🎬", fontSize = 20.sp) }
                        }
                        Surface(shape = RoundedCornerShape(50), color = parseColorSafe(story.color), modifier = Modifier.size(56.dp).clickable {
                            if (isPlaying) player.pause() else player.playFromCloud(story.audio)
                        }) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) { Text(if (isPlaying) "⏸" else "▶", color = Color.White, fontSize = 26.sp) }
                        }
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.size(48.dp).clickable { player.skipForward() }) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) { Text("⏩", fontSize = 20.sp) }
                        }
                    }
                }
            }
        }
        if (unifiedFrames.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("История пока без кадров 📖", fontSize = 16.sp, color = Color.Gray) }
        } else {
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                val frame = unifiedFrames[page]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    if (frame.isChapterStart && frame.chapterTitle.isNotBlank()) {
                        Text(frame.chapterTitle, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = parseColorSafe(story.color), modifier = Modifier.padding(bottom = 12.dp))
                    }
                    cloudBitmap(frame.img)?.let { bmp ->
                        Image(
                            bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(18.dp)).clickable { fullStart = page }
                        )
                    }
                    frame.paras.forEach { p ->
                        Text(p, fontSize = 17.sp, lineHeight = 26.sp, color = if (dark) Color(0xFFECEFF1) else Color(0xFF37474F), modifier = Modifier.padding(top = 12.dp))
                    }
                    if (page == unifiedFrames.size - 1) {
                        if (story.moral.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFFFF3E0), modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                                Text("💡 " + story.moral, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE65100), modifier = Modifier.padding(12.dp))
                            }
                        }
                        Button(onClick = { showCampfire = true }, colors = ButtonDefaults.buttonColors(Color(0xFFFF7043)), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                            Text("🔥 Костёр Даллия", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
            Text("${pagerState.currentPage + 1} / ${unifiedFrames.size}", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp), color = Color.Gray, fontSize = 12.sp)
        }
    }
    if (showCampfire) {
        CampfireDialog(ctx, ctx.getSharedPreferences("dally_prefs", Context.MODE_PRIVATE), story.id, unifiedFrames.lastOrNull()?.img ?: "", pagerState.currentPage) { showCampfire = false }
    }
    fullStart?.let { start -> FullscreenGallery(allImgs, start) { fullStart = null } }
    if (showCinemaMode) CinemaModeScreen(story = story, player = player, onBack = { showCinemaMode = false })
}

@Composable
fun FullscreenGallery(images: List<String>, start: Int, onDismiss: () -> Unit) {
    if (images.isEmpty()) return
    var index by remember { mutableIntStateOf(start.coerceIn(0, images.size - 1)) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val down = awaitFirstDown()
                    val up = waitForUpOrCancellation() ?: continue
                    val dx = up.position.x - down.position.x
                    when {
                        dx < -60 -> if (index < images.size - 1) index++
                        dx > 60 -> if (index > 0) index--
                        else -> onDismiss()
                    }
                }
            }
        }) {
            val name = images[index]
            val bmp = cloudBitmap(name)
            bmp?.let {
                Image(bitmap = it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Text("${index + 1} / ${images.size}", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.TopCenter).padding(10.dp).background(Color.Black.copy(0.5f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd)) {
                Text("✕", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ================= РЕЖИМ КИНО =================
@Composable
fun CinemaModeScreen(story: Story, player: StoryPlayer, onBack: () -> Unit) {
    val position by player.currentPosition.collectAsState()
    val duration by player.duration.collectAsState()
    val isPlaying by player.playing.collectAsState()
    val unifiedFrames = remember(story) { story.flattenChapters() }
    val framesWithImages = remember(unifiedFrames) { unifiedFrames.filter { it.img.isNotBlank() } }
    var showUI by remember { mutableStateOf(true) }
    var rotationAngle by remember { mutableFloatStateOf(0f) }
    val currentIndex = if (framesWithImages.isEmpty()) 0
    else {
        val hasExactTimings = framesWithImages.any { it.timeOffsetMs > 0 }
        if (hasExactTimings) {
            val timedFrames = framesWithImages.filter { it.timeOffsetMs > 0 }
            if (timedFrames.isNotEmpty()) {
                val matchedFrame = timedFrames.lastOrNull { it.timeOffsetMs <= position }
                if (matchedFrame != null) framesWithImages.indexOf(matchedFrame).coerceAtLeast(0) else 0
            } else {
                val frameDuration = duration.toFloat() / framesWithImages.size
                val index = (position.toFloat() / frameDuration).toInt()
                index.coerceIn(0, framesWithImages.size - 1)
            }
        } else {
            if (duration > 0 && framesWithImages.isNotEmpty()) {
                val frameDuration = duration.toFloat() / framesWithImages.size
                val index = (position.toFloat() / frameDuration).toInt()
                index.coerceIn(0, framesWithImages.size - 1)
            } else 0
        }
    }
    LaunchedEffect(showUI) { if (showUI) { delay(3000); showUI = false } }
    LaunchedEffect(isPlaying, position, duration) {
        if (!isPlaying && duration > 0 && position >= duration - 1000) { delay(500); onBack() }
    }
    LaunchedEffect(story.id) { if (story.audio.isNotBlank()) player.playFromCloud(story.audio) }
    BackHandler { onBack() }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectTapGestures(onTap = { showUI = !showUI }, onDoubleTap = { rotationAngle = (rotationAngle + 90f) % 360f })
    }) {
        if (framesWithImages.isNotEmpty()) {
            Crossfade(targetState = currentIndex, animationSpec = tween(500), modifier = Modifier.fillMaxSize()) { index ->
                val frame = framesWithImages[index]
                val bmp = cloudBitmap(frame.img)
                bmp?.let {
                    Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = rotationAngle })
                } ?: Box(modifier = Modifier.fillMaxSize().background(parseColorSafe(story.color)), contentAlignment = Alignment.Center) { Text("🎬", fontSize = 48.sp) }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Нет иллюстраций", color = Color.White, fontSize = 18.sp) }
        }
        if (rotationAngle != 0f && showUI) {
            Text(text = "🔄 ${rotationAngle.toInt()}°", color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 70.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        if (showUI) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(16.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50))) { Text("✕", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            IconButton(onClick = { rotationAngle = (rotationAngle + 90f) % 360f }, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50))) { Text("🔄", color = Color.White, fontSize = 24.sp) }
            IconButton(onClick = { if (isPlaying) player.pause() else player.playFromCloud(story.audio) }, modifier = Modifier.align(Alignment.Center).size(80.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50))) { Text(if (isPlaying) "⏸" else "▶", color = Color.White, fontSize = 40.sp) }
            if (duration > 0) {
                Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Slider(value = position.toFloat().coerceIn(0f, duration.toFloat()), onValueChange = { newPos -> player.seekTo(newPos.toLong()) }, valueRange = 0f..duration.toFloat(), modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(position), color = Color.White, fontSize = 12.sp)
                        Text(formatTime(duration), color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

// ================= ДИАЛОГ "О ПРИЛОЖЕНИИ" =================
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🌙", fontSize = 32.sp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("DallyBook", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        Text("Версия 1.0.0", fontSize = 12.sp, color = Color.Gray)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Волшебные сказки для ваших детей 📚", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(16.dp))
                Text("Что умеет приложение:", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                val features = listOf(
                    "📖" to "Чтение историй с красивыми иллюстрациями",
                    "🎧" to "Аудиоплеер с синхронизацией текста и аудио",
                    "🎬" to "Режим кино — автоматическая смена картинок под аудио",
                    "🔄" to "Поворот изображений двойным тапом",
                    "❤️" to "Избранное и удобные категории",
                    "👨‍👩‍👦" to "Семейная полка — истории только для своих",
                    "🔥" to "Костёр Даллия — вопросы, поиск и миссии",
                    "💾" to "Сохранение прогресса чтения и позиции аудио",
                    "🌙" to "Тёмная тема для вечернего чтения",
                    "🆕" to "Раздел «Новинки» — свежие истории первыми",
                    "🌿" to "Полка «Живая планета» — истории о природе"
                )
                features.forEach { (icon, text) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(icon, fontSize = 18.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Разработчик", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                        Text("Dally Studio", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text("С любовью к вашим детям ❤️", fontSize = 12.sp, color = Color.Gray)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.primary)) {
                    Text("Закрыть", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}