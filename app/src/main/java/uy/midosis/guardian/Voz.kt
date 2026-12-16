package uy.midosis.guardian

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Micrófono y voz del teléfono para el asistente. mandar(t, x): parcial, final, error, fin · dijo(): terminó de hablar. Todo en el hilo principal. */
class Voz(private val c: Context, private val mandar: (String, String) -> Unit, private val dijo: () -> Unit) {
    private var sr: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var listo = false
    private var espera: String? = null

    /** El de Google si está (entiende mejor el español de acá); si no, el que tenga el teléfono. */
    private fun servicio(): ComponentName? = c.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        .firstOrNull { it.serviceInfo.packageName == "com.google.android.googlequicksearchbox" }?.serviceInfo?.let { ComponentName(it.packageName, it.name) }

    fun escuchar() {
        soltar()
        val s = servicio(); val r = if (s != null) SpeechRecognizer.createSpeechRecognizer(c, s) else SpeechRecognizer.createSpeechRecognizer(c)
        sr = r
        fun fin() { if (sr === r) { soltar(); mandar("fin", "") } }
        fun mejor(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) { if (sr !== r) return; val t = mejor(b); if (t.isNotEmpty()) mandar("final", t) else mandar("error", "no-speech"); fin() }
            override fun onPartialResults(b: Bundle?) { if (sr !== r) return; val t = mejor(b); if (t.isNotEmpty()) mandar("parcial", t) }
            override fun onError(e: Int) {
                if (sr !== r) return
                mandar("error", when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"; SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "network"; else -> "código $e" }); fin()
            }
            override fun onReadyForSpeech(b: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-UY").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName))
    }
    /** Dejó de apretar o cerró: lo dicho hasta ahí se usa; si no había nada, termina igual. */
    fun dejar() {
        val r = sr ?: return
        try { r.stopListening() } catch (_: Exception) {}
        Handler(Looper.getMainLooper()).postDelayed({ if (sr === r) { soltar(); mandar("fin", "") } }, 2_500)
    }
    private fun soltar() { val r = sr ?: return; sr = null; try { r.destroy() } catch (_: Exception) {} }

    fun decir(t: String) {
        if (t.isEmpty()) { espera = null; tts?.stop(); return }
        if (listo) { hablar(t); return }
        espera = t
        if (tts == null) tts = TextToSpeech(c) { ok ->
            if (ok != TextToSpeech.SUCCESS) { tts = null; espera = null; dijo(); return@TextToSpeech }
            val v = tts ?: return@TextToSpeech
            for (l in listOf("es-UY", "es-AR", "es-US", "es-MX", "es-ES")) if (v.setLanguage(Locale.forLanguageTag(l)) >= TextToSpeech.LANG_COUNTRY_AVAILABLE) break
            v.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { dijo() }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { dijo() }
            })
            listo = true; espera?.let { hablar(it) }; espera = null
        }
    }
    private fun hablar(t: String) { if (tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "midosis") != TextToSpeech.SUCCESS) dijo() }
    fun cerrar() { soltar(); tts?.shutdown(); tts = null; listo = false }
}
