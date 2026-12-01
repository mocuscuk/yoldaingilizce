package com.mocuscuk.yoldaingilizce.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mocuscuk.yoldaingilizce.data.TargetLanguage

/**
 * Tells, under the language picker, when the phone cannot speak or understand the language
 * being learned (Greek voices are often not installed). Says nothing while it is checking,
 * when everything is there, or when the phone cannot tell.
 */
@Composable
fun VoiceSupportNote(language: TargetLanguage) {
    val context = LocalContext.current
    var voiceMissing by remember(language.code) { mutableStateOf(false) }
    var earMissing by remember(language.code) { mutableStateOf(false) }
    DisposableEffect(language.code) {
        val stop = checkVoice(context, language) { voice, ear ->
            voiceMissing = voice
            earMissing = ear
        }
        onDispose(stop)
    }
    if (!voiceMissing && !earMissing) return
    Column(Modifier.padding(top = 8.dp)) {
        if (voiceMissing) {
            Text(
                "Telefonda ${language.nameTr} ses yüklü değil, ${language.nameTr} cümleler okunamaz. " +
                    "Ses ayarlarından ${language.nameTr} sesi indir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) { Text("${language.nameTr} sesi indir") }
        }
        if (earMissing) {
            Text(
                "Bu telefonun konuşma tanıması ${language.nameTr} desteklemiyor görünüyor. " +
                    "Cevapları direksiyon tuşlarıyla ya da Türkçe “biliyorum”, “bilmiyorum” diyerek verebilirsin.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** Checks the voice and the speech recognition; [result] gets (voice missing, recognition missing). Returns a stop. */
private fun checkVoice(context: Context, language: TargetLanguage, result: (Boolean, Boolean) -> Unit): () -> Unit {
    if (language.code == "en") return {}
    val app = context.applicationContext
    var voiceMissing = false
    var earMissing = false
    var tts: TextToSpeech? = null
    tts = TextToSpeech(app) { status ->
        val t = tts
        if (status == TextToSpeech.SUCCESS && t != null) {
            voiceMissing = runCatching { t.isLanguageAvailable(language.locale) < TextToSpeech.LANG_AVAILABLE }
                .getOrDefault(false)
            result(voiceMissing, earMissing)
        }
        runCatching { t?.shutdown() }
    }
    var recognizer: SpeechRecognizer? = null
    if (Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isRecognitionAvailable(app)) {
        runCatching {
            val r = SpeechRecognizer.createSpeechRecognizer(app)
            recognizer = r
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.locale.toLanguageTag())
            r.checkRecognitionSupport(intent, ContextCompat.getMainExecutor(app), object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    // Many engines (Google on Samsung phones too) list only the languages they can
                    // recognise offline, and say nothing about the far longer online list. So only an
                    // engine that lists its online languages and leaves this one out counts as missing.
                    val online = support.onlineLanguages
                    val all = online + support.installedOnDeviceLanguages + support.pendingOnDeviceLanguages +
                        support.supportedOnDeviceLanguages
                    earMissing = online.isNotEmpty() && all.none { it.substringBefore('-') == language.locale.language }
                    result(voiceMissing, earMissing)
                    runCatching { r.destroy() }
                }

                override fun onError(error: Int) {
                    runCatching { r.destroy() }
                }
            })
        }
    }
    return {
        runCatching { tts?.shutdown() }
        runCatching { recognizer?.destroy() }
    }
}
