package com.pocketcosmos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WidgetSettingsPanel(
    settings: CosmosSettings,
    sourceWidgetId: Int?,
    onSpeed: (Int) -> Unit,
    onInterval: (Int) -> Unit,
    onEventFrequency: (EventFrequency) -> Unit,
    onChange: (Int, (WidgetConfig) -> WidgetConfig) -> Unit
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val configsFlow = remember(context) { context.widgetConfigs().configs.retrySettingsRead() }
    val configs by configsFlow.collectAsStateWithLifecycle(initialValue = null)
    var widgetIds by remember { mutableStateOf<List<Int>?>(null) }
    var selectedId by rememberSaveable(sourceWidgetId) { mutableStateOf(sourceWidgetId) }
    LaunchedEffect(owner, context) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            widgetIds = withContext(Dispatchers.IO) { WidgetUpdates.ids(context).sorted() }
        }
    }

    Text("ウィジェット設定", style = MaterialTheme.typography.titleLarge)
    Choices("通常時の画像更新間隔", INTERVALS, settings.intervalMinutes,
        { if (it < 60) "${it}分" else "${it / 60}時間" }, onInterval)
    Choices("共通の公転速度", SPEEDS, settings.timeline.speed,
        { "%,d倍".format(java.util.Locale.JAPAN, it) }, onSpeed)
    Choices("架空の宇宙イベント", EventFrequency.entries, settings.eventFrequency, { it.label }, onEventFrequency)
    Text("ホーム画面での通常更新は、省電力制御により遅れる場合があります。")
    HorizontalDivider()

    val ids = widgetIds
    val profiles = configs
    if (ids == null || profiles == null) {
        Text("ウィジェットを確認中…")
        return
    }
    val id = selectedId?.takeIf { it in ids } ?: ids.firstOrNull()
    if (id == null) {
        Text("ホーム画面にPocket Cosmosを追加すると、ここで表示を変更できます。")
        return
    }

    Choices("表示を変更するウィジェット", ids, id, { "ウィジェット #$it" }, { selectedId = it })
    if (ids.size > 1) {
        Text("ホーム画面で対象のウィジェットをタップしてから、この設定を開くと選択できます。")
    }
    val profile = profiles[id] ?: WidgetConfig()
    fun change(transform: (WidgetConfig) -> WidgetConfig) = onChange(id, transform)

    Text("サイズはホーム画面で変更できます。サイズを変えても選んだ設定は引き継がれます。")
    Choices("表示モード", WidgetMode.entries, profile.mode, { it.label }) { mode ->
        change { it.copy(mode = mode) }
    }
    if (profile.mode == WidgetMode.PLANET_FOCUS) {
        FocusChoice(profile.focusId) { focusId -> change { it.copy(focusId = focusId) } }
    }
    if (profile.mode == WidgetMode.STELLAR_OBJECTS) {
        Choices("表示する天体", StellarObject.entries, profile.stellarObject, { it.label }) { stellar ->
            change { it.copy(stellarObject = stellar) }
        }
    }
    if (profile.mode == WidgetMode.STAR_MAP) {
        Choices("表示する星座", Constellation.entries, profile.constellation, { it.label }) { constellation ->
            change { it.copy(constellation = constellation) }
        }
        WidgetToggle("星座線を表示", profile.showConstellationLines) { checked ->
            change { it.copy(showConstellationLines = checked) }
        }
        WidgetToggle("恒星の名前を表示", profile.showStarNames) { checked ->
            change { it.copy(showStarNames = checked) }
        }
    }
    Choices("時計の位置", ClockPosition.entries, profile.clockPosition, { it.label }) { position ->
        change { it.copy(clockPosition = position) }
    }
    Choices("時計の文字色", ClockColor.entries, profile.clockColor, { it.label }) { color ->
        change { it.copy(clockColor = color) }
    }
    Choices("時計の文字サイズ", ClockSize.entries, profile.clockSize, { it.label }) { size ->
        change { it.copy(clockSize = size) }
    }
    WidgetToggle("日付と曜日", profile.showDate) { checked -> change { it.copy(showDate = checked) } }
    if (profile.mode == WidgetMode.SOLAR_SYSTEM || profile.mode == WidgetMode.SPACESHIP_HUD) {
        WidgetToggle("惑星の表示", profile.showPlanets) { checked -> change { it.copy(showPlanets = checked) } }
    }
    Choices("背景の星の密度", StarDensity.entries, profile.starDensity, { it.label }) { density ->
        change { it.copy(starDensity = density) }
    }
    if (profile.mode == WidgetMode.SPACESHIP_HUD) {
        Text("4×1は時計を優先します。縦に広げるとステータス表示が増えます。")
        WidgetToggle("バッテリー残量と充電状態", profile.showBattery) { checked ->
            change { it.copy(showBattery = checked) }
        }
        WidgetToggle("選択中の宇宙モード", profile.showMode) { checked ->
            change { it.copy(showMode = checked) }
        }
        WidgetToggle("公転速度の表示", profile.showSpeed) { checked ->
            change { it.copy(showSpeed = checked) }
        }
        WidgetToggle("次の天文イベントと残り日数", profile.showNextAstronomyEvent) { checked ->
            change { it.copy(showNextAstronomyEvent = checked) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, values: List<T>, selected: T, label: (T) -> String, onChoose: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { value ->
            FilterChip(value == selected, { onChoose(value) }, { Text(label(value)) })
        }
    }
}

@Composable
private fun FocusChoice(focusId: String, onChoose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val focus = CelestialCatalog.find(focusId) ?: CelestialCatalog.forPlanet(Planet.EARTH)
    Box {
        FilterChip(open, { open = true }, { Text("表示する天体　${focus.name}") })
        DropdownMenu(open, { open = false }) {
            CelestialCatalog.bodies.forEach { body ->
                DropdownMenuItem(text = { Text(body.name) }, onClick = {
                    onChoose(body.id)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun WidgetToggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f))
        Switch(value, onCheckedChange = null)
    }
}
