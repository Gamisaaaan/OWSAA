package com.pocketcosmos.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

internal const val DAY_MS = 86_400_000.0

internal enum class Planet(
    val japaneseName: String, val periodDays: Double, val diameterKm: String,
    val initialPhase: Double, val radius: Int, val color: Int, val detail: String
) {
    MERCURY("水星", 87.969, "4,879", .71, 2, 0xB4A5A4, "太陽に最も近い、クレーターの多い岩石惑星。"),
    VENUS("金星", 224.701, "12,104", .14, 3, 0xF3C16E, "厚い二酸化炭素の大気を持つ岩石惑星。"),
    EARTH("地球", 365.256, "12,742", .43, 4, 0x4D9FF5, "液体の水が表面の約7割を覆う岩石惑星。"),
    MARS("火星", 686.980, "6,779", .92, 3, 0xF77752, "酸化鉄を含む地表が赤く見える岩石惑星。"),
    JUPITER("木星", 4332.59, "139,820", .04, 7, 0xE9AD87, "太陽系最大の惑星。雲の縞と大赤斑が見える。"),
    SATURN("土星", 10759.22, "116,460", .56, 6, 0xF7D285, "氷や岩の粒子からなる明るい環を持つ巨大惑星。"),
    URANUS("天王星", 30688.5, "50,724", .63, 4, 0x8FE5DD, "自転軸が大きく傾いた氷巨大惑星。"),
    NEPTUNE("海王星", 60182.0, "49,244", .28, 4, 0x688CFF, "太陽から最も遠く、強い風が吹く氷巨大惑星。");

    val periodMillis get() = periodDays * DAY_MS
}

internal val SPEEDS = listOf(1, 1_000, 10_000, 100_000)
internal val INTERVALS = listOf(30, 60, 360)

internal data class Timeline(
    val wallMillis: Long,
    val simulatedMillis: Double = 0.0,
    val speed: Int = 10_000,
    val paused: Boolean = false
) {
    fun at(now: Long): Double =
        if (paused) simulatedMillis else simulatedMillis + (now - wallMillis).toDouble() * speed

    fun rebase(now: Long, speed: Int = this.speed, paused: Boolean = this.paused) =
        Timeline(now, at(now), speed, paused)
}

internal data class OrbitPoint(val x: Double, val y: Double)

internal interface Orbit {
    fun position(phase: Double): OrbitPoint
}

internal object CircularOrbit : Orbit {
    override fun position(phase: Double) = OrbitPoint(cos(phase), sin(phase))
}

internal fun angle(planet: Planet, simulatedMillis: Double): Double {
    val turns = (simulatedMillis % planet.periodMillis) / planet.periodMillis + planet.initialPhase
    return ((turns % 1 + 1) % 1) * 2 * PI
}

// Music compresses the range of orbital periods so the outer planets also move visibly.
private val musicPeriods = Planet.entries.map { planet ->
    val mercury = Planet.MERCURY.periodMillis
    mercury * (planet.periodMillis / mercury).pow(.22)
}

internal data class OrbitTime(val simulatedMillis: Double, val musicMillis: Double) {
    fun angleFor(planet: Planet): Double {
        val period = musicPeriods[planet.ordinal]
        val shift = (musicMillis % period) / period * 2 * PI
        return (angle(planet, simulatedMillis) + shift) % (2 * PI)
    }
}

internal data class SceneSize(val width: Int, val height: Int) {
    companion object {
        val Simulator = SceneSize(320, 208)

        fun widget(widthDp: Int, heightDp: Int): SceneSize {
            val aspect = widthDp.coerceAtLeast(1).toDouble() / heightDp.coerceAtLeast(1)
            return SceneSize(240, (240 / aspect).toInt().coerceIn(32, 240))
        }
    }
}
