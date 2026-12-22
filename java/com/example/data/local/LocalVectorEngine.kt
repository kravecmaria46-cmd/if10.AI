package com.example.data.local

import org.json.JSONArray
import kotlin.math.sqrt

/**
 * On-device 128-dimensional semantic embedding & cosine similarity engine.
 * Combines Russian/English morphological stems, character 3/4-grams, and semantic concept clusters
 * into an L2-normalized float vector stored in SQLite (Room).
 */
object LocalVectorEngine {
    const val DIMENSIONS = 128

    private val semanticClusters = listOf(
        listOf("любов", "роман", "нежн", "чувств", "сердц", "поцел", "обним", "нрав", "love", "heart", "kiss", "romance"),
        listOf("друг", "дружб", "союз", "товар", "помощ", "довер", "верн", "friend", "ally", "trust", "loyal"),
        listOf("враг", "битв", "сраж", "удар", "меч", "опас", "угроз", "ненав", "бой", "enemy", "fight", "battle", "sword"),
        listOf("тайн", "секрет", "скры", "загад", "шпион", "тьм", "мрак", "secret", "mystery", "hidden", "shadow"),
        listOf("дом", "город", "замок", "комнат", "таверн", "лес", "мир", "место", "путь", "home", "city", "castle", "world"),
        listOf("маг", "заклин", "портал", "артефакт", "силы", "огонь", "свет", "дракон", "magic", "spell", "portal", "dragon"),
        listOf("имя", "зовут", "прозв", "семья", "отец", "мать", "брат", "сестр", "name", "family", "father", "mother"),
        listOf("обещ", "клятв", "клян", "задан", "квест", "цель", "мисс", "долг", "promise", "oath", "quest", "goal"),
        listOf("страх", "боит", "тревог", "боль", "ранен", "смерт", "потер", "груст", "fear", "pain", "sad", "loss"),
        listOf("радост", "смех", "шутк", "весел", "праздн", "побед", "улыб", "joy", "laugh", "smile", "win"),
        listOf("любим", "обож", "предпоч", "хобб", "музык", "книг", "кофе", "чай", "вкус", "еда", "favorite", "hobby", "coffee", "music"),
        listOf("внешн", "глаз", "волос", "одежд", "рост", "шрам", "украш", "подар", "кольц", "appearance", "eyes", "hair", "gift"),
        listOf("работ", "учеб", "професс", "мастер", "навык", "талант", "умеет", "искусств", "work", "skill", "craft", "study")
    )

    fun embed(text: String): FloatArray {
        val vec = FloatArray(DIMENSIONS)
        val normalized = text.lowercase().trim()
        if (normalized.isEmpty()) return vec

        val words = normalized.split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 2 }
        for (word in words) {
            // Exact token + morphological prefix stem (first 4-5 chars)
            addFeature(vec, "w:$word", 1.8f)
            if (word.length >= 4) {
                addFeature(vec, "s:${word.take(4)}", 1.4f)
            }
            if (word.length >= 5) {
                addFeature(vec, "s5:${word.take(5)}", 1.2f)
            }

            // Character 3-grams for fuzzy matching across inflections & typos
            if (word.length >= 3) {
                for (i in 0..word.length - 3) {
                    addFeature(vec, "g3:${word.substring(i, i + 3)}", 0.65f)
                }
            }

            // Semantic concept clusters
            semanticClusters.forEachIndexed { idx, stems ->
                if (stems.any { word.contains(it) }) {
                    addFeature(vec, "cluster:$idx", 2.2f)
                }
            }
        }

        // L2 normalize
        var sumSq = 0.0
        for (v in vec) sumSq += v * v
        val norm = sqrt(sumSq).toFloat()
        if (norm > 1e-6f) {
            for (i in vec.indices) vec[i] /= norm
        }
        return vec
    }

    private fun addFeature(vec: FloatArray, feature: String, weight: Float) {
        val h1 = feature.hashCode()
        val idx = ((h1 and 0x7fffffff) % DIMENSIONS)
        val sign = if (((h1 ushr 31) and 1) == 0) 1f else -1f
        vec[idx] += sign * weight
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return dot.coerceIn(-1f, 1f)
    }

    fun serialize(vec: FloatArray): String {
        val arr = JSONArray()
        for (v in vec) arr.put(((v * 10000f).toInt() / 10000.0))
        return arr.toString()
    }

    fun deserializeOrCompute(json: String, fallbackText: String): FloatArray {
        if (json.isBlank()) return embed(fallbackText)
        return runCatching {
            val arr = JSONArray(json)
            if (arr.length() != DIMENSIONS) return embed(fallbackText)
            FloatArray(DIMENSIONS) { i -> arr.optDouble(i, 0.0).toFloat() }
        }.getOrElse { embed(fallbackText) }
    }
}
