package com.foldenglish.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

enum class Mic { IDLE, STARTING, LISTENING, PROCESSING }

/**
 * Wraps Android speech recognition (American English).
 *
 * Phones often have several recognition services and any of them can drop the connection
 * (error 11), be busy or lack English. A failing service is retried once, then the next
 * one is used, and finally [onGiveUp] lets the screen open Google's own voice dialog.
 */
class Listener(
    private val ctx: Context,
    private val onState: (Mic) -> Unit,
    private val onResult: (List<String>?, String?) -> Unit,
    private val onGiveUp: (message: String) -> Unit,
) {
    private sealed interface Engine { val id: String }
    private data object Default : Engine { override val id = "default" }
    private data object OnDevice : Engine { override val id = "device" }
    private data class Service(val c: ComponentName) : Engine { override val id: String get() = c.flattenToString() }

    private val main = Handler(Looper.getMainLooper())
    private val prefs = ctx.getSharedPreferences("speech", Context.MODE_PRIVATE)
    private var rec: SpeechRecognizer? = null
    /** Callbacks from an older session are ignored. */
    private var session = 0
    private var releasedAt = 0L

    private fun engines(): List<Engine> {
        val services = runCatching {
            ctx.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
                .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
        }.getOrDefault(emptyList())
            .filter { it.packageName.startsWith("com.google.") }
            .sortedByDescending { it.packageName == "com.google.android.googlequicksearchbox" }
            .map(::Service)
        val all = buildList {
            if (SpeechRecognizer.isRecognitionAvailable(ctx)) add(Default)
            addAll(services)
            if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) add(OnDevice)
        }
        // the service that worked last time goes first
        val last = prefs.getString("engine", null)
        return all.sortedByDescending { it.id == last }
    }

    fun start() {
        stop()
        val list = engines()
        if (list.isEmpty()) { onGiveUp("Na telefóne chýba rozpoznávanie reči. Nainštaluj appku Google."); return }
        onState(Mic.STARTING)
        // the first service gets two attempts
        attempt(listOf(list.first()) + list, 0)
    }

    private fun attempt(plan: List<Engine>, k: Int) {
        val my = ++session
        // a service that was just released needs a moment, otherwise it disconnects the new client
        val wait = (releasedAt + 300 - System.currentTimeMillis()).coerceIn(0, 300)
        main.postDelayed({ if (my == session) open(plan, k, my) }, wait)
    }

    private fun open(plan: List<Engine>, k: Int, my: Int) {
        val engine = plan[k]
        fun fail(e: Int) {
            if (my != session) return
            release()
            if (k + 1 < plan.size) { onState(Mic.STARTING); attempt(plan, k + 1) }
            else { session++; onState(Mic.IDLE); onGiveUp(message(e)) }
        }
        val watchdog = Runnable { fail(SpeechRecognizer.ERROR_CLIENT) }
        val r = try {
            when (engine) {
                Default -> SpeechRecognizer.createSpeechRecognizer(ctx)
                is Service -> SpeechRecognizer.createSpeechRecognizer(ctx, engine.c)
                OnDevice -> if (Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
                    else SpeechRecognizer.createSpeechRecognizer(ctx)
            }
        } catch (_: Exception) { fail(SpeechRecognizer.ERROR_CLIENT); return }
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {
                if (my != session) return
                main.removeCallbacks(watchdog); onState(Mic.LISTENING)
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { if (my == session) onState(Mic.PROCESSING) }
            override fun onError(e: Int) {
                main.removeCallbacks(watchdog)
                if (my != session) return
                when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(null, "Nič som nepočul. Skús znova.")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> if (k + 1 < plan.size) fail(e) else finish(null, message(e))
                    else -> fail(e)
                }
            }
            override fun onResults(b: Bundle?) {
                main.removeCallbacks(watchdog)
                if (my != session) return
                val res = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
                if (res.isEmpty()) { finish(null, "Nič som nepočul. Skús znova."); return }
                prefs.edit().putString("engine", engine.id).apply()
                finish(res, null)
            }
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        main.postDelayed(watchdog, 5000)
        try { r.startListening(intent()) } catch (_: Exception) { main.removeCallbacks(watchdog); fail(SpeechRecognizer.ERROR_CLIENT) }
    }

    private fun finish(res: List<String>?, err: String?) {
        session++
        release()
        onState(Mic.IDLE)
        onResult(res, err)
    }

    private fun message(e: Int) = when (e) {
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "Rozpoznávanie potrebuje internet alebo stiahnutý offline balík angličtiny."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Povoľ mikrofón tejto appke aj appke Google."
        12, 13 -> "Rozpoznávaniu chýba angličtina. Stiahni English (US) v nastaveniach hlasu Google."
        else -> "Rozpoznávanie reči neodpovedá (chyba $e). Aktualizuj appku Google a skús znova."
    }

    private fun release() {
        val r = rec ?: return
        rec = null
        runCatching { r.cancel() }
        runCatching { r.destroy() }
        releasedAt = System.currentTimeMillis()
    }

    /** Cancels everything, including a pending retry. */
    fun stop() {
        session++
        release()
        onState(Mic.IDLE)
    }

    companion object {
        fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        }
    }
}
