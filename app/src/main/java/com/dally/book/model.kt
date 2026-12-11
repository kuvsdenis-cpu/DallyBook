@file:OptIn(InternalSerializationApi::class)
package com.dally.book

import kotlinx.serialization.Serializable
import kotlinx.serialization.InternalSerializationApi

@Serializable
data class Frame(
    val img: String,
    val paras: List<String>,
    val timeOffsetMs: Long = -1L
)

@Serializable
data class Chapter(val title: String, val frames: List<Frame>)

data class UnifiedFrame(
    val img: String,
    val paras: List<String>,
    val timeOffsetMs: Long,
    val chapterTitle: String,
    val globalIndex: Int,
    val isChapterStart: Boolean
)

@Serializable
data class StoryMeta(
    val id: Int,
    val title: String,
    val moral: String,
    val color: String,
    val free: Boolean,
    val tags: List<String> = emptyList(),
    val minutes: Int = 0,
    val chars: List<String> = emptyList(),
    val private: Boolean = false,
    val audio: String = "",
    val cover: String = "",
    val isNew: Boolean = false,
    val type: String = "normal"
)

@Serializable
data class StoryFrames(
    val id: Int,
    val frames: List<Frame> = emptyList(),
    val chapters: List<Chapter> = emptyList()
)

@Serializable
data class Story(
    val id: Int,
    val title: String,
    val moral: String,
    val color: String,
    val free: Boolean,
    val tags: List<String>,
    val minutes: Int,
    val chars: List<String>,
    val private: Boolean,
    val audio: String,
    val frames: List<Frame> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val isNew: Boolean = false,
    val type: String = "normal"
) {
    val productId: String get() = "story_$id"

    fun flattenChapters(): List<UnifiedFrame> {
        val result = mutableListOf<UnifiedFrame>()
        var globalIdx = 0
        if (chapters.isNotEmpty()) {
            for ((cIdx, chapter) in chapters.withIndex()) {
                for ((fIdx, frame) in chapter.frames.withIndex()) {
                    result.add(
                        UnifiedFrame(
                            img = frame.img,
                            paras = frame.paras,
                            timeOffsetMs = frame.timeOffsetMs,
                            chapterTitle = chapter.title.ifBlank { "Глава ${cIdx + 1}" },
                            globalIndex = globalIdx,
                            isChapterStart = fIdx == 0
                        )
                    )
                    globalIdx++
                }
            }
        } else if (frames.isNotEmpty()) {
            for (frame in frames) {
                result.add(
                    UnifiedFrame(
                        img = frame.img,
                        paras = frame.paras,
                        timeOffsetMs = frame.timeOffsetMs,
                        chapterTitle = "",
                        globalIndex = globalIdx,
                        isChapterStart = globalIdx == 0
                    )
                )
                globalIdx++
            }
        }
        return result
    }
}

data class StoryActions(
    val onOpen: (StoryMeta) -> Unit,
    val onPaywall: () -> Unit,
    val onFav: (Int) -> Unit,
    val onShelf: (String) -> Unit = {},
    val onFamily: () -> Unit = {},
    val onCustom: () -> Unit = {},
    val onPlayAll: (List<StoryMeta>) -> Unit = {},
    val onAbout: () -> Unit = {} // 👈 ДОБАВЛЕНО
)

data class ShelfItem(val key: String, val label: String, val count: Int)

data class TagMeta(val name: String, val sit: String)

val TAG_META = linkedMapOf(
    "big" to TagMeta("📚 Большие истории", "долгие приключения с главами"),
    "inner" to TagMeta("🌌 Даллий и тайны тела", "всё о теле и здоровье"),
    "edu" to TagMeta("🎓 Почему?", "ответы на детские вопросы"),
    "sleep" to TagMeta("🌙 На ночь", "когда не засыпает"),
    "teeth" to TagMeta("🦷 Про зубки", "когда не хочет чистить зубы"),
    "food" to TagMeta("🥦 Про еду", "когда не ест овощи"),
    "tidy" to TagMeta("🧹 Про уборку", "когда не убирает"),
    "fear" to TagMeta("😨 Победа над страхами", "когда боится темноты"),
    "truth" to TagMeta("💪 Честность и смелость", "когда скрывает правду"),
    "friends" to TagMeta("🤝 Дружба и доброта", "когда дерётся и не делится"),
    "polite" to TagMeta("🙏 Волшебные слова", "когда забыл «спасибо»"),
    "patience" to TagMeta("⏳ Терпение", "когда всё надо «сейчас!»"),
    "funny" to TagMeta("😂 Смешные", "когда просто посмеяться"),
    "adv" to TagMeta("🚀 Приключения", "когда хочется гонок"),
    "world" to TagMeta("🎓 О мире", "когда сто вопросов"),
    "folk" to TagMeta("🏰 Народные сказки", "классика с Даллием"),
    "bible" to TagMeta("✨ Добрые истории", "библейские сюжеты"),
    "nature" to TagMeta("🌿 Живая планета", "истории о природе"),
    "family" to TagMeta("👨‍👩‍👦 Семейные", "истории о семье"),
    "personal" to TagMeta("👤 Личностный рост", "развитие характера"),
    "tech" to TagMeta("🤖 Роботы и технологии", "о технике и роботах"),
    "fantasy" to TagMeta("🔮 Фантазия", "волшебные миры"),
    "music" to TagMeta("🎵 Музыка и творчество", "о музыке и искусстве"),
    "twist" to TagMeta("🔄 Нестандартные", "необычные истории"),
    "health" to TagMeta("💚 Здоровье", "о здоровье и теле"),
    "games" to TagMeta("🎮 Игры", "игровые истории")
)

val SPECIAL_NAMES = mapOf(
    "new" to "🆕 Новинки",
    "fav" to "❤️ Избранное",
    "read" to "✅ Прочитано"
)


fun isUnlocked(s: StoryMeta, unlocked: Set<String>): Boolean {
    return s.free || "story_${s.id}" in unlocked || "premium_all" in unlocked
}