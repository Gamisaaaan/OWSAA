package com.pocketcosmos.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import kotlin.math.roundToInt

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 2.5f
private const val ZOOM_STEP = .25f
private const val FOCUS_FRAME_NANOS = 33_000_000L
private val focusSize = SceneSize(288, 216)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BodyFocusScreen(
    body: CelestialBody,
    onSelect: (CelestialBody) -> Unit,
    onBack: () -> Unit
) {
    var zoom by rememberSaveable(body.id) { mutableFloatStateOf(MIN_ZOOM) }
    val parent = body.parentId?.let(CelestialCatalog::find)
    val moons = CelestialCatalog.moonsOf(body)
    BackHandler(onBack = onBack)

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ 戻る") }
            Text(body.name, style = MaterialTheme.typography.headlineMedium)
        }

        BodyPortrait(body, zoom) { scale -> zoom = (zoom * scale).coerceIn(MIN_ZOOM, MAX_ZOOM) }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { zoom = (zoom - ZOOM_STEP).coerceAtLeast(MIN_ZOOM) },
                enabled = zoom > MIN_ZOOM,
                modifier = Modifier.semantics { contentDescription = "縮小" }
            ) { Text("−") }
            Text("${(zoom * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
            OutlinedButton(
                onClick = { zoom = (zoom + ZOOM_STEP).coerceAtMost(MAX_ZOOM) },
                enabled = zoom < MAX_ZOOM,
                modifier = Modifier.semantics { contentDescription = "拡大" }
            ) { Text("+") }
        }
        Text(
            "天体の大きさと衛星の軌道は、見やすい縮尺で描いています。",
            style = MaterialTheme.typography.bodySmall
        )

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(body.description)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BodyMetric("平均直径", "${body.diameterKm} km", Modifier.weight(1f))
                    BodyMetric("質量", body.mass, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BodyMetric("公転周期", body.orbitalPeriod, Modifier.weight(1f))
                    BodyMetric("自転周期", body.rotationPeriod, Modifier.weight(1f))
                }
            }
        }

        if (body.isMoon && parent != null) {
            TextButton(onClick = { onSelect(parent) }) { Text("${parent.name}を見る") }
        }
        if (moons.isNotEmpty()) {
            Text("主な衛星", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                moons.forEach { moon ->
                    AssistChip(onClick = { onSelect(moon) }, label = { Text(moon.name) })
                }
            }
        }
    }
}

@Composable
private fun BodyMetric(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BodyPortrait(body: CelestialBody, zoom: Float, onZoomBy: (Float) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val scene = remember { FocusScene(focusSize) }
    var elapsedNanos by remember(body.id) { mutableLongStateOf(0L) }
    val transform = rememberTransformableState { scale, _, _ -> onZoomBy(scale) }

    LaunchedEffect(owner, body.id) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val elapsedBeforeResume = elapsedNanos
            var firstFrameNanos = Long.MIN_VALUE
            while (true) {
                withFrameNanos { frameNanos ->
                    if (firstFrameNanos == Long.MIN_VALUE) firstFrameNanos = frameNanos
                    val elapsed = elapsedBeforeResume + frameNanos - firstFrameNanos
                    if (elapsed - elapsedNanos >= FOCUS_FRAME_NANOS) elapsedNanos = elapsed
                }
            }
        }
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.widthIn(max = 500.dp)
                .fillMaxWidth()
                .aspectRatio(focusSize.width.toFloat() / focusSize.height)
                .clip(MaterialTheme.shapes.medium)
                .transformable(transform, canPan = { false })
                .semantics { contentDescription = "${body.name}の拡大図" }
        ) {
            drawImage(
                scene.render(body, elapsedNanos / 1_000_000_000.0, zoom).asImageBitmap(),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.None
            )
        }
    }
}
