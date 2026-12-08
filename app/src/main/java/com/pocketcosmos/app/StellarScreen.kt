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
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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

private val stellarPortraitSize = SceneSize(288, 216)
private const val STELLAR_FRAME_NANOS = 33_000_000L
private val stellarSpeeds = listOf(.25f to "0.25倍", .5f to "0.5倍", 1f to "1倍", 2f to "2倍")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StellarScreen(
    objectType: StellarObject,
    onSelect: (StellarObject) -> Unit,
    onBack: () -> Unit
) {
    var paused by rememberSaveable { mutableStateOf(false) }
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ 戻る") }
            Text("恒星とコンパクト天体", style = MaterialTheme.typography.titleLarge)
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StellarObject.entries.forEach { subject ->
                FilterChip(
                    selected = subject == objectType,
                    onClick = { onSelect(subject) },
                    label = { Text(subject.label) }
                )
            }
        }

        StellarPortrait(objectType, paused, speed)
        Text(
            "色・縮尺・時間を観賞用に調整した模式図です。",
            style = MaterialTheme.typography.bodySmall
        )
        Button(onClick = { paused = !paused }) {
            Text(if (paused) "再開" else "一時停止")
        }
        Text("アニメーション速度", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stellarSpeeds.forEach { (multiplier, label) ->
                FilterChip(
                    selected = speed == multiplier,
                    onClick = { speed = multiplier },
                    label = { Text(label) }
                )
            }
        }

        StellarFacts(objectType)
    }
}

@Composable
private fun StellarFacts(objectType: StellarObject) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(objectType.label, style = MaterialTheme.typography.titleLarge)
            Text(objectType.description)
            Text("代表例と物理データ", style = MaterialTheme.typography.titleSmall)
            Text(objectType.example, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                StellarMetric("質量", objectType.mass, Modifier.weight(1f))
                StellarMetric("半径", objectType.radius, Modifier.weight(1f))
            }
            StellarMetric("温度", objectType.temperature, Modifier.fillMaxWidth())
            if (objectType.detail.isNotBlank()) {
                Text(
                    objectType.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StellarMetric(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StellarPortrait(objectType: StellarObject, paused: Boolean, speed: Float) {
    val owner = LocalLifecycleOwner.current
    val scene = remember { StellarScene(stellarPortraitSize) }
    var visualSeconds by rememberSaveable(objectType) { mutableDoubleStateOf(0.0) }
    val speedNow by rememberUpdatedState(speed)

    LaunchedEffect(owner, objectType, paused) {
        if (paused) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previousFrame = withFrameNanos { it }
            var presentedFrame = previousFrame
            var elapsed = visualSeconds
            while (true) {
                withFrameNanos { frame ->
                    elapsed += (frame - previousFrame) / 1_000_000_000.0 * speedNow
                    previousFrame = frame
                    if (frame - presentedFrame >= STELLAR_FRAME_NANOS) {
                        visualSeconds = elapsed
                        presentedFrame = frame
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.widthIn(max = 500.dp)
                .fillMaxWidth()
                .aspectRatio(stellarPortraitSize.width.toFloat() / stellarPortraitSize.height)
                .clip(MaterialTheme.shapes.medium)
                .semantics { contentDescription = "${objectType.label}の模式図" }
        ) {
            drawImage(
                scene.render(objectType, visualSeconds).asImageBitmap(),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.None
            )
        }
    }
}
