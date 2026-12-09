package com.pocketcosmos.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

private val starMapSceneSize = SceneSize(288, 216)
private const val STAR_MAP_FRAME_NANOS = 80_000_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StarMapScreen(onBack: () -> Unit) {
    var season by rememberSaveable { mutableStateOf<SkySeason?>(null) }
    var constellation by rememberSaveable { mutableStateOf(Constellation.ORION) }
    var showLines by rememberSaveable { mutableStateOf(true) }
    var showNames by rememberSaveable { mutableStateOf(true) }
    val visibleConstellations = Constellation.entries.filter { season == null || it.season == season }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ 戻る") }
            Text("星座マップ", style = MaterialTheme.typography.headlineSmall)
        }
        Text("季節は北半球での見ごろの目安です。")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(selected = season == null, onClick = { season = null }, label = { Text("すべて") })
            }
            items(SkySeason.entries.filter { group -> Constellation.entries.any { it.season == group } }) { group ->
                FilterChip(
                    selected = season == group,
                    onClick = {
                        season = group
                        if (constellation.season != group) {
                            constellation = Constellation.entries.first { it.season == group }
                        }
                    },
                    label = { Text(group.label) }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            visibleConstellations.forEach { option ->
                FilterChip(
                    selected = constellation == option,
                    onClick = { constellation = option },
                    label = { Text(option.label) }
                )
            }
        }
        StarMapPortrait(constellation, showLines, showNames)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = showLines, onClick = { showLines = !showLines }, label = { Text("星座線") })
            FilterChip(selected = showNames, onClick = { showNames = !showNames }, label = { Text("星の名前") })
        }
        Text(
            "主な星の並びを示した模式図です。見える方角や高さは日時と地域によって変わります。",
            style = MaterialTheme.typography.bodySmall
        )
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(constellation.label, style = MaterialTheme.typography.titleLarge)
                Text(constellation.description)
                Text("主な恒星", style = MaterialTheme.typography.titleSmall)
                Text(constellation.stars.joinToString("、") { it.name })
            }
        }
    }
}

@Composable
private fun StarMapPortrait(constellation: Constellation, showLines: Boolean, showNames: Boolean) {
    val owner = LocalLifecycleOwner.current
    val scene = remember { ConstellationScene(starMapSceneSize) }
    var seconds by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val elapsedBeforeResume = seconds
            val firstFrame = withFrameNanos { it }
            var renderedFrame = firstFrame
            while (true) {
                withFrameNanos { frame ->
                    if (frame - renderedFrame >= STAR_MAP_FRAME_NANOS) {
                        seconds = elapsedBeforeResume + (frame - firstFrame) / 1_000_000_000.0
                        renderedFrame = frame
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.widthIn(max = 500.dp)
                .fillMaxWidth()
                .aspectRatio(starMapSceneSize.width.toFloat() / starMapSceneSize.height)
                .clip(MaterialTheme.shapes.medium)
                .semantics { contentDescription = "${constellation.label}の模式図" }
        ) {
            drawImage(
                scene.render(constellation, seconds, showLines, showNames).asImageBitmap(),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.None
            )
        }
    }
}
