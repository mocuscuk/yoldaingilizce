package com.mocuscuk.yoldaingilizce.data

import android.os.SystemClock

/**
 * Counts what you do during one drive. A trip starts with the first answer and
 * ends with the spoken summary, or by itself after a long break.
 */
class TripTracker(private val store: ProgressStore, private val memory: MemoryStore? = null) {
    private var startedAt = 0L
    /** Wall clock time the trip started, its id in the trip history. */
    private var tripId = 0L
    private var lastActive = 0L
    private var xpAtStart = 0
    private var current = TripSummary()

    /** The trip so far (empty when nothing happened yet). */
    @Synchronized
    fun snapshot(): TripSummary {
        rollIfStale()
        if (current.empty) return current
        val minutes = ((lastActive - startedAt) / 60_000).toInt()
        return current.copy(
            id = tripId,
            day = ProgressStore.today(),
            minutes = minutes.coerceAtLeast(1),
            xp = (store.value.xp - xpAtStart).coerceAtLeast(0),
        )
    }

    @Synchronized
    fun word(isNew: Boolean, knew: Boolean?) = record {
        it.copy(
            words = it.words + 1,
            known = it.known + if (knew == true) 1 else 0,
            newWords = it.newWords + if (isNew) 1 else 0,
        )
    }

    @Synchronized
    fun grammar(correct: Boolean) = record {
        it.copy(grammar = it.grammar + 1, grammarRight = it.grammarRight + if (correct) 1 else 0)
    }

    @Synchronized
    fun built(correct: Boolean) = record {
        it.copy(built = it.built + 1, builtRight = it.builtRight + if (correct) 1 else 0)
    }

    @Synchronized
    fun listening(correct: Boolean) = record {
        it.copy(listening = it.listening + 1, listeningRight = it.listeningRight + if (correct) 1 else 0)
    }

    @Synchronized
    fun chatTurn() = record { it.copy(chatTurns = it.chatTurns + 1) }

    fun scenario(reached: Boolean) = record {
        it.copy(scenarios = it.scenarios + 1, scenariosReached = it.scenariosReached + if (reached) 1 else 0)
    }

    /** A mistake was written into the error notebook. */
    @Synchronized
    fun newError() = record { it.copy(newErrors = it.newErrors + 1) }

    /** An error notebook sentence was asked again. */
    @Synchronized
    fun errorReviewed(correct: Boolean) = record {
        it.copy(errorReview = it.errorReview + 1, errorRight = it.errorRight + if (correct) 1 else 0)
    }

    /** Time spent on one journey block, added up per kind for the end of trip summary. */
    @Synchronized
    fun addTime(kind: String, seconds: Int) {
        if (seconds <= 0) return
        if (startedAt == 0L) return // nothing answered yet: no trip to add to
        record { it.copy(seconds = it.seconds + (kind to (it.seconds[kind] ?: 0) + seconds)) }
    }

    /** Ends the trip after its summary was spoken. Returns that summary. */
    @Synchronized
    fun finish(spoken: Boolean): TripSummary {
        val trip = snapshot()
        if (!trip.empty) keep(trip.copy(spoken = spoken))
        current = TripSummary()
        startedAt = 0
        return trip
    }

    /** Saves the trip so far, e.g. when the lesson is stopped, without ending it. */
    @Synchronized
    fun save() {
        val trip = snapshot()
        if (!trip.empty) keep(trip.copy(spoken = false))
    }

    /** The last trip for the phone, and the same trip in the trip history. */
    private fun keep(trip: TripSummary) {
        store.update { it.copy(lastTrip = trip) }
        memory?.saveTrip(trip)
    }

    private inline fun record(change: (TripSummary) -> TripSummary) {
        rollIfStale()
        val now = SystemClock.elapsedRealtime()
        if (startedAt == 0L) {
            startedAt = now
            tripId = System.currentTimeMillis()
            xpAtStart = store.value.xp
        }
        lastActive = now
        current = change(current)
    }

    /** After a long break the old trip is over: keep it for the phone and start fresh. */
    private fun rollIfStale() {
        if (startedAt == 0L) return
        if (SystemClock.elapsedRealtime() - lastActive < BREAK_MS) return
        val old = current
        if (!old.empty) {
            val minutes = ((lastActive - startedAt) / 60_000).toInt().coerceAtLeast(1)
            keep(old.copy(id = tripId, day = ProgressStore.today(), minutes = minutes, spoken = false))
        }
        current = TripSummary()
        startedAt = 0
    }

    companion object {
        private const val BREAK_MS = 40 * 60 * 1000L
    }
}
