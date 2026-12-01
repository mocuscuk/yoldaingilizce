package com.mocuscuk.yoldaingilizce.lesson

import com.google.firebase.functions.FirebaseFunctionsException
import com.mocuscuk.yoldaingilizce.ai.AiClient
import com.mocuscuk.yoldaingilizce.audio.Lang
import com.mocuscuk.yoldaingilizce.audio.VoiceCommands
import com.mocuscuk.yoldaingilizce.data.ErrorBook
import com.mocuscuk.yoldaingilizce.data.Scenario
import com.mocuscuk.yoldaingilizce.data.Scenarios
import com.mocuscuk.yoldaingilizce.data.Skill
import kotlinx.coroutines.CancellationException

/** Learner answers in a full role play, and in the short one inside the journey. */
private const val FULL_TURNS = 8
const val JOURNEY_SCENARIO_TURNS = 4

/** Corrections written to the error notebook per role play at most. */
private const val MAX_NOTED = 4

/** Set when the server does not know role plays yet (functions not deployed), so the journey stops trying. */
@Volatile private var serverLacksScenarios = false

private val HINT_WORDS = listOf("ipucu", "yardım", "yardim", "help", "hint")

/**
 * A real life role play by voice: the AI plays the other person, the learner tries to reach the goal.
 * Next = a hint ("you could say…"), Previous or "repeat" = the last line again, "stop" / "bitir" = end.
 * [id] picks a scenario, otherwise the next one that fits the level. [short] is the short version
 * inside the journey: fewer turns and no fallback messages. Returns false when it can not run here.
 */
suspend fun LessonContext.scenario(id: String? = null, short: Boolean = false): Boolean {
    if (!ai.configured || (short && serverLacksScenarios)) {
        if (!short) tr("Senaryolu sohbet için yapay zekanın bağlı olması gerekiyor. Yolculuk moduna geçiyorum.")
        return false
    }
    if (!ai.creditsLeft()) {
        if (!short) tr("$OUT_OF_CREDITS Şimdi yolculuk moduyla devam ediyorum.")
        return false
    }
    if (!voiceOn) {
        if (!short) tr("Senaryolu sohbet için mikrofon izni gerekiyor. Araba dururken telefonda uygulamayı açıp sesli cevabı aç. Şimdilik yolculuk moduna geçiyorum.")
        return false
    }
    val s = id?.let { Scenarios.byId(it) } ?: memory.nextScenario(store.value.level)
    val maxTurns = if (short) JOURNEY_SCENARIO_TURNS else FULL_TURNS
    show("Senaryo: ${s.title}", "Hedef: ${s.goalTr}")
    if (short) tr("Şimdi kısa bir senaryo: ${s.title}.") else tr("Senaryolu sohbet: ${s.title}.")
    tr("${s.roleTr} Hedefin: ${s.goalTr}.")
    if (!short) tr("Takılırsan ileri tuşuna bas ya da ipucu de. Geri tuşu son cümlemi tekrarlar. Bitirmek için stop de.")

    val history = mutableListOf<Pair<String, String>>()
    val fixes = mutableListOf<String>()
    var answer = askPartner(s, history, 0, maxTurns, short) ?: return !serverLacksScenarios
    var line = answer.reply
    history.add("tutor" to line)
    var turns = 0
    var silences = 0
    var noted = 0
    var goalMet = false
    var stopped = false
    var sayLine = true

    while (!goalMet && turns < maxTurns) {
        show(s.title, line)
        if (sayLine) say(line, Lang.EN, 0.95f)
        sayLine = true
        when (val heard = listenText(Lang.EN, 15_000)) {
            Heard.Silence -> {
                silences++
                when (silences) {
                    1 -> {
                        // Not heard or not understood: just ask again, in character.
                        say("Sorry, could you say that again?", Lang.EN, 0.95f)
                        sayLine = false
                    }
                    2 -> {
                        giveHint(answer)
                        sayLine = false
                    }
                    else -> {
                        tr("Sessiz kaldın, senaryoyu burada bırakıyorum.")
                        stopped = true
                        break
                    }
                }
            }
            is Heard.Button -> if (heard.input == Input.NEXT) {
                giveHint(answer)
                sayLine = false
            }
            is Heard.Speech -> {
                val text = heard.text
                if (VoiceCommands.isEndOfChat(text)) {
                    stopped = true
                    break
                }
                val words = text.lowercase().split(" ")
                if (words.size <= 2 && HINT_WORDS.any { it in words }) {
                    giveHint(answer)
                    sayLine = false
                    continue
                }
                if (VoiceCommands.parse(listOf(text)) == VoiceCommands.Command.REPEAT && words.size <= 2) continue
                silences = 0
                show("Sen", text)
                history.add("learner" to text)
                val next = askPartner(s, history, turns + 1, maxTurns, short)
                if (next == null) {
                    stopped = true
                    break
                }
                if (next.unclear) {
                    // Probably misheard: drop the line and let the partner ask again.
                    history.removeAt(history.lastIndex)
                    line = next.reply.ifBlank { "Sorry, could you say that again?" }
                    answer = next.copy(hint = next.hint.ifBlank { answer.hint })
                    continue
                }
                turns++
                trip.chatTurn()
                store.addXp(8)
                val corrected = next.fixed.isNotBlank() && !ErrorBook.same(next.fixed, text)
                log(Skill.COMMUNICATION, "scenario_turn", text, ok = !corrected, topic = s.id)
                if (corrected) {
                    fixes.add(next.fixed)
                    if (next.note.isNotBlank() && noted < MAX_NOTED &&
                        noteMistake(next.rule.ifBlank { "scenario" }, next.tr, text, next.fixed, next.note, topic = s.id)
                    ) noted++
                    show("Doğrusu", next.fixed)
                    tr("Küçük düzeltme:")
                    say(next.fixed, Lang.EN, 0.9f)
                    gap(300)
                }
                answer = next
                goalMet = next.goalMet
                line = next.reply.ifBlank { "I see." }
                history.add("tutor" to line)
            }
        }
    }
    // The closing line of the partner, when the scene ended by reaching the goal or the turn limit.
    if (!stopped) {
        show(s.title, line)
        say(line, Lang.EN, 0.95f)
        gap(400)
    }
    store.markActiveToday()
    if (turns == 0) return true
    feedback(s, history, fixes, goalMet, noted)
    return true
}

/** Says the hint the partner left for the learner's next line. */
private suspend fun LessonContext.giveHint(answer: AiClient.ScenarioReply) {
    if (answer.hint.isBlank()) {
        tr("Hedefini hatırla: kısa ve basit bir cümle yeter.")
        return
    }
    show("İpucu", answer.hint)
    tr("Şöyle diyebilirsin:")
    say(answer.hint, Lang.EN, 0.9f)
}

/** Short spoken Turkish feedback: was the goal reached, and the one or two key corrections. */
private suspend fun LessonContext.feedback(
    s: Scenario,
    history: List<Pair<String, String>>,
    fixes: List<String>,
    goalMet: Boolean,
    noted: Int,
) {
    show("Geri bildirim", s.title)
    val end = try {
        ai.scenarioEnd(s, history, store.value.level, fixes)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("Scenario", "feedback call failed", e)
        null
    }
    val reached = end?.reached ?: goalMet
    memory.scenarioPlayed(s.id, reached)
    trip.scenario(reached)
    log(Skill.COMMUNICATION, "scenario", s.id, ok = reached, topic = s.id)
    if (reached) store.addXp(20)

    if (end != null && end.feedback.isNotBlank()) {
        tr(end.feedback)
    } else {
        tr(if (reached) "Tebrikler, hedefe ulaştın!" else "Bu sefer hedefe tam ulaşamadın, bir dahaki sefere olur.")
    }
    val tips = end?.tips?.filter { it.fixed.isNotBlank() }?.take(2)
        ?: fixes.takeLast(2).map { AiClient.Tip(it, "") }
    if (tips.isNotEmpty()) {
        tr(if (tips.size == 1) "Aklında kalsın:" else "Aklında kalsın, iki cümle:")
        for (t in tips) {
            show("Aklında kalsın", t.fixed)
            say(t.fixed, Lang.EN, 0.9f)
            if (t.note.isNotBlank()) tr(t.note)
            gap(300)
        }
    }
    if (noted > 0) tr(if (noted == 1) "Bir düzeltmeyi hata defterine yazdım." else "$noted düzeltmeyi hata defterine yazdım.")
}

/** One call to the partner. Says what went wrong and returns null when it fails. */
private suspend fun LessonContext.askPartner(
    s: Scenario,
    history: List<Pair<String, String>>,
    turns: Int,
    maxTurns: Int,
    short: Boolean,
): AiClient.ScenarioReply? {
    show(s.title, "Düşünüyor…")
    return try {
        ai.scenario(
            s,
            history,
            store.value.level,
            turns,
            maxTurns,
            focus = ErrorBook.focus(memory.value, 3).map { it.fixed },
            grammar = runCatching { currentTopic().title }.getOrDefault(""),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: AiClient.OutOfCredits) {
        tr("$OUT_OF_CREDITS Senaryoyu burada bırakıyorum.")
        null
    } catch (e: Exception) {
        android.util.Log.w("Scenario", "partner call failed", e)
        val oldServer = (e as? FirebaseFunctionsException)?.code == FirebaseFunctionsException.Code.INVALID_ARGUMENT
        if (oldServer) serverLacksScenarios = true
        when {
            oldServer && !short -> tr("Senaryolar için sunucunun güncellenmesi gerekiyor. Şimdilik yolculuk moduna geçiyorum.")
            oldServer -> Unit
            else -> tr("Şu an yapay zekaya ulaşamıyorum, senaryoya ara veriyorum.")
        }
        null
    }
}
