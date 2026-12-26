package com.foldenglish.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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

class MainActivity : ComponentActivity() {
    private lateinit var speaker: Speaker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        speaker = Speaker(this)
        val maps = loadMaps(this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = B1, background = BG, surface = BG)) {
                var idx by rememberSaveable { mutableIntStateOf(-1) }
                var lv by rememberSaveable { mutableStateOf("A1") }
                var inkTick by remember { mutableIntStateOf(0) }
                BackHandler(idx >= 0) { idx = -1; inkTick++ }
                if (idx < 0) ListScreen(maps, lv, inkTick, { lv = it }) { idx = it }
                else MapScreen(maps, idx, speaker, onBack = { idx = -1; inkTick++ }) { idx = it; lv = maps[it].lv }
            }
        }
    }

    override fun onDestroy() {
        speaker.shutdown()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(maps: List<MapItem>, lv: String, inkTick: Int, onLevel: (String) -> Unit, onOpen: (Int) -> Unit) {
    val ctx = LocalContext.current
    val inked = remember(inkTick) { maps.filter { InkStore.hasInk(ctx, it.id) }.map { it.id }.toSet() }
    Scaffold(
        containerColor = BG,
        topBar = {
            Column(Modifier.background(BG).statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("Myšlienkové mapy angličtiny", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = INK)
                Text("Ťukni na anglické slovo alebo vetu a začuješ výslovnosť. Ceruzkou si v mape kreslíš.",
                    fontSize = 14.sp, color = MUT)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("A1" to "A1 · začiatočník", "A2" to "A2 · mierne pokročilý").forEach { (k, label) ->
                        FilterChip(selected = lv == k, onClick = { onLevel(k) },
                            label = { Text(label, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = B1, selectedLabelColor = Color.White))
                    }
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(260.dp),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val list = maps.withIndex().filter { it.value.lv == lv }
            itemsIndexed(list, key = { _, it -> it.value.id }) { n, (i, m) ->
                Row(
                    Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp))
                        .clickable { onOpen(i) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(36.dp).background(T1, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${n + 1}", color = B1, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.t, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = INK, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(m.c, fontFamily = Caveat, fontSize = 22.sp, color = MUT, maxLines = 1)
                    }
                    if (m.id in inked) Icon(Icons.Default.Edit, "Máš poznámky", tint = B3, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
