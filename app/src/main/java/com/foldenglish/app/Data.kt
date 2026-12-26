package com.foldenglish.app

import android.content.Context
import android.speech.tts.TextToSpeech
import android.widget.Toast
import org.json.JSONArray
import java.util.Locale

data class MapItem(
    val id: String, val lv: String, val t: String, val c: String,
    val s: List<String>, val i: String,
    val r: List<Pair<String, String>>, val rt: String,
    val x: List<Pair<String, String>>,
    val m: List<String>, val bad: Pair<String, String>, val good: Pair<String, String>,
    val z: List<String>, val n: String,
)

fun loadMaps(ctx: Context): List<MapItem> {
    val a = JSONArray(ctx.assets.open("maps.json").bufferedReader().readText())
    fun JSONArray.strs() = List(length()) { getString(it) }
    fun JSONArray.pair() = getString(0) to getString(1)
    fun JSONArray.pairs() = List(length()) { getJSONArray(it).pair() }
    return List(a.length()) {
        val o = a.getJSONObject(it)
        MapItem(
            o.getString("id"), o.getString("lv"), o.getString("t"), o.getString("c"),
            o.getJSONArray("s").strs(), o.getString("i"),
            o.getJSONArray("r").pairs(), o.getString("rt"),
            o.getJSONArray("x").pairs(),
            o.getJSONArray("m").strs(), o.getJSONArray("bad").pair(), o.getJSONArray("good").pair(),
            o.getJSONArray("z").strs(), o.optString("n"),
        )
    }
}

/** English text-to-speech (American voice). */
class Speaker(ctx: Context) {
    private val app = ctx.applicationContext
    private var ready = false
    private var missing = false
    private var warned = false
    var slow = false
    private lateinit var tts: TextToSpeech

    init {
        tts = TextToSpeech(app) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val r = tts.setLanguage(Locale.US)
                missing = r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED
                ready = true
            }
        }
    }

    fun say(text: String) {
        if (!ready) { toast("Hlas sa ešte načítava…"); return }
        if (missing && !warned) {
            warned = true
            toast("Chýba anglický hlas. Nastavenia › Prevod textu na reč › nainštaluj English (US).")
        }
        tts.setSpeechRate(if (slow) 0.6f else 0.95f)
        tts.speak(clean(text), TextToSpeech.QUEUE_FLUSH, null, "u")
    }

    private fun toast(s: String) = Toast.makeText(app, s, Toast.LENGTH_LONG).show()

    fun shutdown() = tts.shutdown()

    companion object {
        fun clean(s: String) = s.replace("**", "")
            .replace(Regex("\\(.*?\\)"), " ")
            .replace("…", " ")
            .replace(" / ", ". ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
