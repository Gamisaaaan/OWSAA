package com.pocketcosmos.app

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class EventFrequency(val label: String, internal val chance: Int) {
    OFF("OFF", 0),
    LOW("少なめ", 12),
    NORMAL("普通", 35),
    HIGH("多め", 72)
}

internal enum class CosmicEventKind(val label: String, val durationMillis: Long) {
    SHOOTING_STAR("流れ星", 5_000L),
    COMET("彗星", 15_000L),
    SOLAR_FLARE("太陽フレア", 9_000L),
    METEOR_SHOWER("流星群", 12_000L),
    SPACE_DUST("宇宙塵", 20_000L),
    AURORA("オーロラ風", 18_000L)
}

internal data class CosmicEventFrame(
    val kind: CosmicEventKind,
    val seed: Long,
    val progress: Float
)

private const val EVENT_SLOT_MS = 2 * 60 * 1_000L
private const val ANIMATION_CYCLE_MS = 40_000L
private const val EVENT_SEED = 0x5020C05L
private const val SALT_STEP = -7046029254386353131L

internal fun cosmicEventAt(
    wallMillis: Long,
    frequency: EventFrequency,
    animated: Boolean
): CosmicEventFrame? {
    if (frequency == EventFrequency.OFF) return null
    val slot = Math.floorDiv(wallMillis, EVENT_SLOT_MS)
    val seed = mix(slot + EVENT_SEED)
    // Thresholds on the same draw preserve both the kind and seed at higher frequencies.
    if ((seed ushr 1) % 100 >= frequency.chance) return null
    val kinds = CosmicEventKind.entries
    val kind = kinds[((mix(seed) ushr 1) % kinds.size).toInt()]
    val progress = if (animated) {
        // An eligible slot alternates short animations with an ambient interval.
        val elapsed = Math.floorMod(wallMillis, EVENT_SLOT_MS) % ANIMATION_CYCLE_MS
        if (elapsed >= kind.durationMillis) return null
        elapsed.toFloat() / kind.durationMillis
    } else {
        // A widget receives one visible snapshot for the slot, regardless of when it refreshes.
        .34f + fraction(seed, 1) * .32f
    }
    return CosmicEventFrame(kind, seed, progress)
}

private fun mix(input: Long): Long {
    var value = input
    value = (value xor (value ushr 30)) * -4658895280553007687L
    value = (value xor (value ushr 27)) * -7723592293110705685L
    return value xor (value ushr 31)
}

private fun fraction(seed: Long, index: Int): Float =
    (mix(seed + SALT_STEP * index) ushr 40).toFloat() / 16_777_216f

internal class CosmicEventLayer(val size: SceneSize, private val widget: Boolean = false) {
    private val paint = Paint()
    private val width = size.width.toFloat()
    private val height = size.height.toFloat()
    private val sunX = width * if (widget) .61f else .5f
    private val sunY = height * if (widget) .55f else .5f
    private val sunRadius = if (widget) 8f else 12f

    fun draw(canvas: Canvas, frame: CosmicEventFrame) {
        val fade = (frame.progress * 5f).coerceIn(0f, 1f) *
            ((1f - frame.progress) * 5f).coerceIn(0f, 1f)
        if (fade <= 0f) return
        when (frame.kind) {
            CosmicEventKind.SHOOTING_STAR -> shootingStar(canvas, frame, fade)
            CosmicEventKind.COMET -> comet(canvas, frame, fade)
            CosmicEventKind.SOLAR_FLARE -> solarFlare(canvas, frame, fade)
            CosmicEventKind.METEOR_SHOWER -> meteorShower(canvas, frame, fade)
            CosmicEventKind.SPACE_DUST -> spaceDust(canvas, frame, fade)
            CosmicEventKind.AURORA -> aurora(canvas, frame, fade)
        }
    }

    private fun shootingStar(canvas: Canvas, frame: CosmicEventFrame, fade: Float) {
        val direction = if (fraction(frame.seed, 2) < .5f) 1 else -1
        val crossing = .04f + frame.progress * .92f
        val x = width * if (direction > 0) crossing else 1f - crossing
        val y = height * (.12f + fraction(frame.seed, 3) * .21f + frame.progress * .23f)
        for (step in 20 downTo 1) {
            val brightness = (20 - step) / 20f * fade
            pixel(canvas, x - step * 2f * direction, y - step * .62f, 0x8FBAFF, brightness, 2)
        }
        pixel(canvas, x, y, 0xF2FAFF, fade, 2, 2)
    }

    private fun comet(canvas: Canvas, frame: CosmicEventFrame, fade: Float) {
        val direction = if (fraction(frame.seed, 2) < .5f) 1 else -1
        val crossing = .08f + frame.progress * .84f
        val x = width * if (direction > 0) crossing else 1f - crossing
        val y = height * (.31f + fraction(frame.seed, 3) * .19f - frame.progress * .12f)
        for (step in 24 downTo 1) {
            val tailX = x - step * 2f * direction
            val tailY = y + step * .36f
            val brightness = (25 - step) / 25f * fade
            pixel(canvas, tailX, tailY, 0x83E9FA, brightness, 2)
            if (step % 2 == 0) {
                pixel(canvas, tailX, tailY + 1f + step * .25f, 0x716BE3, brightness * .65f)
                pixel(canvas, tailX - direction, tailY - step * .16f, 0x80B0FA, brightness * .53f)
            }
        }
        pixel(canvas, x - 1f, y - 1f, 0x8AD8FF, fade * .64f, 5, 5)
        pixel(canvas, x, y, 0xEDF9FF, fade, 3, 3)
    }

    private fun solarFlare(canvas: Canvas, frame: CosmicEventFrame, fade: Float) {
        val direction = fraction(frame.seed, 2) * (2 * PI).toFloat()
        val pulse = sin(PI * frame.progress).toFloat()
        for (flare in 0..1) {
            val center = direction + flare * 2.1f
            for (step in -9..9) {
                val spread = step / 9f
                val angle = center + spread * .65f
                val arc = (1f - spread * spread) * (flare + 2f) / 3f
                val radius = sunRadius + 5f + arc * pulse * 14f
                val dotX = sunX + cos(angle) * radius
                val dotY = sunY + sin(angle) * radius
                pixel(canvas, dotX, dotY, 0xFF7359, fade * (.29f + arc * .44f), 2, 2)
                pixel(canvas, dotX + cos(angle) * 2f, dotY + sin(angle) * 2f, 0xFFD294, fade * arc)
            }
        }
    }

    private fun meteorShower(canvas: Canvas, frame: CosmicEventFrame, fade: Float) {
        for (index in 0..7) {
            val seedIndex = 4 + index * 3
            val phase = (frame.progress * 1.8f + fraction(frame.seed, seedIndex)) % 1f
            val x = width * (fraction(frame.seed, seedIndex + 1) - .14f + phase * .38f)
            val y = height * (fraction(frame.seed, seedIndex + 2) * .58f - .12f + phase * .4f)
            val glow = fade * (1f - (phase * 2f - 1f) * (phase * 2f - 1f))
            for (step in 8 downTo 1) {
                pixel(canvas, x - step * 1.7f, y - step * .75f, 0xA99EEF, glow * (9 - step) / 12f)
            }
            pixel(canvas, x, y, 0xDDE8FF, glow * .84f, 2)
        }
    }

    private fun spaceDust(canvas: Canvas, frame: CosmicEventFrame, fade: Float) {
        for (index in 0..57) {
            val seedIndex = 4 + index * 3
            val wave = fraction(frame.seed, seedIndex)
            val crossing = (wave + frame.progress * (.05f + index % 3 * .032f)) % 1f
            val band = .50f + sin(crossing * 5f) * .15f
            val y = height * (band + (fraction(frame.seed, seedIndex + 1) - .5f) * .55f)
            val glow = (.26f + fraction(frame.seed, seedIndex + 2) * .25f) * fade
            val color = if (index % 3 == 0) 0xB58CF0 else 0x69A9CF
            pixel(canvas, width * crossing, y, color, glow, if (index % 9 == 0) 2 else 1)
        }
    }

    private fun aurora(canvas: Canvas, frame: CosmicEventFrame, fade: Float) {
        val shift = frame.progress * 4f + fraction(frame.seed, 2) * 6f
        for (x in 4 until size.width - 4 step 2) {
            val fraction = x / width
            val y = height * (.74f + sin(fraction * 8f + shift) * .085f)
            val waves = (.52f + sin(fraction * 19f - shift) * .29f) * fade
            pixel(canvas, x.toFloat(), y - 2f, 0x5184B8, waves * .58f, 2, 4)
            pixel(canvas, x.toFloat(), y, 0x72D9BF, waves * .78f, 2, 2)
            pixel(canvas, x.toFloat(), y + 5f, 0xA475C8, waves * .46f, 2, 2)
        }
    }

    private fun pixel(
        canvas: Canvas,
        x: Float,
        y: Float,
        rgb: Int,
        glow: Float,
        pixelWidth: Int = 1,
        pixelHeight: Int = 1
    ) {
        val opacity = (glow * 255f).roundToInt().coerceIn(0, 255)
        if (opacity == 0) return
        val left = x.roundToInt().toFloat()
        val top = y.roundToInt().toFloat()
        paint.color = (opacity shl 24) or rgb
        canvas.drawRect(left, top, left + pixelWidth, top + pixelHeight, paint)
    }
}
