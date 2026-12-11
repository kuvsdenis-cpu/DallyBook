package com.dally.book

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.random.Random

// ================= ДАННЫЕ =================
data class QaItem(val q: String, val a: List<String>, val ok: Int)
data class FindTarget(val x: Double, val y: Double, val r: Double, val hint: String)
data class MissionItem(val text: String, val reward: String)
data class CampfireData(val qa: List<QaItem>, val find: List<FindTarget>, val mission: MissionItem?)

sealed class Step {
    data class QA(val item: QaItem) : Step()
    data class Find(val item: FindTarget, val img: String) : Step()
    data class Mission(val item: MissionItem) : Step()
}

// ================= ПАРСИНГ =================
fun parseCampfire(o: JSONObject): CampfireData {
    val qa = mutableListOf<QaItem>()
    o.optJSONArray("qa")?.let { arr ->
        for (i in 0 until arr.length()) {
            val it = arr.getJSONObject(i)
            val ans = mutableListOf<String>()
            it.optJSONArray("a")?.let { a2 -> for (j in 0 until a2.length()) ans.add(a2.getString(j).trim()) }
            if (ans.isNotEmpty()) qa.add(QaItem(it.optString("q", " ").trim(), ans, it.optInt("ok", 0)))
        }
    }
    val find = mutableListOf<FindTarget>()
    o.optJSONArray("find")?.let { arr ->
        for (i in 0 until arr.length()) {
            val it = arr.getJSONObject(i)
            find.add(FindTarget(it.optDouble("x", 0.5), it.optDouble("y", 0.5), it.optDouble("r", 0.15), it.optString("hint", " ").trim()))
        }
    }
    val m = o.optJSONObject("mission")
    return CampfireData(qa, find, if (m != null) MissionItem(m.optString("text", " ").trim(), m.optString("reward", "⭐ ").trim()) else null)
}

fun loadCampfire(ctx: Context, storyId: Int): CampfireData? = try {
    val name = if (storyId > 99) "content/stories/story_$storyId.json"
    else "content/stories/story_${storyId.toString().padStart(2, '0')}.json"
    parseCampfire(JSONObject(ctx.assets.open(name).bufferedReader().readText()))
} catch (e: Exception) { null }

// ================= PREFS =================
fun sparksCount(prefs: SharedPreferences) = (prefs.getStringSet("campfire_sparks", emptySet()) ?: emptySet()).size
fun missionsDone(prefs: SharedPreferences) = (prefs.getStringSet("campfire_missions", emptySet()) ?: emptySet())

// ================= КОНФЕТТИ =================
@Composable
fun ConfettiBurst(trigger: Int) {
    if (trigger == 0) return
    val progress by animateFloatAsState(
        targetValue = if (trigger > 0) 1f else 0f,
        animationSpec = tween(900),
        label = "confetti"
    )
    val parts = remember(trigger) { List(26) { Random.nextFloat() to Random.nextFloat() } }
    val colors = listOf(Color(0xFFFFD54F), Color(0xFFFF8A65), Color(0xFF81C784), Color(0xFF64B5F6), Color(0xFFBA68C8))
    Canvas(Modifier.fillMaxSize()) {
        parts.forEachIndexed { i, (a, b) ->
            val x = size.width / 2 + (a - 0.5f) * size.width * 0.95f * progress
            val y = size.height / 2 + (b - 0.3f) * size.height * 0.8f * progress + 260f * progress * progress
            drawCircle(colors[i % colors.size], 9f, Offset(x, y), alpha = 1f - progress)
        }
    }
}

@Composable
fun rememberAssetImage(ctx: Context, name: String) = remember(name) {
    try {
        if (name.isBlank()) null
        else ctx.assets.open("images/$name").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    } catch (e: Exception) { null }
}

// ================= ГЛАВНЫЙ ДИАЛОГ =================
@Composable
fun CampfireDialog(
    ctx: Context,
    prefs: SharedPreferences,
    storyId: Int,
    lastImg: String,
    currentFrameIndex: Int,
    onDismiss: () -> Unit
) {
    val data = remember(storyId) { loadCampfire(ctx, storyId) }

    val steps = remember(data, lastImg) {
        if (data == null) emptyList() else buildList {
            data.qa.forEach { add(Step.QA(it)) }
            data.find.forEach { add(Step.Find(it, lastImg)) }
            data.mission?.let { add(Step.Mission(it)) }
        }
    }

    if (steps.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    var idx by remember { mutableIntStateOf(0) } // Исправлено на mutableIntStateOf
    var burst by remember { mutableIntStateOf(0) } // Исправлено на mutableIntStateOf
    var finished by remember { mutableStateOf(false) }
    var total by remember { mutableIntStateOf(sparksCount(prefs)) } // Исправлено на mutableIntStateOf

    fun next() {
        burst++
        if (idx + 1 < steps.size) idx++
        else {
            val set = (prefs.getStringSet("campfire_sparks", emptySet()) ?: emptySet()).toMutableSet()
            set.add(storyId.toString())
            prefs.edit().putStringSet("campfire_sparks", set).apply()
            total = set.size
            finished = true
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = Color(0xFF1B2340)) {
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🔥 Костёр Даллия", color = Color(0xFFFFD54F), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (finished) "Искра получена!" else "История прочитана — время искры доброты!",
                        color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 12.dp)
                    )
                    if (finished) {
                        Text("🔥", fontSize = 64.sp)
                        Text("+1 искра в альбом!", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Всего искр: $total", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        Button(onClick = onDismiss, modifier = Modifier.padding(top = 12.dp)) { Text("Готово 😴") }
                    } else when (val s = steps[idx]) {
                        is Step.QA -> QaView(s.item, onNext = { next() })
                        is Step.Find -> FindView(ctx, s.item, s.img, onNext = { next() })
                        is Step.Mission -> MissionView(prefs, storyId, s.item, onNext = { next() })
                    }
                }
                ConfettiBurst(burst)
            }
        }
    }
}

// ================= ЭКРАНЫ =================
@Composable
fun QaView(item: QaItem, onNext: () -> Unit) {
    var wrong by remember { mutableStateOf(false) }
    Text(item.q, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 10.dp))

    item.a.forEachIndexed { i, ans ->
        Button(
            onClick = { if (i == item.ok) onNext() else wrong = true },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C3A63)),
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
        ) { Text(ans, color = Color.White, fontSize = 15.sp) }
    }

    if (wrong) Text("Подумай ещё — Даллий верит в тебя! 💙", color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
}

@Composable
fun FindView(ctx: Context, item: FindTarget, img: String, onNext: () -> Unit) {
    val bmp = rememberAssetImage(ctx, img)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var hint by remember { mutableStateOf(false) }

    Text("Найди и нажми: ${item.hint}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 8.dp))

    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .onSizeChanged { size = it }
            .pointerInput(item) {
                detectTapGestures { pos ->
                    if (size.width > 0 && size.height > 0) {
                        val rx = pos.x / size.width; val ry = pos.y / size.height
                        if (hypot(rx - item.x, ry - item.y) <= item.r) onNext() else hint = true
                    }
                }
            }
    ) {
        if (bmp != null) Image(bmp, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxWidth())
        else Box(Modifier.fillMaxWidth().height(180.dp).background(Color(0xFF2C3A63)))
    }

    if (hint) Text("Пока не там — посмотри внимательнее! 👀", color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
}

@Composable
fun MissionView(prefs: SharedPreferences, storyId: Int, item: MissionItem, onNext: () -> Unit) {
    val done = missionsDone(prefs).contains(storyId.toString())
    Text("🏠 Миссия в реальном мире", color = Color(0xFFFFD54F), fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Text(item.text, color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 8.dp))
    Text("(кнопка для родителей)", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)

    Button(
        onClick = {
            val set = missionsDone(prefs).toMutableSet(); set.add(storyId.toString())
            prefs.edit().putStringSet("campfire_missions", set).apply()
            onNext()
        },
        enabled = !done, modifier = Modifier.padding(top = 8.dp)
    ) { Text(if (done) "Уже выполнено ${item.reward}" else "✅ Выполнено ${item.reward}") }
}

// ================= БЕЙДЖ НА ДОМЕ =================
@Composable
fun SparksBadge(prefs: SharedPreferences) {
    val n = sparksCount(prefs)
    if (n > 0) Surface(shape = CircleShape, color = Color(0xFFFF7043), modifier = Modifier.padding(4.dp)) {
        Text(" 🔥 $n ", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}