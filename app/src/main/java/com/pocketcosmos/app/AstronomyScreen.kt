package com.pocketcosmos.app

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.net.URI
import java.net.URISyntaxException
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val astronomyDateFormat = DateTimeFormatter.ofPattern("uuuu年M月d日 HH:mm", Locale.JAPAN)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AstronomyScreen(
    settings: CosmosSettings,
    onRegion: (ObservationRegion) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var data by remember(context) { mutableStateOf<AstronomyData?>(null) }
    LaunchedEffect(context) {
        data = withContext(Dispatchers.IO) { AstronomyRepository.load(context) }
    }
    var time by remember { mutableStateOf(Instant.now() to ZoneId.systemDefault()) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                time = Instant.now() to ZoneId.systemDefault()
                delay(60_000)
            }
        }
    }
    val (now, zone) = time
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ 戻る") }
            Text("天文イベント", style = MaterialTheme.typography.headlineSmall)
        }
        Text("観測地域", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ObservationRegion.entries.forEach { region ->
                FilterChip(
                    selected = settings.observationRegion == region,
                    onClick = { onRegion(region) },
                    label = { Text(region.label) }
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().toggleable(
                value = settings.astronomyNotificationsEnabled,
                role = Role.Switch,
                onValueChange = onNotifications
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("天文イベントの通知", Modifier.weight(1f))
            Switch(checked = settings.astronomyNotificationsEnabled, onCheckedChange = null)
        }
        val currentData = data
        val updatedAt = currentData?.updatedAt
        when {
            currentData == null -> Text("天文データを読み込み中…")
            updatedAt == null -> Text("同梱の天文データを読み込めませんでした。")
            else -> {
                Text(
                    "同梱データの最終更新　${astronomyDateFormat.format(updatedAt.atZone(zone))}（端末時刻）",
                    style = MaterialTheme.typography.bodySmall
                )
                if (currentData.isStale(now)) {
                    Text(
                        "更新から90日以上経過しています。観測前に出典で最新情報を確認してください。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                val upcoming = currentData.upcoming(settings.observationRegion, now)
                if (upcoming.isEmpty()) {
                    Text("この地域で今後観測できるイベントは、同梱データにありません。")
                }
                upcoming.forEach { event ->
                    key(event.id) { AstronomyEventCard(event, now, zone) }
                }
            }
        }
    }
}

@Composable
private fun AstronomyEventCard(event: AstronomyEvent, now: Instant, zone: ZoneId) {
    val handler = LocalUriHandler.current
    val source = remember(event.sourceUrl) { safeAstronomySource(event.sourceUrl) }
    var sourceError by remember(event.id) { mutableStateOf(false) }
    val days = event.daysUntil(now, zone)
    val remaining = when {
        event.endDate != null && now.atZone(ZoneOffset.UTC).toLocalDate().isAfter(event.date) -> "期間中"
        days == 0L -> "今日"
        days == 1L -> "明日"
        else -> "あと${days}日"
    }

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(event.type.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(event.title, style = MaterialTheme.typography.titleLarge)
            Text("${event.dateLabel(zone)}　${remaining}", style = MaterialTheme.typography.titleSmall)
            Text(event.description, style = MaterialTheme.typography.bodyMedium)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("見える地域", style = MaterialTheme.typography.labelMedium)
                Text(event.visibility, style = MaterialTheme.typography.bodyMedium)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("観測の条件", style = MaterialTheme.typography.labelMedium)
                Text(event.conditions, style = MaterialTheme.typography.bodyMedium)
            }
            if (source == null) {
                Text("出典　${event.sourceName}", style = MaterialTheme.typography.bodySmall)
            } else {
                TextButton(onClick = {
                    sourceError = try {
                        handler.openUri(source)
                        false
                    } catch (_: ActivityNotFoundException) {
                        true
                    } catch (_: IllegalArgumentException) {
                        true
                    } catch (_: SecurityException) {
                        true
                    }
                }) {
                    Text("出典を開く　${event.sourceName}")
                }
            }
            if (sourceError) {
                Text("出典を開けませんでした。", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun safeAstronomySource(address: String): String? {
    val uri = try {
        URI(address)
    } catch (_: URISyntaxException) {
        return null
    }
    return address.takeIf {
        uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
    }
}
