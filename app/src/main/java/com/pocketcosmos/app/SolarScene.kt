package com.pocketcosmos.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.random.Random

internal class SolarScene(
    val size: SceneSize,
    private val widget: Boolean = false,
    private val orbit: Orbit = CircularOrbit,
    starDensity: Float = 1f,
    showPlanets: Boolean = true
) {
    private val centerX = size.width * if (widget) .61 else .5
    private val centerY = size.height * if (widget) .55 else .5
    private val outerX = size.width * if (widget) .34 else .44
    private val outerY = minOf(size.height * .38, size.height - centerY - 6.0)
    private val paint = Paint()
    private val background = bitmap()
    private val planets = if (showPlanets) Planet.entries else emptyList()
    private val layers = planets.associateWith(::sprite)
    private val sun = sprite(null)
    private val raster = bitmap()
    private val rasterCanvas = Canvas(raster)
    private val eventLayer by lazy { CosmicEventLayer(size, widget = widget) }

    init {
        val canvas = Canvas(background)
        canvas.drawColor(0xFF090B21.toInt())
        val random = Random(1628)
        val nebula = intArrayOf(0x141330, 0x1B1940, 0x211D4D, 0x28204C, 0x171632)
        repeat(850) { i ->
            val x = random.nextInt(size.width)
            val y = (size.height * .72 - x * size.height * .0016 +
                (random.nextDouble() - random.nextDouble()) * size.height * .65).toInt()
            dot(canvas, x, y, nebula[i % nebula.size], if (i % 7 == 0) 3 else 2)
        }
        val stars = intArrayOf(0x3C4677, 0x6476A7, 0xAFB9E0, 0xE9D4AF)
        repeat((size.width * size.height / 220 * starDensity).roundToInt()) { i ->
            val x = random.nextInt(size.width)
            val y = random.nextInt(size.height)
            dot(canvas, x, y, stars[i % stars.size])
            if (i % 27 == 0) {
                dot(canvas, x - 1, y, 0x6375AD, 3)
                dot(canvas, x, y - 1, 0x6375AD, 1, 3)
                dot(canvas, x, y, 0xFFFFFF)
            }
        }
        planets.forEach { planet ->
            val dots = 24 + planet.ordinal * 18
            repeat(dots) { i ->
                val (x, y) = position(planet, 2 * PI * i / dots)
                dot(canvas, x, y, if (i % 4 == 0) 0x3F4C77 else 0x283353)
            }
        }
    }

    private fun position(planet: Planet, phase: Double): Pair<Int, Int> {
        val fraction = (planet.ordinal + 2.2) / 9.2
        val point = orbit.position(phase)
        return (centerX + point.x * outerX * fraction).roundToInt() to
            (centerY + point.y * outerY * fraction).roundToInt()
    }

    fun hit(x: Float, y: Float, time: OrbitTime): Planet? =
        planets.map { planet ->
            val (px, py) = position(planet, time.angleFor(planet))
            val dx = px - x
            val dy = py - y
            planet to (dx * dx + dy * dy)
        }.filter { (planet, distance) ->
            val radius = planet.radius + 6
            distance <= radius * radius
        }.minByOrNull { it.second }?.first

    fun positions(time: OrbitTime): List<Pair<Int, Int>> =
        planets.map { position(it, time.angleFor(it)) }

    fun render(
        positions: List<Pair<Int, Int>>,
        selected: Planet? = null,
        event: CosmicEventFrame? = null
    ): Bitmap {
        rasterCanvas.drawBitmap(background, 0f, 0f, null)
        if (event != null) eventLayer.draw(rasterCanvas, event)
        rasterCanvas.drawBitmap(
            sun, (centerX.roundToInt() - sun.width / 2).toFloat(),
            (centerY.roundToInt() - sun.height / 2).toFloat(), null
        )
        planets.forEach { planet ->
            val (x, y) = positions[planet.ordinal]
            val layer = layers.getValue(planet)
            rasterCanvas.drawBitmap(layer, (x - layer.width / 2).toFloat(), (y - layer.height / 2).toFloat(), null)
            if (planet == selected) {
                val d = planet.radius + 4
                for (sign in -1..1 step 2) {
                    for (side in -1..1 step 2) {
                        dot(rasterCanvas, x + sign * d, y + side * d, 0xB7F8EE)
                        dot(rasterCanvas, x + sign * (d - 1), y + side * d, 0xB7F8EE)
                        dot(rasterCanvas, x + sign * d, y + side * (d - 1), 0xB7F8EE)
                    }
                }
            }
        }
        return raster
    }

    private fun bitmap() = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)

    private fun sprite(planet: Planet?): Bitmap {
        val radius = planet?.radius ?: if (widget) 8 else 12
        val extent = when (planet) {
            null -> radius + 6
            Planet.SATURN -> radius + 5
            else -> radius
        }
        val image = Bitmap.createBitmap(extent * 2 + 1, extent * 2 + 1, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.translate(extent.toFloat(), extent.toFloat())
        for (y in -extent..extent) {
            for (x in -extent..extent) {
                val distance = x * x + y * y
                val ringY = y + x * .29
                val ringDistance = x * x + ringY * ringY * 9
                val ring = planet == Planet.SATURN && ringDistance in 60.0..121.0
                when {
                    ring && (distance > radius * radius || ringY > .75) ->
                        dot(canvas, x, y, if (ringDistance < 100) 0xD9AA72 else 0xF2D8A0)
                    distance <= radius * radius -> {
                        val base = when (planet) {
                            null -> if ((x * 11 + y * 7).mod(17) < 4) 0xFFB247 else 0xFFD769
                            Planet.EARTH -> if ((x in -3..0 && y in -3..1 && (x - y).mod(4) != 0) ||
                                (x >= 1 && y in 0..2 && x + y < 5)) 0x75CB7A else planet.color
                            Planet.JUPITER -> when {
                                x in 1..3 && y == 2 -> 0xB85D51
                                y.mod(5) < 2 -> 0xC58870
                                else -> 0xF5CEAA
                            }
                            else -> planet.color
                        }
                        val light = when {
                            x + y < -radius / 2 -> 1.13
                            x + y > radius -> if (planet == null) .86 else .55
                            x + y > radius / 3 -> if (planet == null) .93 else .77
                            else -> 1.0
                        }
                        dot(canvas, x, y, shade(base, light))
                    }
                    planet == null && distance <= extent * extent -> {
                        val glow = when {
                            distance <= (radius + 1) * (radius + 1) -> 0xA95028
                            distance <= (radius + 3) * (radius + 3) -> 0x4F2939
                            else -> 0x241932
                        }
                        if ((x + y).mod(2) == 0 || distance < (radius + 3) * (radius + 3)) {
                            dot(canvas, x, y, glow)
                        }
                    }
                }
            }
        }
        return image
    }

    private fun shade(color: Int, multiplier: Double): Int {
        val red = (((color shr 16) and 255) * multiplier).toInt().coerceAtMost(255)
        val green = (((color shr 8) and 255) * multiplier).toInt().coerceAtMost(255)
        val blue = ((color and 255) * multiplier).toInt().coerceAtMost(255)
        return (red shl 16) or (green shl 8) or blue
    }

    private fun dot(canvas: Canvas, x: Int, y: Int, color: Int, width: Int = 1, height: Int = 1) {
        paint.color = color or 0xFF000000.toInt()
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat(), paint)
    }
}
