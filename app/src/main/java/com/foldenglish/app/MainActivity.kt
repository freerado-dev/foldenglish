package com.foldenglish.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val B1 = Color(0xFF3B5BDB); val T1 = Color(0xFFEEF2FF)
val B2 = Color(0xFF2F9E44); val T2 = Color(0xFFEBFBEE)
val B3 = Color(0xFFE8590C); val T3 = Color(0xFFFFF4E6)
val B4 = Color(0xFF7048E8); val T4 = Color(0xFFF3F0FF)
val B5 = Color(0xFFC99700); val T5 = Color(0xFFFFF9DB)
val INK = Color(0xFF1C2433); val MUT = Color(0xFF5B6577); val BG = Color(0xFFF3F5F9)
val RED = Color(0xFFE03131)
val Caveat = FontFamily(Font(R.font.caveat, FontWeight.Bold))

class DrillReq(val title: String, val items: List<DrillItem>)

class MainActivity : ComponentActivity() {
    private lateinit var speaker: Speaker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        speaker = Speaker(this)
        val srs = Srs(this)
        val maps = loadMaps(this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = B1, background = BG, surface = BG)) {
                var idx by rememberSaveable { mutableIntStateOf(-1) }
                var lv by rememberSaveable { mutableStateOf("A1") }
                var tick by remember { mutableIntStateOf(0) }
                var drill by remember { mutableStateOf<DrillReq?>(null) }
                BackHandler(drill != null || idx >= 0) { if (drill != null) drill = null else idx = -1; tick++ }
                val d = drill
                when {
                    d != null -> DrillScreen(d.title, d.items, speaker, srs) { drill = null; tick++ }
                    idx >= 0 -> MapScreen(maps, idx, speaker, onBack = { idx = -1; tick++ },
                        onDrill = { m -> drill = DrillReq("Hovor: " + m.t, drillItems(m)) }) { idx = it; lv = maps[it].lv }
                    else -> ListScreen(maps, srs, lv, tick, { lv = it }, { idx = it }) { drill = it }
                }
            }
        }
    }

    override fun onDestroy() {
        speaker.shutdown()
        super.onDestroy()
    }
}

private val TABS = listOf("A1" to "A1", "A2" to "A2", "Frázy" to "Frázy", "R" to "Opakovanie")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(maps: List<MapItem>, srs: Srs, lv: String, tick: Int, onLevel: (String) -> Unit, onOpen: (Int) -> Unit, onDrill: (DrillReq) -> Unit) {
    val ctx = LocalContext.current
    val inked = remember(tick) { maps.filter { InkStore.hasInk(ctx, it.id) }.map { it.id }.toSet() }
    val due = remember(tick) { srs.due(maps) }
    Scaffold(
        containerColor = BG,
        topBar = {
            Column(Modifier.background(BG).statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("Angličtina A1–A2", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = INK)
                Text("Ťukni na anglické slovo pre výslovnosť. 🎤 Hovor = precvič vety nahlas.", fontSize = 14.sp, color = MUT)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TABS.forEach { (k, label) ->
                        FilterChip(selected = lv == k, onClick = { onLevel(k) },
                            label = { Text(if (k == "R" && due.isNotEmpty()) "$label (${due.size})" else label, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = B1, selectedLabelColor = Color.White))
                    }
                }
            }
        },
    ) { pad ->
        if (lv == "R") {
            ReviewPane(maps, srs, due, pad, onDrill)
            return@Scaffold
        }
        val list = remember(maps, lv) { maps.withIndex().filter { it.value.lv == lv } }
        // the first phrase lesson that still has sentences you haven't tried
        val nextUp = remember(tick, lv) { if (lv != "Frázy") null else list.firstOrNull { (_, m) -> drillItems(m).any { !srs.seen(it.key) } } }
        LazyVerticalGrid(
            state = key(lv) { rememberLazyGridState() },
            columns = GridCells.Adaptive(260.dp),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (nextUp != null) item(key = "next", span = { GridItemSpan(maxLineSpan) }) {
                val core = list.filter { it.value.sec.startsWith("Jadro") }
                val left = core.count { (_, m) -> drillItems(m).any { !srs.seen(it.key) } }
                InfoCard("Pokračuj: ${nextUp.value.t}",
                    if (left > 0) "Jadro: ${core.size - left} z ${core.size} lekcií prejdených. Ideálne jedna nová denne a k tomu Opakovanie."
                    else "Jadro máš prejdené. Ďalšie lekcie si vyberaj podľa toho, čo práve potrebuješ.", "Otvoriť lekciu") { onOpen(nextUp.index) }
            }
            val groups = list.withIndex().groupBy { it.value.value.sec }
            groups.forEach { (sec, part) ->
            if (sec.isNotEmpty()) item(key = "sec-$sec", span = { GridItemSpan(maxLineSpan) }) {
                Text(sec, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = INK, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
            }
            itemsIndexed(part, key = { _, it -> it.value.value.id }) { _, (n, entry) ->
                val (i, m) = entry
                val items = drillItems(m)
                val known = items.count { srs.known(it.key) }
                Row(
                    Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp))
                        .clickable { onOpen(i) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val done = known == items.size && items.isNotEmpty()
                    Box(Modifier.size(36.dp).background(if (done) B2 else T1, CircleShape), contentAlignment = Alignment.Center) {
                        Text(if (done) "✓" else "${n + 1}", color = if (done) Color.White else B1, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.t, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = INK, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(m.c, fontFamily = Caveat, fontSize = 22.sp, color = MUT, maxLines = 1)
                        if (items.any { srs.seen(it.key) }) Text("Vety: $known / ${items.size} naučené", fontSize = 12.sp, color = B2)
                    }
                    if (m.id in inked) Icon(Icons.Default.Edit, "Máš poznámky", tint = B3, modifier = Modifier.size(18.dp))
                }
            }
            }
        }
    }
}

@Composable
private fun ReviewPane(maps: List<MapItem>, srs: Srs, due: List<DrillItem>, pad: PaddingValues, onDrill: (DrillReq) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfoCard("Na dnes zopakuj", if (due.isEmpty()) "Dnes nemáš nič na opakovanie. Precvič novú mapu cez 🎤 Hovor."
            else "${due.size} viet z rôznych máp. Opakovanie v správny čas je najrýchlejšia cesta, ako si ich zapamätať natrvalo.",
            if (due.isEmpty()) null else "Začať (${due.size})") { onDrill(DrillReq("Opakovanie", due.shuffled())) }
        listOf("A1" to "Zmiešané A1", "A2" to "Zmiešané A2", "Frázy" to "Zmiešané frázy").forEach { (k, label) ->
            val all = maps.filter { it.lv == k }.flatMap(::drillItems)
            // once you have practised enough, mix only sentences you have already met
            val pool = all.filter { srs.seen(it.key) }.takeIf { it.size >= 10 } ?: all
            InfoCard(label, "10 náhodných viet z rôznych tém. Striedanie tém pomáha zapamätať si gramatiku dlhšie.", "Začať") {
                onDrill(DrillReq(label, pool.shuffled().take(10)))
            }
        }
        Text("Ako to funguje: každú vetu, ktorú precvičíš, ti appka pripomenie znova – zajtra, o 2, 4, 7, 14 a 30 dní. Keď vetu nevieš, vráti sa na začiatok.",
            color = MUT, fontSize = 13.sp)
    }
}

@Composable
private fun InfoCard(title: String, text: String, button: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp)) {
        Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = INK)
        Text(text, color = MUT, fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp))
        if (button != null) Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = B1)) { Text(button) }
    }
}
