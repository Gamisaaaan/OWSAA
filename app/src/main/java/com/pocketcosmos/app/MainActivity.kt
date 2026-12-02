package com.pocketcosmos.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import java.io.IOException

private val cosmosColors = darkColorScheme(
    primary = Color(0xFFB6F4E4), onPrimary = Color(0xFF00382D),
    background = Color(0xFF090B20), onBackground = Color(0xFFEDF0FA),
    surface = Color(0xFF141831), onSurface = Color(0xFFEDF0FA),
    surfaceVariant = Color(0xFF202643), onSurfaceVariant = Color(0xFFC0C9E4)
)
private val pixel = FontFamily(Font(R.font.cosmos_pixel))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = cosmosSettings()
        setContent {
            val settings by repository.settings.collectAsStateWithLifecycle(initialValue = null)
            var error by remember { mutableStateOf<String?>(null) }

            fun update(action: suspend () -> Unit) {
                lifecycleScope.launch {
                    try {
                        action()
                        WidgetUpdates.request(this@MainActivity)
                        error = null
                    } catch (_: IOException) {
                        error = "設定を保存できませんでした。もう一度お試しください。"
                    }
                }
            }

            LaunchedEffect(repository) {
                try {
                    repository.initialize()
                } catch (_: IOException) {
                    error = "設定を初期化できませんでした。"
                }
            }

            MaterialTheme(colorScheme = cosmosColors) {
                Scaffold { padding ->
                    Surface(Modifier.fillMaxSize().padding(padding), color = cosmosColors.background) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text("POCKET COSMOS", style = MaterialTheme.typography.headlineSmall, fontFamily = pixel)
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            val current = settings
                            if (current == null) {
                                if (error == null) Text("設定を読み込み中…")
                            } else {
                                Simulator(
                                    current,
                                    onSpeed = { speed -> update { repository.setSpeed(speed) } },
                                    onPause = { update { repository.togglePaused() } },
                                    onInterval = { minutes -> update { repository.setInterval(minutes) } }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Simulator(
    settings: CosmosSettings, onSpeed: (Int) -> Unit, onPause: () -> Unit, onInterval: (Int) -> Unit
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(Planet.EARTH) }
    if (showSettings) {
        TextButton(onClick = { showSettings = false }) { Text("シミュレーターへ戻る") }
        BackHandler { showSettings = false }
        Text("ウィジェット設定", style = MaterialTheme.typography.titleLarge)
        Text("惑星画像の更新間隔")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            INTERVALS.forEach { minutes ->
                val label = if (minutes < 60) "${minutes}分" else "${minutes / 60}時間"
                FilterChip(settings.intervalMinutes == minutes, { onInterval(minutes) }, { Text(label) })
            }
        }
        Text("画像の更新は省電力制御で遅れる場合があります。時刻と日付はホーム画面で自動更新されます。")
        return
    }

    PlanetCanvas(settings.timeline, selected) { selected = it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Button(onClick = onPause) { Text(if (settings.timeline.paused) "再開" else "一時停止") }
        TextButton(onClick = { showSettings = true }) { Text("ウィジェット設定") }
    }
    Text("公転速度", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SPEEDS.zip(listOf("1", "1,000", "10,000", "100,000")).forEach { (speed, label) ->
            FilterChip(settings.timeline.speed == speed, { onSpeed(speed) }, { Text("${label}倍") })
        }
    }
    Text("惑星をタップして詳細を表示")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Planet.entries.forEach { planet ->
            FilterChip(selected == planet, { selected = planet }, { Text(planet.japaneseName) })
        }
    }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(selected.japaneseName, style = MaterialTheme.typography.titleLarge)
            Text("公転周期 ${selected.periodDays} 日　平均直径 ${selected.diameterKm} km")
            Text(selected.detail)
        }
    }
}

@Composable
private fun PlanetCanvas(timeline: Timeline, selected: Planet, onSelect: (Planet) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val scene = remember { SolarScene(SceneSize.Simulator) }
    var frameTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val sequence by rememberUpdatedState(timeline)
    val positions by remember(scene) {
        derivedStateOf(structuralEqualityPolicy()) { scene.positions(sequence.at(frameTime)) }
    }
    val select by rememberUpdatedState(onSelect)
    LaunchedEffect(owner, timeline) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            frameTime = System.currentTimeMillis()
            if (!timeline.paused) {
                while (true) withFrameNanos { frameTime = System.currentTimeMillis() }
            }
        }
    }

    Canvas(
        Modifier.fillMaxWidth()
            .aspectRatio(scene.size.width.toFloat() / scene.size.height)
            .background(cosmosColors.surface)
            .semantics { contentDescription = "太陽と8惑星の軌道図" }
            .pointerInput(scene) {
                detectTapGestures { offset ->
                    scene.hit(
                        offset.x * scene.size.width / size.width,
                        offset.y * scene.size.height / size.height,
                        sequence.at(frameTime)
                    )?.let(select)
                }
            }
    ) {
        drawImage(
            scene.render(positions, selected).asImageBitmap(),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.None
        )
    }
}
