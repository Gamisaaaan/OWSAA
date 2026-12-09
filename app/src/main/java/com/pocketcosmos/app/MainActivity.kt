package com.pocketcosmos.app

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private val cosmosColors = darkColorScheme(
    primary = Color(0xFFB6F4E4), onPrimary = Color(0xFF00382D),
    background = Color(0xFF090B20), onBackground = Color(0xFFEDF0FA),
    surface = Color(0xFF141831), onSurface = Color(0xFFEDF0FA),
    surfaceVariant = Color(0xFF202643), onSurfaceVariant = Color(0xFFC0C9E4)
)
private val pixel = FontFamily(Font(R.font.cosmos_pixel))

class MainActivity : ComponentActivity() {
    private var pendingTrack: Job? = null
    private var sourceWidgetId by mutableStateOf<Int?>(null)
    private var astronomyLaunch by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sourceWidgetId = intent.widgetId()
        astronomyLaunch = intent.getBooleanExtra(EXTRA_OPEN_ASTRONOMY, false)
        enableEdgeToEdge()
        val repository = cosmosSettings()
        val widgetStore = widgetConfigs()
        setContent {
            val settingsFlow = remember(repository) { repository.settings.retrySettingsRead() }
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val externalMusicEnabled = settings?.externalMusicEnabled == true
            LaunchedEffect(externalMusicEnabled) {
                if (externalMusicEnabled) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        ExternalMusic.recover(this@MainActivity)
                    }
                }
            }
            var error by remember { mutableStateOf<String?>(null) }
            val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    pendingTrack?.cancel()
                    pendingTrack = lifecycleScope.launch {
                        val title = withContext(Dispatchers.IO) {
                            try {
                                contentResolver.query(
                                    uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                                )
                                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                            } catch (_: RuntimeException) {
                                null
                            }
                        }
                        lifecycle.withResumed {
                            MusicPlayback.play(
                                this@MainActivity, uri, title?.takeIf { it.isNotBlank() } ?: "選択した曲"
                            )
                        }
                    }
                }
            }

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

            fun changeAstronomyNotifications(enabled: Boolean) = update {
                repository.setAstronomyNotifications(enabled)
                AstronomyAlerts.sync(this@MainActivity, enabled)
            }

            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) changeAstronomyNotifications(true)
                else error = "端末の通知の許可をオンにすると、天文イベントを通知できます。"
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
                        val screenScroll = rememberScrollState()
                        Column(
                            Modifier.fillMaxSize().verticalScroll(screenScroll).padding(16.dp),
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
                                    sourceWidgetId = sourceWidgetId,
                                    screenScroll = screenScroll,
                                    astronomyLaunch = astronomyLaunch,
                                    onSpeed = { speed -> update { repository.setSpeed(speed) } },
                                    onPause = { update { repository.togglePaused() } },
                                    onInterval = { minutes -> update { repository.setInterval(minutes) } },
                                    onEventFrequency = { frequency -> update { repository.setEventFrequency(frequency) } },
                                    onObservationRegion = { region ->
                                        update {
                                            repository.setObservationRegion(region)
                                            if (current.astronomyNotificationsEnabled) {
                                                AstronomyAlerts.checkSoon(this@MainActivity)
                                            }
                                        }
                                    },
                                    onAstronomyNotifications = { enabled ->
                                        val requiresPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            ContextCompat.checkSelfPermission(
                                                this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                                            ) != PackageManager.PERMISSION_GRANTED
                                        if (enabled && requiresPermission) {
                                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            changeAstronomyNotifications(enabled)
                                        }
                                    },
                                    onExternalMusicEnabled = { enabled ->
                                        update { repository.setExternalMusicEnabled(enabled) }
                                    },
                                    onWidgetChange = { id, transform ->
                                        update {
                                            if (id in WidgetUpdates.ids(this@MainActivity)) {
                                                widgetStore.update(id, transform)
                                            }
                                        }
                                    },
                                    onChooseTrack = { audioPicker.launch(arrayOf("audio/*")) },
                                    onStopMusic = {
                                        pendingTrack?.cancel()
                                        MusicPlayback.stop(this@MainActivity)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sourceWidgetId = intent.widgetId()
        astronomyLaunch = intent.getBooleanExtra(EXTRA_OPEN_ASTRONOMY, false)
    }

    private fun Intent.widgetId(): Int? = getIntExtra(
        AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID
    ).takeUnless { it == AppWidgetManager.INVALID_APPWIDGET_ID }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Simulator(
    settings: CosmosSettings,
    sourceWidgetId: Int?,
    screenScroll: ScrollState,
    astronomyLaunch: Boolean,
    onSpeed: (Int) -> Unit,
    onPause: () -> Unit,
    onInterval: (Int) -> Unit,
    onEventFrequency: (EventFrequency) -> Unit,
    onObservationRegion: (ObservationRegion) -> Unit,
    onAstronomyNotifications: (Boolean) -> Unit,
    onExternalMusicEnabled: (Boolean) -> Unit,
    onWidgetChange: (Int, (WidgetConfig) -> WidgetConfig) -> Unit,
    onChooseTrack: () -> Unit,
    onStopMusic: () -> Unit
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(Planet.EARTH) }
    var focusHistory by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var stellarObject by rememberSaveable { mutableStateOf<StellarObject?>(null) }
    var showStarMap by rememberSaveable { mutableStateOf(false) }
    var showAstronomy by rememberSaveable(astronomyLaunch) { mutableStateOf(astronomyLaunch) }
    val focusId = focusHistory.lastOrNull()
    fun openFocus(id: String) {
        if (focusId != id) focusHistory = ArrayList(focusHistory + id)
    }
    val stellarOpen = stellarObject != null
    LaunchedEffect(focusId, showSettings, stellarOpen, showStarMap, showAstronomy) { screenScroll.scrollTo(0) }
    if (showAstronomy) {
        AstronomyScreen(settings, onObservationRegion, onAstronomyNotifications) { showAstronomy = false }
        return
    }
    if (showStarMap) {
        StarMapScreen(onBack = { showStarMap = false })
        return
    }
    val body = focusId?.let(CelestialCatalog::find)
    if (body != null) {
        BodyFocusScreen(body, onSelect = { openFocus(it.id) }, onBack = {
            focusHistory = ArrayList(focusHistory.dropLast(1))
        })
        return
    }
    val selectedStellar = stellarObject
    if (selectedStellar != null) {
        StellarScreen(selectedStellar, onSelect = { stellarObject = it }, onBack = { stellarObject = null })
        TextButton(onClick = {
            stellarObject = null
            showSettings = true
        }) { Text("ウィジェットへの表示設定") }
        return
    }

    val music = MusicOrbit.state.collectAsStateWithLifecycle()
    val musicActive by remember(music) { derivedStateOf { music.value.active } }
    if (showSettings) {
        TextButton(onClick = { showSettings = false }) { Text("シミュレーターへ戻る") }
        BackHandler { showSettings = false }
        WidgetSettingsPanel(settings, sourceWidgetId, onSpeed, onInterval, onEventFrequency, onWidgetChange)
        return
    }

    PlanetCanvas(
        settings, music, selected,
        onSelect = { planet ->
            selected = planet
            openFocus(CelestialCatalog.forPlanet(planet).id)
        },
        onSelectSun = { openFocus(CelestialCatalog.sun.id) }
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Button(onClick = onPause, enabled = !musicActive) {
            Text(if (settings.timeline.paused) "再開" else "一時停止")
        }
        TextButton(onClick = { showSettings = true }) { Text("ウィジェット設定") }
    }
    TextButton(onClick = { stellarObject = StellarObject.BLACK_HOLE }) { Text("恒星・ブラックホールを見る") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { showStarMap = true }) { Text("星座マップ") }
        TextButton(onClick = { showAstronomy = true }) { Text("実際の天文イベント") }
    }
    MusicControls(
        externalEnabled = settings.externalMusicEnabled,
        onExternalMusicEnabled = onExternalMusicEnabled,
        onChooseTrack = onChooseTrack,
        onStopMusic = onStopMusic
    )
    Text("通常時の公転速度", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SPEEDS.zip(listOf("1", "1,000", "10,000", "100,000")).forEach { (speed, label) ->
            FilterChip(settings.timeline.speed == speed, { onSpeed(speed) }, { Text("${label}倍") })
        }
    }
    Text("惑星をタップして詳細を表示")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(false, { openFocus(CelestialCatalog.sun.id) }, { Text("太陽") })
        Planet.entries.forEach { planet ->
            FilterChip(
                selected == planet,
                {
                    selected = planet
                    openFocus(CelestialCatalog.forPlanet(planet).id)
                },
                { Text(planet.japaneseName) }
            )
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
            TextButton(onClick = { openFocus(CelestialCatalog.forPlanet(selected).id) }) { Text("拡大して見る") }
        }
    }
}

@Composable
private fun MusicControls(
    externalEnabled: Boolean,
    onExternalMusicEnabled: (Boolean) -> Unit,
    onChooseTrack: () -> Unit,
    onStopMusic: () -> Unit
) {
    val playback = MusicPlayback.state.collectAsStateWithLifecycle()
    val details by remember(playback) {
        derivedStateOf(structuralEqualityPolicy()) {
            with(playback.value) { Triple(playing, title, error) }
        }
    }
    val (playing, title, error) = details
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("音楽と同期", style = MaterialTheme.typography.titleMedium)
            if (title == null) {
                Text("端末内の曲を再生すると、ビートに合わせて惑星の公転速度が変わります。")
            } else {
                Text(
                    if (playing) "再生中　$title" else "準備中　$title",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onChooseTrack) { Text(if (title == null) "曲を選ぶ" else "曲を変更") }
                if (title != null) TextButton(onClick = onStopMusic) { Text("音楽を停止") }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            ExternalMusicControls(
                enabled = externalEnabled,
                localTrackSelected = title != null,
                onEnabled = onExternalMusicEnabled
            )
        }
    }
}

@Composable
private fun ExternalMusicControls(
    enabled: Boolean,
    localTrackSelected: Boolean,
    onEnabled: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val playback by ExternalMusic.state.collectAsStateWithLifecycle()
    var hasAccess by remember(context) { mutableStateOf(ExternalMusic.canRead(context)) }
    var settingsError by remember { mutableStateOf(false) }
    LaunchedEffect(owner, context, playback.connected) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            hasAccess = ExternalMusic.canRead(context)
        }
    }

    Row(
        Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = onEnabled),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Spotifyなどの再生と連動", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Switch(checked = enabled, onCheckedChange = null)
    }

    val status = when {
        !enabled -> "他のアプリで音楽を再生している間、公転を加速します。"
        !hasAccess -> "再生状態を取得するには、Androidの「通知へのアクセス」でPocket Cosmosを許可してください。"
        !playback.connected -> "再生アプリへの接続を待っています。"
        localTrackSelected -> "Pocket Cosmosで選んだ曲を優先しています。"
        playback.playing -> listOfNotNull("連動中", playback.appName, playback.title).joinToString("　")
        playback.title != null -> "一時停止中　${playback.title}"
        else -> "他のアプリでの再生を待っています。"
    }
    Text(
        status,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (enabled && !hasAccess) {
        TextButton(onClick = {
            try {
                context.startActivity(ExternalMusic.settingsIntent())
                settingsError = false
            } catch (_: ActivityNotFoundException) {
                settingsError = true
            }
        }) { Text("通知へのアクセスを開く") }
        if (settingsError) {
            Text("通知へのアクセス設定を開けませんでした。", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun PlanetCanvas(
    settings: CosmosSettings,
    music: State<MusicOrbitSnapshot>,
    selected: Planet,
    onSelect: (Planet) -> Unit,
    onSelectSun: () -> Unit
) {
    val owner = LocalLifecycleOwner.current
    val scene = remember { SolarScene(SceneSize.Simulator) }
    var frameTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var musicFrameTime by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val currentSettings by rememberUpdatedState(settings)
    val orbitTime by remember(music) {
        derivedStateOf { currentSettings.orbitTime(frameTime, music.value.offsetAt(musicFrameTime)) }
    }
    val positions by remember(scene, music) {
        derivedStateOf(structuralEqualityPolicy()) { scene.positions(orbitTime) }
    }
    val event by remember {
        derivedStateOf(structuralEqualityPolicy()) {
            cosmicEventAt(frameTime, currentSettings.eventFrequency, animated = true)
        }
    }
    val eventKind by remember { derivedStateOf(structuralEqualityPolicy()) { event?.kind } }
    val select by rememberUpdatedState(onSelect)
    val selectSun by rememberUpdatedState(onSelectSun)
    val musicActive by remember(music) { derivedStateOf { music.value.active } }
    val animate = !settings.timeline.paused || musicActive || settings.eventFrequency != EventFrequency.OFF
    LaunchedEffect(owner, animate) {
        fun updateFrameTimes() {
            frameTime = System.currentTimeMillis()
            musicFrameTime = SystemClock.elapsedRealtime()
        }

        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            updateFrameTimes()
            if (animate) {
                while (true) withFrameNanos { updateFrameTimes() }
            }
        }
    }

    Box {
        Canvas(
            Modifier.fillMaxWidth()
                .aspectRatio(scene.size.width.toFloat() / scene.size.height)
                .background(cosmosColors.surface)
                .semantics { contentDescription = "太陽と8惑星の軌道図" }
                .pointerInput(scene, music) {
                    detectTapGestures { offset ->
                        val x = offset.x * scene.size.width / size.width
                        val y = offset.y * scene.size.height / size.height
                        val planet = scene.hit(x, y, orbitTime)
                        val dx = x - scene.size.width / 2f
                        val dy = y - scene.size.height / 2f
                        if (planet != null) select(planet)
                        else if (dx * dx + dy * dy <= 16 * 16) selectSun()
                    }
                }
        ) {
            drawImage(
                scene.render(positions, selected, event).asImageBitmap(),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.None
            )
        }
        eventKind?.let { kind ->
            Text(
                "架空の演出  ${kind.label}",
                Modifier.align(Alignment.BottomStart).background(cosmosColors.surface).padding(6.dp),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
