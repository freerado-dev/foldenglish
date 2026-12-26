package com.foldenglish.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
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
    var mic by remember { mutableStateOf(Mic.IDLE) }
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

    fun heard(res: List<String>) {
        val cur = current ?: return
        val r = Match.check(cur.answers, res)
        result = r; tries++
        grade(r.correct)
        if (r.correct) speaker.say(cur.answers.first())
    }
    // Last resort when no recognition service answers: Google's own voice window
    var useDialog by remember { mutableStateOf(false) }
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val res = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty().filter { it.isNotBlank() }
        if (r.resultCode == Activity.RESULT_OK && res.isNotEmpty()) { useDialog = true; error = null; heard(res) }
        else { useDialog = false; error = error ?: "Nič som nepočul. Skús znova." }
    }
    fun openDialog(message: String?) {
        error = message
        try { dialog.launch(Listener.intent()) }
        catch (_: Exception) { useDialog = false; error = message ?: "Rozpoznávanie reči sa nepodarilo otvoriť. Skús znova." }
    }
    val listener = remember {
        Listener(ctx, { mic = it }, { res, err -> error = err; if (res != null) heard(res) }, { openDialog(it) })
    }
    DisposableEffect(Unit) { onDispose { listener.stop() } }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { speaker.stop(); listener.start() } else error = "Bez mikrofónu môžeš použiť „Ukáž odpoveď“."
    }
    fun listen() {
        error = null
        if (useDialog) { speaker.stop(); openDialog(null); return }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            speaker.stop(); listener.start()
        } else perm.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun next() { listener.stop(); pos++; result = null; revealed = false; error = null; tries = 0 }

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

                MicButton(mic == Mic.LISTENING) { if (mic == Mic.IDLE) listen() else listener.stop() }
                Text(when (mic) {
                    Mic.IDLE -> "Ťukni a hovor"
                    Mic.STARTING -> "Zapínam mikrofón… počkaj"
                    Mic.LISTENING -> "Počúvam… hovor"
                    Mic.PROCESSING -> "Vyhodnocujem…"
                }, color = MUT, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))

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
                        OutlinedButton(onClick = { listener.stop(); revealed = true; grade(false); speaker.say(item.answers.first()) }) { Text("Ukáž odpoveď") }
                    }
                    if (result != null || revealed) {
                        Button(onClick = ::next, colors = ButtonDefaults.buttonColors(containerColor = B1)) { Text("Ďalej →") }
                    }
                }
                if (result == null && !revealed) {
                    TextButton(onClick = { listener.stop(); revealed = true }) { Text("Nemôžem teraz hovoriť – ukáž a ohodnotím sa sám", fontSize = 13.sp) }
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
