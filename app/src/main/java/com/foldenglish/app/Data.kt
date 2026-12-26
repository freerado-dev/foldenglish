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
    /** Dialogue lines: speaker, English, Slovak. */
    val d: List<Triple<String, String, String>>,
    /** Speaking drill: Slovak prompt, accepted English answers. */
    val q: List<Pair<String, List<String>>>,
    // Phrase maps only
    val intro: String = "",
    val g: List<Pair<String, List<Pair<String, String>>>> = emptyList(),
    val tips: List<String> = emptyList(),
    /** Section heading in the phrase list. */
    val sec: String = "",
) {
    val isPhrases get() = g.isNotEmpty()
}

fun loadMaps(ctx: Context): List<MapItem> {
    val a = JSONArray(ctx.assets.open("maps.json").bufferedReader().readText())
    fun JSONArray?.strs() = if (this == null) emptyList() else List(length()) { getString(it) }
    fun JSONArray?.pair() = if (this == null) "" to "" else getString(0) to getString(1)
    fun JSONArray?.pairs() = if (this == null) emptyList() else List(length()) { getJSONArray(it).pair() }
    return List(a.length()) {
        val o = a.getJSONObject(it)
        val d = o.optJSONArray("d")
        val q = o.optJSONArray("q")
        val g = o.optJSONArray("g")
        MapItem(
            o.getString("id"), o.getString("lv"), o.getString("t"), o.getString("c"),
            o.optJSONArray("s").strs(), o.optString("i"),
            o.optJSONArray("r").pairs(), o.optString("rt"),
            o.optJSONArray("x").pairs(),
            o.optJSONArray("m").strs(), o.optJSONArray("bad").pair(), o.optJSONArray("good").pair(),
            o.optJSONArray("z").strs(), o.optString("n"),
            d = if (d == null) emptyList() else List(d.length()) { k -> d.getJSONArray(k).let { l -> Triple(l.getString(0), l.getString(1), l.getString(2)) } },
            q = if (q == null) emptyList() else List(q.length()) { k -> q.getJSONArray(k).let { l -> l.getString(0) to l.getString(1).split("|").map(String::trim) } },
            intro = o.optString("intro"),
            g = if (g == null) emptyList() else List(g.length()) { k -> g.getJSONArray(k).let { l -> l.getString(0) to l.getJSONArray(1).pairs() } },
            tips = o.optJSONArray("tips").strs(),
            sec = o.optString("sec"),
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
        tts.setPitch(1.0f)
        tts.speak(clean(text), TextToSpeech.QUEUE_FLUSH, null, "u")
    }

    /** Reads a dialogue: speaker A and B get a slightly different voice pitch. */
    fun sayLines(lines: List<Pair<String, String>>) {
        if (!ready) { toast("Hlas sa ešte načítava…"); return }
        tts.stop()
        tts.setSpeechRate(if (slow) 0.6f else 0.95f)
        lines.forEachIndexed { k, (who, text) ->
            tts.setPitch(if (who == "A") 1.0f else 0.8f)
            tts.speak(clean(text), TextToSpeech.QUEUE_ADD, null, "d$k")
            tts.playSilentUtterance(350, TextToSpeech.QUEUE_ADD, "s$k")
        }
        tts.setPitch(1.0f)
    }

    fun stop() { if (ready) tts.stop() }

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
