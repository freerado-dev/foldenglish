package com.foldenglish.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/** Wraps Android speech recognition (American English). */
class Listener(private val ctx: Context, private val onState: (listening: Boolean) -> Unit, private val onResult: (List<String>?, String?) -> Unit) {
    private var rec: SpeechRecognizer? = null

    fun available() = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun start() {
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) = onState(true)
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() = onState(false)
            override fun onError(e: Int) {
                onState(false)
                onResult(null, when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nič som nepočul. Skús znova."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                        "Rozpoznávanie potrebuje internet alebo stiahnutý offline balík angličtiny."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Povoľ appke mikrofón."
                    else -> "Rozpoznávanie zlyhalo (chyba $e). Skús znova."
                })
            }
            override fun onResults(b: Bundle?) {
                onState(false)
                onResult(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf(), null)
            }
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        })
    }

    fun stop() { rec?.destroy(); rec = null }
}

/**
 * Speaking practice: shows a Slovak sentence, you say it in English,
 * the app checks it, then you hear the correct version.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrillScreen(title: String, items: List<DrillItem>, speaker: Speaker, srs: Srs, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val queue = remember(items) { mutableStateListOf<DrillItem>().apply { addAll(items) } }
    var pos by remember(items) { mutableIntStateOf(0) }
    var good by remember(items) { mutableIntStateOf(0) }
    var tries by remember(items) { mutableIntStateOf(0) }
    var listening by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Match.Result?>(null) }
    var revealed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val firstTry = remember(items) { mutableStateMapOf<String, Boolean>() }
    val item = queue.getOrNull(pos)

    val current by rememberUpdatedState(item)
    fun grade(correct: Boolean) {
        val it = current ?: return
        if (it.key !in firstTry) {
            firstTry[it.key] = correct
            srs.record(it.key, correct)
            if (correct) good++
            // wrong answers come back at the end of the session
            if (!correct) queue.add(it)
        }
    }

    val listener = remember {
        Listener(ctx, { listening = it }) { res, err ->
            error = err
            val cur = current
            if (res != null && cur != null) {
                val r = Match.check(cur.answers, res)
                result = r; tries++
                grade(r.correct)
                if (r.correct) speaker.say(cur.answers.first())
            }
        }
    }
    DisposableEffect(Unit) { onDispose { listener.stop() } }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { speaker.stop(); listener.start() } else error = "Bez mikrofónu môžeš použiť „Ukáž odpoveď“."
    }
    fun listen() {
        error = null
        if (!listener.available()) { error = "Na telefóne chýba rozpoznávanie reči. Nainštaluj Google appku alebo Speech Services."; return }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            speaker.stop(); listener.start()
        } else perm.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun next() { pos++; result = null; revealed = false; error = null; tries = 0 }

    Scaffold(
        containerColor = BG,
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Späť") } },
                actions = {
                    if (item != null) Text("${minOf(pos + 1, queue.size)} / ${queue.size}", color = MUT, modifier = Modifier.padding(end = 16.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BG),
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (item == null) {
                    Spacer(Modifier.height(40.dp))
                    Text("Hotovo!", fontFamily = Caveat, fontSize = 56.sp, color = INK)
                    Text("Na prvý pokus správne: $good z ${firstTry.size}", fontSize = 18.sp, color = INK, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("Vety, ktoré ti nešli, ti appka pripomenie zajtra v záložke Opakovanie.", color = MUT, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = B1)) { Text("Späť") }
                    return@Column
                }
                LinearProgressIndicator(progress = { pos.toFloat() / queue.size }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), color = B2, trackColor = T2)
                Text(item.mapTitle, color = MUT, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text("Povedz po anglicky:", color = MUT, fontSize = 14.sp)
                Text(item.sk, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = INK, textAlign = TextAlign.Center,
                    lineHeight = 32.sp, modifier = Modifier.padding(vertical = 12.dp))

                MicButton(listening) { if (listening) listener.stop().also { listening = false } else listen() }
                Text(if (listening) "Počúvam… hovor" else "Ťukni a hovor", color = MUT, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))

                error?.let { Text(it, color = RED, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp)) }

                result?.let { r ->
                    Spacer(Modifier.height(16.dp))
                    Column(
                        Modifier.fillMaxWidth().background(if (r.correct) T2 else RED.copy(alpha = 0.07f), RoundedCornerShape(16.dp)).padding(14.dp),
                    ) {
                        Text(if (r.correct) "✓ Výborne!" else "✕ Ešte nie celkom", fontWeight = FontWeight.ExtraBold,
                            color = if (r.correct) B2 else RED, fontSize = 18.sp)
                        Text("Počul som: „${r.heard}“", color = MUT, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                        if (!r.correct) {
                            Spacer(Modifier.height(6.dp))
                            Text(buildAnnotatedString {
                                r.target.forEachIndexed { k, w ->
                                    withStyle(SpanStyle(color = if (r.hit.getOrElse(k) { false }) B2 else RED, fontWeight = FontWeight.Bold)) { append(w) }
                                    append(" ")
                                }
                            }, fontSize = 18.sp)
                            Text("Zelené slová si povedal, červené chýbajú.", color = MUT, fontSize = 12.sp)
                        }
                    }
                }
                if (revealed || (result != null && !result!!.correct && tries >= 2) || result?.correct == true) {
                    Spacer(Modifier.height(12.dp))
                    AnswerCard(item.answers, speaker)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (result?.correct != true && !revealed) {
                        OutlinedButton(onClick = { revealed = true; grade(false); speaker.say(item.answers.first()) }) { Text("Ukáž odpoveď") }
                    }
                    if (result != null || revealed) {
                        Button(onClick = ::next, colors = ButtonDefaults.buttonColors(containerColor = B1)) { Text("Ďalej →") }
                    }
                }
                if (result == null && !revealed) {
                    TextButton(onClick = { revealed = true }) { Text("Nemôžem teraz hovoriť – ukáž a ohodnotím sa sám", fontSize = 13.sp) }
                }
                if (revealed && result == null && item.key !in firstTry) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { grade(true); next() }, colors = ButtonDefaults.buttonColors(containerColor = B2)) { Text("Vedel som") }
                        Button(onClick = { grade(false); next() }, colors = ButtonDefaults.buttonColors(containerColor = RED)) { Text("Nevedel som") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerCard(answers: List<String>, speaker: Speaker) {
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Text("Správne:", color = MUT, fontSize = 13.sp)
        answers.forEachIndexed { k, a ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a, fontSize = if (k == 0) 19.sp else 15.sp, fontWeight = if (k == 0) FontWeight.ExtraBold else FontWeight.Normal,
                    color = if (k == 0) INK else MUT, modifier = Modifier.weight(1f))
                IconButton(onClick = { speaker.say(a) }) { Icon(Icons.AutoMirrored.Filled.VolumeUp, "Prehrať", tint = B1) }
            }
            if (k == 0 && answers.size > 1) Text("Dá sa povedať aj:", color = MUT, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MicButton(listening: Boolean, onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "p")
    val s by pulse.animateFloat(1f, if (listening) 1.12f else 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "s")
    FilledIconButton(
        onClick = onClick,
        modifier = Modifier.size(96.dp).scale(s),
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (listening) RED else B1),
    ) { Icon(Icons.Default.Mic, "Hovoriť", tint = Color.White, modifier = Modifier.size(44.dp)) }
}
