package com.mocuscuk.yoldaingilizce.data

import kotlinx.serialization.Serializable

/** AI use on one day: credits, requests and what they cost in dollars. */
@Serializable
data class AiDay(
    /** Epoch day. */
    val day: Long,
    val credits: Int = 0,
    val calls: Int = 0,
    /** Dollars, as reported by the server. 0 for answers from servers that do not report it yet. */
    val cost: Double = 0.0,
)

/**
 * Daily AI credits. Every AI request costs credits by how expensive it is. When today's
 * credits are used up only conversation and role play stop; everything else goes on.
 */
object AiCredits {
    const val DEFAULT_LIMIT = 40
    /** Choices on the settings screen; 0 means no limit. */
    val LIMIT_CHOICES = listOf(20, 40, 60, 100, 0)
    /** Days of use kept for the totals on the phone. */
    const val KEEP_DAYS = 62

    /** Requests that stop when the credits run out. */
    val LIMITED_TASKS = setOf("chat", "scenario")

    /** Making new content costs about four times a conversation turn. */
    private val CONTENT_TASKS = setOf("words", "grammar", "sentences", "listening")

    /** Cloud speech recognition: its cost is counted, but it uses no credits, so conversation does not stop sooner. */
    private val FREE_TASKS = setOf("transcribe")

    fun creditsFor(task: String): Int = when (task) {
        in FREE_TASKS -> 0
        in CONTENT_TASKS -> 4
        else -> 1
    }
}

/** Today's AI use (empty when nothing was used today). */
fun Progress.aiToday(today: Long): AiDay = aiUsage.lastOrNull()?.takeIf { it.day == today } ?: AiDay(today)

/** True while conversation and role play may still use AI today. */
fun Progress.aiCreditsLeft(today: Long): Boolean = aiDailyLimit <= 0 || aiToday(today).credits < aiDailyLimit

/** Use of the last [days] days, today included. */
fun Progress.aiSince(today: Long, days: Int): AiDay {
    val recent = aiUsage.filter { it.day > today - days }
    return AiDay(today, recent.sumOf { it.credits }, recent.sumOf { it.calls }, recent.sumOf { it.cost })
}

/** Adds one AI request of [task] that cost [cost] dollars. */
fun Progress.addAiUse(task: String, cost: Double, today: Long): Progress {
    val day = aiToday(today)
    val updated = day.copy(
        credits = day.credits + AiCredits.creditsFor(task),
        calls = day.calls + 1,
        cost = day.cost + cost.coerceAtLeast(0.0),
    )
    val others = aiUsage.filter { it.day != today && it.day > today - AiCredits.KEEP_DAYS }
    return copy(aiUsage = (others + updated).sortedBy { it.day })
}
