#!/usr/bin/env python3
"""
final_cloud.py — полный переход на Yandex Cloud.
После запуска можно удалить папки images/ и audio/ из assets.
"""

import os
import shutil

BASE = os.path.join(os.getcwd(), 'app', 'src', 'main', 'java', 'com', 'dally', 'book')
UI = os.path.join(BASE, 'ui.kt')
PL = os.path.join(BASE, 'player.kt')
MA = os.path.join(BASE, 'MainActivity.kt')
MCM = os.path.join(BASE, 'MediaCacheManager.kt')

BUCKET = "dallybook-media"

def backup(path):
    if os.path.exists(path):
        shutil.copy2(path, path + '.bak')

# ==================== 1. MediaCacheManager.kt ====================
print("🔧 Создаю MediaCacheManager.kt...")
with open(MCM, 'w', encoding='utf-8') as f:
    f.write(f'''package com.dally.book

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class MediaCacheManager(private val context: Context) {{
    companion object {{
        const val BUCKET_NAME = "{BUCKET}"
        const val BASE_URL = "https://storage.yandexcloud.net/$BUCKET_NAME"
    }}
    private val cacheDir = File(context.cacheDir, "dally_media").apply {{ mkdirs() }}

    fun getCachedPath(subfolder: String, fileName: String): String? {{
        val file = File(cacheDir, "$subfolder/$fileName")
        return if (file.exists()) file.absolutePath else null
    }}

    suspend fun downloadFile(
        subfolder: String,
        fileName: String,
        onProgress: ((Float) -> Unit)? = null
    ): String? = withContext(Dispatchers.IO) {{
        val file = File(cacheDir, "$subfolder/$fileName")
        if (file.exists()) return@withContext file.absolutePath
        file.parentFile?.mkdirs()
        val url = "$BASE_URL/$subfolder/$fileName"
        try {{
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 30000
            connection.readTimeout = 60000
            connection.instanceFollowRedirects = true
            if (connection.responseCode != 200) return@withContext null
            val totalSize = connection.contentLength
            connection.inputStream.use {{ input ->
                file.outputStream().use {{ output ->
                    val buffer = ByteArray(8192)
                    var downloaded = 0L
                    var bytesRead: Int
                    while (input.read(buffer).also {{ bytesRead = it }} != -1) {{
                        output.write(buffer, 0, bytesRead)
                        downloaded += bytesRead
                        if (totalSize > 0 && onProgress != null) {{
                            onProgress(downloaded.toFloat() / totalSize)
                        }}
                    }}
                }}
            }}
            file.absolutePath
        }} catch (e: Exception) {{
            e.printStackTrace()
            file.delete()
            null
        }}
    }}

    fun clearCache() {{
        cacheDir.deleteRecursively()
        cacheDir.mkdirs()
    }}

    fun getCacheSizeMB(): Long {{
        return cacheDir.walkTopDown().filter {{ it.isFile }}.sumOf {{ it.length() }} / (1024 * 1024)
    }}
}}
''')
print("  ✅ Создан")

# ==================== 2. player.kt ====================
print("\n🔧 Модифицирую player.kt...")
backup(PL)
with open(PL, 'r', encoding='utf-8') as f:
    c = f.read()

changes = 0

# 2.1. Добавляем поле cacheManager
if 'cacheManager' not in c:
    c = c.replace(
        'class StoryPlayer(private val context: Context) {',
        'class StoryPlayer(private val context: Context) {\n    var cacheManager: MediaCacheManager? = null',
        1
    )
    print("  ➕ cacheManager поле")
    changes += 1

# 2.2. Добавляем playFromCloud после switchTo
if 'playFromCloud' not in c:
    switch_block = '''fun switchTo(audioPath: String) {
val mediaItem = MediaItem.Builder()
.setUri("asset:///$audioPath")
.setMediaId(audioPath)
.build()
player.setMediaItem(mediaItem)
player.prepare()
}'''
    
    pfc = '''

    fun playFromCloud(audioPath: String, onProgress: ((Float) -> Unit)? = null) {
        scope.launch {
            val manager = cacheManager ?: return@launch
            val cachedPath = manager.getCachedPath("audio", audioPath)
            val localPath = if (cachedPath != null) cachedPath else manager.downloadFile("audio", audioPath, onProgress)
            if (localPath != null) {
                val mediaItem = MediaItem.Builder()
                    .setUri("file://$localPath")
                    .setMediaId(audioPath)
                    .build()
                player.setMediaItem(mediaItem)
                player.prepare()
                player.play()
            }
        }
    }
'''
    if switch_block in c:
        c = c.replace(switch_block, switch_block + pfc, 1)
        print("  ➕ playFromCloud метод")
        changes += 1

# 2.3. Заменяем asset:// на file:// в play() — чтобы работало и с кэшем
# Оставляем play() как есть для совместимости, но добавим playFromCloud как основной

with open(PL, 'w', encoding='utf-8') as f:
    f.write(c)
print(f"  ✅ player.kt ({changes} изм.)")

# ==================== 3. ui.kt ====================
print("\n🔧 Модифицирую ui.kt...")
backup(UI)
with open(UI, 'r', encoding='utf-8') as f:
    c = f.read()

changes = 0

# 3.1. Добавляем cloudBitmap после assetBitmap
if 'fun cloudBitmap' not in c:
    marker = '''} catch (e: Exception) { null }
}
}
fun parseColorSafe'''
    
    replacement = '''} catch (e: Exception) { null }
}
}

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

fun parseColorSafe'''
    
    if marker in c:
        c = c.replace(marker, replacement, 1)
        print("  ➕ cloudBitmap")
        changes += 1

# 3.2. Заменяем assetBitmap на cloudBitmap
for old, new in [
    ('assetBitmap("cover.jpg")', 'cloudBitmap("cover.jpg")'),
    ('assetBitmap(coverStory.cover)', 'cloudBitmap(coverStory.cover)'),
    ('assetBitmap(s.cover)', 'cloudBitmap(s.cover)'),
    ('assetBitmap(frame.img)', 'cloudBitmap(frame.img)'),
]:
    cnt = c.count(old)
    if cnt:
        c = c.replace(old, new)
        print(f"  ✏️  {old} → {new} ({cnt})")
        changes += cnt

# 3.3. FullscreenGallery — заменяем ручную загрузку
old_gal = '''val bmp = remember(name) {
            var b: android.graphics.Bitmap? = null
            for (p in listOf("images/$name", "content/images/$name", name)) {
                try { ctx.assets.open(p).use { b = BitmapFactory.decodeStream(it) }; if (b != null) break } catch (_: Exception) {}
            }
            b
        }
        bmp?.let {
            Image(bitmap = it.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }'''

new_gal = '''val bmp = cloudBitmap(name)
        bmp?.let {
            Image(bitmap = it, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }'''

if old_gal in c:
    c = c.replace(old_gal, new_gal)
    print("  ✏️  FullscreenGallery")
    changes += 1

# 3.4. switchTo → playFromCloud (2 места: ReaderScreen и CinemaModeScreen)
cnt = c.count('player.switchTo(story.audio)')
if cnt:
    c = c.replace('player.switchTo(story.audio)', 'player.playFromCloud(story.audio)')
    print(f"  ✏️  switchTo → playFromCloud ({cnt})")
    changes += cnt

# 3.5. Блок prepare+play в ReaderScreen (с точными отступами из файла)
old_reader = '''if (duration == 0L) {
                                player.prepare(story.audio)
                            }
                            player.play(story.audio)'''
if old_reader in c:
    c = c.replace(old_reader, 'player.playFromCloud(story.audio)')
    print("  ✏️  Блок play в ReaderScreen")
    changes += 1

# 3.6. Блок prepare+play в CinemaModeScreen
old_cinema = '''if (duration == 0L) {
                        player.prepare(story.audio)
                    }
                    player.play(story.audio)'''
if old_cinema in c:
    c = c.replace(old_cinema, 'player.playFromCloud(story.audio)')
    print("  ✏️  Блок play в CinemaModeScreen")
    changes += 1

# 3.7. MiniPlayerBar — заменяем player.play на player.playFromCloud
# В MiniPlayerBar есть два места: после паузы и в кнопке play
cnt = c.count('player.play(storyAudioPath)')
if cnt:
    c = c.replace('player.play(storyAudioPath)', 'player.playFromCloud(storyAudioPath)')
    print(f"  ✏️  MiniPlayerBar play → playFromCloud ({cnt})")
    changes += cnt

with open(UI, 'w', encoding='utf-8') as f:
    f.write(c)
print(f"  ✅ ui.kt ({changes} изм.)")

# ==================== 4. MainActivity.kt ====================
print("\n🔧 Модифицирую MainActivity.kt...")
backup(MA)
with open(MA, 'r', encoding='utf-8') as f:
    c = f.read()

changes = 0

if 'MediaCacheManager' not in c:
    player_line = ' val player = remember { StoryPlayer(context) }'
    init = '''
    val cacheManager = remember { MediaCacheManager(context) }
    LaunchedEffect(player) {
        player.cacheManager = cacheManager
    }'''
    if player_line in c:
        c = c.replace(player_line, player_line + init, 1)
        print("  ➕ cacheManager инициализация")
        changes += 1

with open(MA, 'w', encoding='utf-8') as f:
    f.write(c)
print(f"  ✅ MainActivity.kt ({changes} изм.)")

print("\n" + "=" * 60)
print("✅ ГОТОВО! Теперь можно удалить:")
print("   app/src/main/assets/images/")
print("   app/src/main/assets/audio/")
print("=" * 60)
print("\n⚠️  ВАЖНО: оставьте в assets только:")
print("   - content/catalog.json")
print("   - content/stories/*.json")
print("   - content/characters.json")
print("\nПересоберите: .\\gradlew clean assembleDebug")
print("=" * 60)