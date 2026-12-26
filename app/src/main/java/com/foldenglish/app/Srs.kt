package com.foldenglish.app

import android.content.Context
import org.json.JSONObject
import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

data class DrillItem(val key: String, val mapId: String, val mapTitle: String, val sk: String, val answers: List<String>)

fun drillItems(m: MapItem) = m.q.mapIndexed { k, (sk, en) -> DrillItem("${m.id}#$k", m.id, m.t, sk, en) }

/**
 * Spaced repetition (Leitner boxes). Every sentence you practise gets a box;
 * a correct answer moves it up (longer pause before the next review), a wrong one back to box 0.
 */
class Srs(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("srs", Context.MODE_PRIVATE)
    private val intervals = intArrayOf(1, 2, 4, 7, 14, 30)

    private fun today() = LocalDate.now().toEpochDay()

    private fun read(key: String): Pair<Int, Long>? = prefs.getString(key, null)?.let {
        val o = JSONObject(it); o.getInt("b") to o.getLong("d")
    }

    fun record(key: String, correct: Boolean) {
        val box = if (correct) min((read(key)?.first ?: -1) + 1, intervals.lastIndex) else 0
        val due = today() + if (correct) intervals[box] else 1
        prefs.edit().putString(key, JSONObject().put("b", box).put("d", due).toString()).apply()
    }

    fun isDue(key: String) = read(key)?.let { it.second <= today() } ?: false
    fun known(key: String) = (read(key)?.first ?: -1) >= 2
    fun seen(key: String) = read(key) != null

    fun due(maps: List<MapItem>) = maps.flatMap(::drillItems).filter { isDue(it.key) }
}

/** Compares what the user said with the accepted answers. */
object Match {
    private val contractions = listOf(
        "can't" to "can not", "cannot" to "can not", "won't" to "will not", "shan't" to "shall not",
        "n't" to " not", "i'm" to "i am", "'re" to " are", "'ve" to " have", "'ll" to " will", "'d" to " would",
        "let's" to "let us", "'s" to " is",
    )
    private val ones = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private val tens = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    private fun num(n: Int): String = when {
        n < 20 -> ones[n]
        n < 100 -> tens[n / 10] + if (n % 10 != 0) " " + ones[n % 10] else ""
        else -> n.toString()
    }

    fun words(s: String): List<String> {
        var t = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        t = t.replace('’', '\'').replace("okay", "ok").replace("o'clock", "oclock")
            .replace("wi-fi", "wifi").replace("gonna", "going to").replace("wanna", "want to").replace("gotta", "got to")
        t = t.replace(Regex("(\\d+):(\\d+)"), "$1 $2")
        for ((a, b) in contractions) t = t.replace(a, b)
        t = t.replace(Regex("[^a-z0-9 ]"), " ")
        t = t.replace(Regex("\\b(have )?got to\\b"), "have to")
        return t.split(Regex("\\s+")).filter { it.isNotBlank() }.flatMap { w ->
            val n = w.toIntOrNull()
            if (n != null && n < 100) num(n).split(" ") else listOf(w)
        }
    }

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = min(min(d[j] + 1, d[j - 1] + 1), prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }

    private fun same(a: String, b: String) = a == b || (min(a.length, b.length) >= 5 && lev(a, b) <= 1)

    /** Result: which target words were heard, and whether the answer counts as correct. */
    data class Result(val target: List<String>, val hit: List<Boolean>, val heard: String, val correct: Boolean, val score: Float)

    fun check(answers: List<String>, heard: List<String>): Result {
        var best: Result? = null
        for (ans in answers) for (h in heard.ifEmpty { listOf("") }) {
            val t = words(ans); val s = words(h)
            // word-level alignment (LCS) to see which target words were said
            val n = t.size; val m = s.size
            val dp = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) for (j in m - 1 downTo 0)
                dp[i][j] = if (same(t[i], s[j])) dp[i + 1][j + 1] + 1 else max(dp[i + 1][j], dp[i][j + 1])
            val hit = BooleanArray(n)
            var i = 0; var j = 0
            while (i < n && j < m) {
                if (same(t[i], s[j])) { hit[i] = true; i++; j++ }
                else if (dp[i + 1][j] >= dp[i][j + 1]) i++ else j++
            }
            val matched = hit.count { it }
            val extra = m - matched
            val missing = n - matched
            val allowed = (n - 1) / 6
            val correct = n > 0 && missing + extra <= allowed
            val score = if (n == 0) 0f else (matched - extra * 0.5f) / n
            val r = Result(ans.split(" ").let { ws -> if (ws.size == n) ws else t }, hit.toList(), h, correct, score)
            if (best == null || (r.correct && !best.correct) || (r.correct == best.correct && r.score > best.score)) best = r
        }
        return best!!
    }
}
