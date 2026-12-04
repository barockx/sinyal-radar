package id.oktav.sinyalradar.ui

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.oktav.sinyalradar.model.Device
import id.oktav.sinyalradar.model.SourceType
import kotlinx.coroutines.delay

private fun heat(level: Float, lost: Boolean): Pair<String, Color> = when {
    lost -> "Sinyal hilang" to Color(0xFF90A4AE)
    level > 0.8f -> "SANGAT PANAS — sangat dekat!" to TrackerRed
    level > 0.6f -> "Panas — sudah dekat" to Color(0xFFFF8A65)
    level > 0.4f -> "Hangat" to WarnOrange
    level > 0.2f -> "Dingin" to Color(0xFF81D4FA)
    else -> "Sangat dingin — masih jauh" to Color(0xFF90CAF9)
}

@Composable
fun TrackerScreen(
    device: Device?,
    history: List<Int>,
    now: Long,
    scanning: Boolean,
    onStartScan: () -> Unit,
    onStopTracking: () -> Unit,
) {
    if (device == null) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("🎯", fontSize = 48.sp)
            Spacer(Modifier.height(12.dp))
            Text("Belum ada perangkat dipilih", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Buka tab Daftar atau Radar, lalu ketuk \"Lacak\" pada perangkat yang ingin dicari letaknya.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    var beepOn by rememberSaveable { mutableStateOf(true) }
    val lost = now - device.lastSeen > 8_000
    val level = if (lost) 0f else strength(device.rssi)
    val (label, color) = heat(level, lost)

    val tone = remember {
        try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        } catch (_: Exception) {
            null
        }
    }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    val currentLevel by rememberUpdatedState(level)
    LaunchedEffect(beepOn, scanning) {
        while (beepOn && scanning) {
            val l = currentLevel
            if (l > 0f) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
            delay((1300 - l * 1200).toLong().coerceAtLeast(100L))
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            device.displayName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            "${device.category} · ${device.address}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))

        Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 18.dp.toPx()
                val arcSize = Size(size.width - w, size.height - w)
                val topLeft = Offset(w / 2, w / 2)
                drawArc(
                    Color.White.copy(alpha = 0.08f), 135f, 270f, false,
                    topLeft = topLeft, size = arcSize, style = Stroke(w, cap = StrokeCap.Round),
                )
                if (level > 0f) {
                    drawArc(
                        color, 135f, 270f * level, false,
                        topLeft = topLeft, size = arcSize, style = Stroke(w, cap = StrokeCap.Round),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (lost || device.rssi == null) "—" else "${device.rssi}",
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text("dBm", style = MaterialTheme.typography.bodySmall)
                Text(formatDistance(if (lost) null else device.estimatedDistanceM()), style = MaterialTheme.typography.titleMedium)
            }
        }

        Text(label, color = color, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (lost) {
            Text(
                "Tidak terdengar selama ${(now - device.lastSeen) / 1000} detik. Coba bergerak ke arah lain.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }

        Sparkline(history, color)

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Bunyi bip (makin dekat, makin cepat)", modifier = Modifier.weight(1f))
            Switch(checked = beepOn, onCheckedChange = { beepOn = it })
        }

        if (!scanning) {
            Button(onClick = onStartScan, modifier = Modifier.fillMaxWidth()) { Text("Mulai pindai") }
        }

        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(12.dp)) {
                Text("Cara mencari", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "1. Berjalan perlahan dan berhenti 2–3 detik tiap beberapa langkah agar angka stabil.\n" +
                        "2. Angka mendekati nol (misalnya -45) berarti dekat; -90 berarti jauh.\n" +
                        "3. Putar badan pelan-pelan: tubuh Anda menghalangi sinyal, jadi arah dengan angka tertinggi adalah arah perangkat.\n" +
                        "4. Periksa tas, saku jaket, bawah jok, laci, balik perabot, stopkontak, dan hiasan dinding.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (device.type == SourceType.WIFI) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Catatan: Android membatasi pemindaian Wi-Fi (±4 kali per 2 menit), jadi angka untuk Wi-Fi diperbarui lambat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnOrange,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onStopTracking, modifier = Modifier.fillMaxWidth()) { Text("Berhenti melacak") }
        Spacer(Modifier.width(1.dp).height(24.dp))
    }
}

@Composable
private fun Sparkline(values: List<Int>, color: Color) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(80.dp)
            .padding(vertical = 8.dp),
    ) {
        if (values.size < 2) return@Canvas
        val minV = -100f
        val maxV = -30f
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val y = size.height * (1f - ((v - minV) / (maxV - minV)).coerceIn(0f, 1f))
            val x = i * stepX
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx()))
    }
}
