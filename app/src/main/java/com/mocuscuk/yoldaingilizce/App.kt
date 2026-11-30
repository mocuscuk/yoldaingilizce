package com.mocuscuk.yoldaingilizce

import android.app.Application
import com.mocuscuk.yoldaingilizce.ai.AiClient
import com.mocuscuk.yoldaingilizce.data.ContentRepository
import com.mocuscuk.yoldaingilizce.data.ProgressStore
import com.mocuscuk.yoldaingilizce.data.TripTracker

class App : Application() {
    lateinit var content: ContentRepository
        private set
    lateinit var progress: ProgressStore
        private set
    lateinit var ai: AiClient
        private set
    lateinit var trip: TripTracker
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        content = ContentRepository(this)
        progress = ProgressStore(this)
        ai = AiClient(this)
        trip = TripTracker(progress)
        migrateGrammarTopic()
    }

    /** Progress saved before topics had ids in progress holds only an index: store the topic id. */
    private fun migrateGrammarTopic() {
        val p = progress.value
        if (p.grammarTopicId.isNotEmpty()) return
        runCatching {
            val i = content.topicIndex(p)
            val id = content.topics[i].id
            progress.update { it.copy(grammarTopic = i, grammarTopicId = id) }
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
