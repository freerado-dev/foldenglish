package com.foldenglish.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private const val SK_CHARS = "áäčďéíĺľňóôŕšťúýžÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽ"

/** Turns **bold** into coloured words; English bold words can be tapped to hear them. */
fun rich(s: String, hl: Color, speaker: Speaker?): AnnotatedString = buildAnnotatedString {
    s.split("**").forEachIndexed { i, p ->
        if (i % 2 == 0) { append(p); return@forEachIndexed }
        val style = SpanStyle(color = hl, fontWeight = FontWeight.ExtraBold)
        if (speaker != null && p.none { it in SK_CHARS }) {
            withLink(LinkAnnotation.Clickable("w$i", TextLinkStyles(style)) { speaker.say(p) }) { append(p) }
        } else withStyle(style) { append(p) }
    }
}

fun Modifier.dashed(c: Color, r: Dp = 10.dp) = drawBehind {
    drawRoundRect(c, cornerRadius = CornerRadius(r.toPx()),
        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(maps: List<MapItem>, index: Int, speaker: Speaker, onBack: () -> Unit, onDrill: (MapItem) -> Unit, onGo: (Int) -> Unit) {
    val ctx = LocalContext.current
    val m = maps[index]
    var draw by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(TOOLS[0]) }
    var slow by remember { mutableStateOf(speaker.slow) }
    var askClear by remember { mutableStateOf(false) }
    val scroll = remember(index) { ScrollState(0) }

    Scaffold(
        containerColor = BG,
        topBar = {
            TopAppBar(
                title = { Text(m.t, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Späť") } },
                actions = {
                    IconButton(onClick = { speaker.stop(); onDrill(m) }) { Icon(Icons.Default.Mic, "Hovor – precvič vety", tint = B2) }
                    TextButton(onClick = { slow = !slow; speaker.slow = slow }) {
                        Text(if (slow) "🐢 0,6×" else "1×", fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { draw = !draw }) {
                        Icon(if (draw) Icons.Default.EditOff else Icons.Default.Edit,
                            if (draw) "Ukončiť kreslenie" else "Kresliť", tint = if (draw) B3 else INK)
                    }
                    IconButton(onClick = { onGo(index - 1) }, enabled = index > 0) { Icon(Icons.Default.ChevronLeft, "Predchádzajúca") }
                    IconButton(onClick = { onGo(index + 1) }, enabled = index < maps.lastIndex) { Icon(Icons.Default.ChevronRight, "Ďalšia") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BG),
            )
        },
    ) { pad ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(pad)) {
            val cw = minOf(maxWidth, 1000.dp)
            val wide = cw >= 600.dp
            // Notes are tied to the layout width, so folded and unfolded screens each keep their own drawing.
            val key = "${m.id}_${(cw.value / 40f).roundToInt()}"
            val strokes = remember(key) { mutableStateListOf<InkStroke>().apply { addAll(InkStore.load(ctx, key)) } }
            val history = remember(key) { mutableStateListOf<List<InkStroke>>() }
            val save = { InkStore.save(ctx, key, strokes.toList()) }

            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll, enabled = !draw),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(cw).padding(horizontal = 10.dp)) {
                        val nx = maps.firstOrNull { it.id == m.n }
                        val go: (String) -> Unit = { n -> onGo(maps.indexOfFirst { it.id == n }) }
                        val pos = maps.filter { it.lv == m.lv }.indexOf(m) + 1
                        val badge = "${m.lv} · ${pos} / ${maps.count { it.lv == m.lv }}"
                        if (m.isPhrases) PhraseContent(m, badge, wide, speaker, nx, go) { onDrill(m) }
                        else MapContent(m, badge, wide, speaker, nx, go) { onDrill(m) }
                        InkLayer(strokes, draw, tool,
                            onBeforeChange = { history.add(strokes.toList()); if (history.size > 50) history.removeAt(0) },
                            onChange = save, modifier = Modifier.matchParentSize())
                    }
                }
                if (draw) ToolBar(tool, { tool = it }, canUndo = history.isNotEmpty(),
                    onUndo = { strokes.clear(); strokes.addAll(history.removeAt(history.lastIndex)); save() },
                    onClear = { if (strokes.isNotEmpty()) askClear = true })
            }
            if (askClear) AlertDialog(
                onDismissRequest = { askClear = false },
                title = { Text("Vymazať kresbu?") },
                text = { Text("Zmaže všetko, čo si nakreslil na tejto mape. Krokom späť to vieš vrátiť.") },
                confirmButton = { TextButton(onClick = { history.add(strokes.toList()); strokes.clear(); save(); askClear = false }) { Text("Vymazať") } },
                dismissButton = { TextButton(onClick = { askClear = false }) { Text("Zrušiť") } },
            )
        }
    }
}

@Composable
private fun ToolBar(tool: Tool, onTool: (Tool) -> Unit, canUndo: Boolean, onUndo: () -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding()
            .horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TOOLS.forEach { t ->
            val sel = t == tool
            Column(
                Modifier.width(if (t.erase) 64.dp else 54.dp)
                    .background(if (sel) T1 else Color.Transparent, RoundedCornerShape(12.dp))
                    .border(if (sel) 2.dp else 0.dp, if (sel) B1 else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { onTool(t) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                    when {
                        t.erase -> Box(Modifier.size(width = 30.dp, height = 18.dp).rotate(-25f)
                            .background(Color(0xFFFFA8C5), RoundedCornerShape(4.dp))
                            .border(1.5.dp, INK, RoundedCornerShape(4.dp)))
                        t.width > 10 -> Box(Modifier.size(width = 26.dp, height = 14.dp).background(t.color.copy(alpha = 0.8f), RoundedCornerShape(4.dp)))
                        else -> Box(Modifier.size(22.dp).background(t.color, CircleShape))
                    }
                }
                Text(t.short, fontSize = 11.sp, fontWeight = if (sel || t.erase) FontWeight.ExtraBold else FontWeight.Normal, color = INK)
            }
        }
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = onUndo, enabled = canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Krok späť") }
        IconButton(onClick = onClear) { Icon(Icons.Default.DeleteSweep, "Vymazať všetko") }
    }
}

@Composable
private fun MapContent(m: MapItem, badge: String, wide: Boolean, sp: Speaker, next: MapItem?, onNext: (String) -> Unit, onDrill: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).background(Color.White, RoundedCornerShape(22.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Hero
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(badge, color = B5, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                modifier = Modifier.background(T5, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 2.dp))
            Row(Modifier.clickable { sp.say(m.c) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.c, fontFamily = Caveat, fontSize = 48.sp, color = INK, textAlign = TextAlign.Center)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.VolumeUp, "Prehrať", tint = MUT, modifier = Modifier.size(22.dp))
            }
            Text(m.t, color = MUT, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
        }
        val b1: @Composable (Modifier) -> Unit = { md ->
            MBox(1, "V skratke", B1, md) {
                m.s.forEach { Bullet(rich(it, B1, sp)) }
                Tip(rich(m.i, B1, sp), T1)
            }
        }
        val b2: @Composable (Modifier) -> Unit = { md ->
            MBox(2, "Tvorenie a pravidlá", B2, md) {
                m.r.forEach { (k, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Text(k, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = MUT, modifier = Modifier.width(96.dp))
                        Row(Modifier.weight(1f).dashed(B2).clickable { sp.say(v) }.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(rich(v, B2, sp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK, modifier = Modifier.weight(1f))
                            Speak()
                        }
                    }
                }
                Tip(rich(m.rt, B2, sp), T2)
            }
        }
        val b3: @Composable (Modifier) -> Unit = { md ->
            MBox(3, "Príklady s prekladom", B3, md) {
                m.x.forEach { (en, sk) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).background(T3, RoundedCornerShape(12.dp))
                        .clickable { sp.say(en) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Tag("EN", B3); Text(rich(en, B3, sp), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = INK)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Tag("SK", INK); Text(plainText(sk), fontSize = 15.sp, color = MUT)
                            }
                        }
                        Speak()
                    }
                }
            }
        }
        val b4: @Composable (Modifier) -> Unit = { md ->
            MBox(4, "Typické chyby Slovákov", B4, md) {
                m.m.forEach { Bullet(rich(it, B4, sp)) }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight().background(RED.copy(alpha = 0.07f), RoundedCornerShape(12.dp)).dashed(RED, 12.dp).padding(10.dp)) {
                        Text("✕ " + m.bad.first, fontWeight = FontWeight.Bold, color = INK, fontSize = 15.sp)
                        Text(m.bad.second, color = MUT, fontSize = 13.sp)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().background(B2.copy(alpha = 0.07f), RoundedCornerShape(12.dp)).dashed(B2, 12.dp)
                        .clickable { sp.say(m.good.first) }.padding(10.dp)) {
                        Row { Text("✓ " + m.good.first, fontWeight = FontWeight.Bold, color = INK, fontSize = 15.sp, modifier = Modifier.weight(1f)); Speak() }
                        Text(m.good.second, color = MUT, fontSize = 13.sp)
                    }
                }
            }
        }
        if (wide) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                b1(Modifier.weight(1f).fillMaxHeight()); b2(Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                b3(Modifier.weight(1f).fillMaxHeight()); b4(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            b1(Modifier.fillMaxWidth()); b2(Modifier.fillMaxWidth()); b3(Modifier.fillMaxWidth()); b4(Modifier.fillMaxWidth())
        }
        DialogBox(5, m, sp)
        DrillBanner(m, onDrill)
        MBox(6, "Ako si to zapamätať", B5, Modifier.fillMaxWidth()) {
            m.z.forEachIndexed { j, z ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text("${j + 1}  ", color = B5, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(rich(z, B5, sp), fontSize = 16.sp, color = INK)
                }
            }
            if (next != null) {
                Spacer(Modifier.height(6.dp))
                Text(buildAnnotatedString {
                    append("Ďalšia téma: ")
                    withStyle(SpanStyle(color = B5, fontWeight = FontWeight.ExtraBold)) { append(next.t) }
                    append("  →")
                }, fontSize = 15.sp, color = INK, modifier = Modifier.fillMaxWidth().background(T5, RoundedCornerShape(12.dp))
                    .clickable { onNext(next.id) }.padding(12.dp))
            }
        }
    }
}

private fun plainText(s: String) = s.replace("**", "")

@Composable
private fun MBox(n: Int, title: String, c: Color, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.border(2.dp, c, RoundedCornerShape(18.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).background(c, CircleShape), contentAlignment = Alignment.Center) {
                Text("$n", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp,
                modifier = Modifier.background(c, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 3.dp))
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun Bullet(t: AnnotatedString) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("•  ", fontSize = 16.sp, color = INK)
        Text(t, fontSize = 16.sp, color = INK, lineHeight = 23.sp)
    }
}

@Composable
private fun Tip(t: AnnotatedString, bg: Color) {
    Text(t, fontSize = 15.sp, color = INK, lineHeight = 22.sp,
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(10.dp))
}

@Composable
private fun Tag(s: String, c: Color) {
    Text(s, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(end = 7.dp).background(c, RoundedCornerShape(5.dp)).padding(horizontal = 5.dp))
}

@Composable
private fun Speak() {
    Icon(Icons.AutoMirrored.Filled.VolumeUp, "Prehrať", tint = MUT.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
}

val B6 = Color(0xFF0C8599); val T6 = Color(0xFFE3FAFC)

@Composable
private fun DialogBox(n: Int, m: MapItem, sp: Speaker) {
    if (m.d.isEmpty()) return
    MBox(n, "Rozhovor", B6, Modifier.fillMaxWidth()) {
        m.d.forEach { (who, en, sk) ->
            val isA = who == "A"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isA) Arrangement.Start else Arrangement.End) {
                Column(
                    Modifier.fillMaxWidth(0.86f).padding(vertical = 4.dp)
                        .background(if (isA) T6 else T1, RoundedCornerShape(14.dp))
                        .clickable { sp.say(en) }.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(rich(en, if (isA) B6 else B1, sp), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = INK)
                    Text(sk, fontSize = 14.sp, color = MUT)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { sp.sayLines(m.d.map { it.first to it.second }) }) {
            Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Prehrať celý rozhovor")
        }
    }
}

@Composable
private fun DrillBanner(m: MapItem, onDrill: () -> Unit) {
    if (m.q.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().background(B2, RoundedCornerShape(18.dp)).clickable { onDrill() }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Mic, null, tint = B2, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Hovor: precvič ${m.q.size} viet nahlas", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            Text("Uvidíš vetu po slovensky, povieš ju po anglicky a appka ťa skontroluje.", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun PhraseContent(m: MapItem, badge: String, wide: Boolean, sp: Speaker, next: MapItem?, onNext: (String) -> Unit, onDrill: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).background(Color.White, RoundedCornerShape(22.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(badge, color = B5, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                modifier = Modifier.background(T5, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 2.dp))
            Row(Modifier.clickable { sp.say(m.c) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.c, fontFamily = Caveat, fontSize = 46.sp, color = INK, textAlign = TextAlign.Center)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.VolumeUp, "Prehrať", tint = MUT, modifier = Modifier.size(22.dp))
            }
            Text(m.t, color = MUT, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
            if (m.intro.isNotEmpty()) Text(m.intro, color = MUT, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        }
        val groups = m.g.withIndex().toList()
        if (wide) groups.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { (k, gr) -> PhraseGroup(k, gr.first, gr.second, sp, Modifier.weight(1f).fillMaxHeight()) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        } else groups.forEach { (k, gr) -> PhraseGroup(k, gr.first, gr.second, sp, Modifier.fillMaxWidth()) }
        if (m.tips.isNotEmpty()) MBox(m.g.size + 1, "Dobré vedieť", B4, Modifier.fillMaxWidth()) {
            m.tips.forEach { Bullet(rich(it, B4, sp)) }
        }
        DialogBox(m.g.size + 2, m, sp)
        DrillBanner(m, onDrill)
        if (next != null) {
            Text(buildAnnotatedString {
                append("Ďalšia téma: ")
                withStyle(SpanStyle(color = B5, fontWeight = FontWeight.ExtraBold)) { append(next.t) }
                append("  →")
            }, fontSize = 15.sp, color = INK, modifier = Modifier.fillMaxWidth().background(T5, RoundedCornerShape(12.dp))
                .clickable { onNext(next.id) }.padding(12.dp))
        }
    }
}

@Composable
private fun PhraseGroup(k: Int, title: String, list: List<Pair<String, String>>, sp: Speaker, md: Modifier) {
    val (c, t) = listOf(B1 to T1, B2 to T2, B3 to T3, B4 to T4)[k % 4]
    MBox(k + 1, title, c, md) {
        list.forEach { (en, sk) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).background(t, RoundedCornerShape(12.dp))
                .clickable { sp.say(en) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(en, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = INK)
                    Text(sk, fontSize = 14.sp, color = MUT)
                }
                Speak()
            }
        }
    }
}
