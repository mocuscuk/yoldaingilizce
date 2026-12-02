package com.mocuscuk.yoldaingilizce.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.mocuscuk.yoldaingilizce.lesson.Lessons
import java.io.ByteArrayOutputStream

/** An emoji and a two-colour gradient for a lesson, shared by the phone screen and the car artwork. */
data class ModeStyle(val emoji: String, val from: Int, val to: Int)

object ModeStyles {
    private val styles = mapOf(
        Lessons.JOURNEY to ModeStyle("🚗", 0xFFFF8A3D.toInt(), 0xFFFF3D7F.toInt()),
        Lessons.LISTENING to ModeStyle("🎧", 0xFF12B886.toInt(), 0xFF1098AD.toInt()),
        Lessons.SCENARIO to ModeStyle("🎭", 0xFF845EF7.toInt(), 0xFF5F3DC4.toInt()),
        Catalog.SCENARIOS to ModeStyle("🎬", 0xFF9775FA.toInt(), 0xFF7048E8.toInt()),
        Lessons.CHAT to ModeStyle("💬", 0xFF3DA9FF.toInt(), 0xFF6A5CFF.toInt()),
        Lessons.SPEAK to ModeStyle("🗣️", 0xFF94D82D.toInt(), 0xFF2B8A3E.toInt()),
        Lessons.ERRORS to ModeStyle("📝", 0xFFFF6B6B.toInt(), 0xFFC2255C.toInt()),
        Lessons.VOCAB to ModeStyle("📚", 0xFF22C58B.toInt(), 0xFF0E9AA7.toInt()),
        Lessons.REVIEW to ModeStyle("🔁", 0xFFB45CFF.toInt(), 0xFF7B3DFF.toInt()),
        Lessons.GRAMMAR to ModeStyle("🧩", 0xFFFFB627.toInt(), 0xFFFF7A1A.toInt()),
        Lessons.GRAMMAR_EXPLAIN to ModeStyle("🎓", 0xFF4DABF7.toInt(), 0xFF1971C2.toInt()),
        Lessons.PLACEMENT to ModeStyle("🎯", 0xFFFF5A5F.toInt(), 0xFFD6336C.toInt()),
        Lessons.SUMMARY to ModeStyle("🏆", 0xFF00C2D1.toInt(), 0xFF2F80ED.toInt()),
        Lessons.REPORT to ModeStyle("📈", 0xFF20C997.toInt(), 0xFF5C7CFA.toInt()),
        Catalog.LANGUAGES to ModeStyle("🌍", 0xFF2F9E44.toInt(), 0xFF1864AB.toInt()),
        Lessons.LANG_PREFIX + "en" to ModeStyle("🇬🇧", 0xFF364FC7.toInt(), 0xFFC92A2A.toInt()),
        Lessons.LANG_PREFIX + "it" to ModeStyle("🇮🇹", 0xFF2B8A3E.toInt(), 0xFFC92A2A.toInt()),
        Lessons.LANG_PREFIX + "el" to ModeStyle("🇬🇷", 0xFF0D5EAF.toInt(), 0xFF4DABF7.toInt()),
        Lessons.LANG_PREFIX + "es" to ModeStyle("🇪🇸", 0xFFC92A2A.toInt(), 0xFFF59F00.toInt()),
        Lessons.LANG_PREFIX + "de" to ModeStyle("🇩🇪", 0xFF212529.toInt(), 0xFFE8590C.toInt()),
        Catalog.TOPICS to ModeStyle("🗂️", 0xFF8E7CFF.toInt(), 0xFF4D7CFF.toInt()),
        Lessons.TOPIC_PREFIX + "business" to ModeStyle("💼", 0xFF5C7CFA.toInt(), 0xFF364FC7.toInt()),
        Lessons.TOPIC_PREFIX + "travel" to ModeStyle("✈️", 0xFF15AABF.toInt(), 0xFF1C7ED6.toInt()),
        Lessons.TOPIC_PREFIX + "daily" to ModeStyle("☕", 0xFFF59F00.toInt(), 0xFFE8590C.toInt()),
        Lessons.TOPIC_PREFIX + Lessons.TOPIC_ALL to ModeStyle("🎲", 0xFFE64980.toInt(), 0xFFAE3EC9.toInt()),
    )
    private val fallback = ModeStyle("🎧", 0xFF7C4DFF.toInt(), 0xFF448AFF.toInt())

    fun of(id: String): ModeStyle = styles[id]
        ?: when {
            id.startsWith(Lessons.SCENARIO_PREFIX) -> styles.getValue(Lessons.SCENARIO)
            id.startsWith(Lessons.LANG_PREFIX) -> of(Lessons.splitLanguage(id).second)
            else -> fallback
        }

    private val pngCache = HashMap<String, ByteArray>()

    /**
     * A small square PNG: the gradient with the emoji in the middle. Android Auto shows it
     * as the tile in the browse grid and as the background of the now playing screen.
     */
    @Synchronized
    fun artwork(id: String): ByteArray = pngCache.getOrPut(id) {
        val size = 320
        val style = of(id)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), style.from, style.to, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 48f, 48f, bg)
        // A soft light circle behind the emoji, for a bit of depth.
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) }
        canvas.drawCircle(size / 2f, size / 2f, size * 0.32f, glow)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size * 0.38f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT
        }
        val y = size / 2f - (text.descent() + text.ascent()) / 2f
        canvas.drawText(style.emoji, size / 2f, y, text)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        out.toByteArray()
    }
}
