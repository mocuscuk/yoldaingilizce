package com.mocuscuk.yoldaingilizce.ai

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.mocuscuk.yoldaingilizce.data.AiCredits
import com.mocuscuk.yoldaingilizce.data.BuildItem
import com.mocuscuk.yoldaingilizce.data.Dialogue
import com.mocuscuk.yoldaingilizce.data.GrammarItem
import com.mocuscuk.yoldaingilizce.data.GrammarTopic
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.Scenario
import com.mocuscuk.yoldaingilizce.data.Word
import com.mocuscuk.yoldaingilizce.data.WordTopic
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Talks to the "tutor" Cloud Function on the user's own Firebase project.
 * The Claude API key lives only in Firebase, never in the app.
 */
class AiClient(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Returns the short learner summary (levels, weak skills and topics, recent mistakes,
     * hard words) sent with every request, so the tutor can tailor its answers. Set by [App].
     */
    @Volatile var learner: (() -> Map<String, Any>?)? = null

    /** Called after every answer with its task and what it cost in dollars. Set by [App]. */
    @Volatile var onUsage: ((task: String, cost: Double) -> Unit)? = null

    /** False when today's credits are used up: conversation and role play stop. Set by [App]. */
    @Volatile var creditsLeft: () -> Boolean = { true }

    /** Thrown instead of calling the AI for conversation or role play when today's credits are used up. */
    class OutOfCredits : Exception("Daily AI credits are used up")

    /** False when the APK was built without google-services.json. */
    val configured: Boolean
        get() = FirebaseApp.getApps(context).isNotEmpty()

    /** Firebase user id of this phone. It goes into ALLOWED_UIDS on the server. */
    suspend fun uid(): String? = runCatching { if (configured) signIn() else null }.getOrNull()

    suspend fun words(level: String, count: Int, exclude: List<String>, topic: WordTopic? = null): List<Word> {
        val text = call(
            mapOf(
                "task" to "words",
                "level" to level,
                "count" to count,
                "exclude" to exclude.takeLast(1500),
                "topic" to (topic?.en ?: ""),
            )
        )
        return json.decodeFromString<WordBatch>(text).words
    }

    suspend fun grammar(topic: GrammarTopic, count: Int): List<GrammarItem> {
        val text = call(
            mapOf(
                "task" to "grammar",
                "topic" to topic.title,
                "topicTr" to topic.tr,
                "level" to topic.lv,
                "count" to count,
            )
        )
        return json.decodeFromString<GrammarBatch>(text).items.map {
            GrammarItem(topic = topic.id, s = it.s, ok = it.ok, fix = it.fix, why = it.why)
        }
    }

    /** Short Turkish sentences (5 to 10 words) to say in English, on this grammar topic. */
    suspend fun buildSentences(topic: GrammarTopic, count: Int, exclude: List<String>): List<BuildItem> {
        val text = call(
            mapOf(
                "task" to "sentences",
                "topic" to topic.title,
                "topicTr" to topic.tr,
                "level" to topic.lv,
                "count" to count,
                "exclude" to exclude.takeLast(60),
            )
        )
        return json.decodeFromString<BuildBatch>(text).items.map { BuildItem(topic = topic.id, tr = it.tr, en = it.en) }
    }

    /**
     * Speech to text in the cloud. [pcm] is 16 kHz mono 16-bit audio; [hints] are words the
     * recognizer should prefer. Returns the candidate transcripts, best first.
     */
    suspend fun transcribe(pcm: ByteArray, language: String, hints: List<String>): List<String> {
        val text = call(
            mapOf(
                "task" to "transcribe",
                "audio" to android.util.Base64.encodeToString(pcm, android.util.Base64.NO_WRAP),
                "locale" to language,
                "hints" to hints.take(5).map { it.take(100) },
            ),
            timeoutMs = 20_000,
            withLearner = false,
        )
        return json.decodeFromString<Transcript>(text).alternatives
    }

    /** Checks the learner's spoken English for a Turkish sentence. */
    suspend fun checkSentence(tr: String, en: String, said: List<String>, level: String, topic: GrammarTopic?): Check {
        val text = call(
            mapOf(
                "task" to "check",
                "tr" to tr,
                "en" to en,
                "said" to said.take(3).map { it.take(300) },
                "level" to level,
                "topic" to (topic?.title ?: ""),
            ),
            timeoutMs = 30_000,
        )
        return json.decodeFromString<Check>(text)
    }

    /**
     * New listening dialogues at this level. The server only returns the ones whose
     * answers a second, independent pass agreed with. [avoid] holds titles already in the set.
     */
    suspend fun dialogues(level: String, count: Int, avoid: List<String>): List<Dialogue> {
        val text = call(
            mapOf(
                "task" to "listening",
                "level" to level,
                "count" to count,
                "avoid" to avoid.takeLast(60),
            ),
            timeoutMs = 240_000,
        )
        return json.decodeFromString<DialogueBatch>(text).dialogues.map { d ->
            Dialogue(id = "", lv = level, tr = d.tr, lines = d.lines, qs = d.qs)
        }
    }

    /**
     * One turn of the free conversation. [history] holds (speaker, text) pairs,
     * speaker "tutor" or "learner", oldest first; the last one is what the learner just said
     * (or nothing, to start). [focus] holds corrected sentences of recent mistakes and
     * [grammar] the grammar topic being studied, so the tutor can give a chance to use them.
     */
    suspend fun chat(
        history: List<Pair<String, String>>,
        level: String,
        topic: WordTopic?,
        focus: List<String> = emptyList(),
        grammar: String = "",
    ): ChatReply {
        val text = call(
            mapOf(
                "task" to "chat",
                "level" to level,
                "topic" to (topic?.en ?: ""),
                "focus" to focus.take(3).map { it.take(200) },
                "grammar" to grammar.take(100),
                "history" to history.takeLast(16).map { (who, said) -> mapOf("who" to who, "text" to said.take(400)) },
            ),
            timeoutMs = 45_000,
        )
        return json.decodeFromString<ChatReply>(text)
    }

    /**
     * One turn of a role play. Like [chat], but the AI plays the other person in [scenario].
     * [turns] is how many times the learner has answered and [maxTurns] how many they get,
     * so the AI can wrap up in time.
     */
    suspend fun scenario(
        scenario: Scenario,
        history: List<Pair<String, String>>,
        level: String,
        turns: Int,
        maxTurns: Int,
        focus: List<String> = emptyList(),
        grammar: String = "",
    ): ScenarioReply {
        val text = call(
            mapOf(
                "task" to "scenario",
                "level" to level,
                "role" to scenario.role,
                "setting" to scenario.setting,
                "goal" to scenario.goal,
                "turns" to turns,
                "maxTurns" to maxTurns,
                "focus" to focus.take(3).map { it.take(200) },
                "grammar" to grammar.take(100),
                "history" to history.takeLast(20).map { (who, said) -> mapOf("who" to who, "text" to said.take(400)) },
            ),
            timeoutMs = 45_000,
        )
        return json.decodeFromString<ScenarioReply>(text)
    }

    /** Short Turkish feedback at the end of a role play. [fixes] are the corrected sentences of this play. */
    suspend fun scenarioEnd(
        scenario: Scenario,
        history: List<Pair<String, String>>,
        level: String,
        fixes: List<String>,
    ): ScenarioEnd {
        val text = call(
            mapOf(
                "task" to "scenario_end",
                "level" to level,
                "role" to scenario.role,
                "setting" to scenario.setting,
                "goal" to scenario.goal,
                "fixes" to fixes.take(8).map { it.take(200) },
                "history" to history.takeLast(24).map { (who, said) -> mapOf("who" to who, "text" to said.take(400)) },
            ),
            timeoutMs = 45_000,
        )
        return json.decodeFromString<ScenarioEnd>(text)
    }

    private suspend fun signIn(): String {
        val auth = FirebaseAuth.getInstance()
        auth.currentUser?.let { return it.uid }
        val result = auth.signInAnonymously().await()
        return result.user?.uid ?: error("Anonymous sign-in returned no user")
    }

    private suspend fun call(payload: Map<String, Any>, timeoutMs: Long = 90_000, withLearner: Boolean = true): String {
        check(configured) { "Firebase is not configured" }
        val task = payload["task"] as? String ?: ""
        if (task in AiCredits.LIMITED_TASKS && !creditsLeft()) throw OutOfCredits()
        signIn()
        val summary = if (withLearner) runCatching { learner?.invoke() }.getOrNull() else null
        val withLanguage = payload + ("language" to Languages.current.code)
        val body = if (summary != null) withLanguage + ("learner" to summary) else withLanguage
        val result = withTimeout(timeoutMs) {
            FirebaseFunctions.getInstance(REGION)
                .getHttpsCallable("tutor")
                .apply { setTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) }
                .call(body)
                .await()
        }
        val data = result.getData() as? Map<*, *> ?: error("Unexpected response")
        // Older servers do not report the cost: the credits are still counted.
        val cost = ((data["usage"] as? Map<*, *>)?.get("cost") as? Number)?.toDouble() ?: 0.0
        runCatching { onUsage?.invoke(task, cost) }
        return data["json"] as? String ?: error("Response has no json field")
    }

    /** The tutor's answer in conversation mode. */
    @Serializable
    data class Transcript(val alternatives: List<String> = emptyList())

    @Serializable
    data class ChatReply(
        /** The learner's sentence said correctly, empty when it was fine. */
        val fixed: String = "",
        /** Short Turkish note on the correction. */
        val note: String = "",
        /** The tutor's next line in English. */
        val reply: String = "",
        /** Turkish meaning of [fixed], empty when there was no correction (or an older server). */
        val tr: String = "",
        /** Short label of the rule behind the correction, e.g. "past simple". */
        val rule: String = "",
    )

    /** The other person's answer in a role play. */
    @Serializable
    data class ScenarioReply(
        val fixed: String = "",
        val note: String = "",
        /** The character's next line in English. */
        val reply: String = "",
        val tr: String = "",
        val rule: String = "",
        /** A short English sentence the learner could say next, for when they are stuck. */
        val hint: String = "",
        /** True when the learner has reached the goal; [reply] then closes the scene. */
        val goalMet: Boolean = false,
        /** True when the learner's line made no sense (likely a recognition error). */
        val unclear: Boolean = false,
    )

    /** Feedback after a role play. */
    @Serializable
    data class ScenarioEnd(
        val reached: Boolean = false,
        /** One or two short Turkish sentences: was the goal reached, a word of praise. */
        val feedback: String = "",
        /** The one or two most useful corrections. */
        val tips: List<Tip> = emptyList(),
    )

    @Serializable
    data class Tip(val fixed: String = "", val note: String = "")

    /** The tutor's verdict on a built sentence. */
    @Serializable
    data class Check(
        /** True when the meaning and the grammar are right (small slips of speech recognition aside). */
        val ok: Boolean = false,
        /** The learner's sentence corrected, or the best answer; empty when it was already fine. */
        val fixed: String = "",
        /** One short Turkish sentence on the main mistake; empty when ok. */
        val note: String = "",
    )

    @Serializable
    private data class BuildBatch(val items: List<RawBuild>)

    @Serializable
    private data class RawBuild(val tr: String, val en: String)

    @Serializable
    private data class DialogueBatch(val dialogues: List<RawDialogue>)

    @Serializable
    private data class RawDialogue(
        val tr: String,
        val lines: List<com.mocuscuk.yoldaingilizce.data.DialogueLine>,
        val qs: List<com.mocuscuk.yoldaingilizce.data.DialogueQuestion>,
    )

    @Serializable
    private data class WordBatch(val words: List<Word>)

    @Serializable
    private data class GrammarBatch(val items: List<RawItem>)

    @Serializable
    private data class RawItem(val s: String, val ok: Boolean, val fix: String = "", val why: String = "")

    companion object {
        const val REGION = "europe-west1"
    }
}
