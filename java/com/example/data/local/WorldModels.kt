package com.example.data.local

import org.json.JSONArray
import org.json.JSONObject

enum class WorldMode(
    val id: String,
    val title: String,
    val shortTitle: String,
    val badge: String,
    val description: String
) {
    SANDBOX(
        id = "sandbox",
        title = "Песочница (Sandbox)",
        shortTitle = "Песочница",
        badge = "Песочница",
        description = "Сюжета нет. Ты просто существуешь в мире и можешь быть кем угодно, а ИИ следит, чтобы окружение логично реагировало на твои поступки в рамках лора."
    ),
    STORY(
        id = "story",
        title = "Сюжетная история",
        shortTitle = "Сюжет",
        badge = "Сюжетная история",
        description = "Есть авторский сюжет с вехами. ИИ ведёт тебя по ключевым точкам без жёстких рельсов — если ты отклонишься, сюжетная линия сама догонит тебя."
    ),
    SCENARIO(
        id = "scenario",
        title = "Сценарий",
        shortTitle = "Сценарий",
        badge = "Сценарий",
        description = "Гибрид: несколько персонажей связаны общей историей и конфликтами. Ты свободно взаимодействуешь с ними, а они конфликтуют не только с тобой, но и между собой."
    );

    companion object {
        fun fromId(id: String?): WorldMode =
            entries.find { it.id.equals(id, ignoreCase = true) } ?: SANDBOX
    }
}

data class WorldMilestone(
    val title: String,
    val description: String = "",
    val isCompleted: Boolean = false
)

object WorldMilestoneCodec {
    fun decode(json: String?): List<WorldMilestone> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isNotEmpty()) {
                        add(
                            WorldMilestone(
                                title = title,
                                description = obj.optString("description", "").trim(),
                                isCompleted = obj.optBoolean("isCompleted", false)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encode(milestones: List<WorldMilestone>): String {
        val arr = JSONArray()
        milestones.forEach { m ->
            if (m.title.isNotBlank()) {
                arr.put(
                    JSONObject()
                        .put("title", m.title.trim())
                        .put("description", m.description.trim())
                        .put("isCompleted", m.isCompleted)
                )
            }
        }
        return arr.toString()
    }
}
