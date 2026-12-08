package com.pocketcosmos.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln1p
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val MAP_WIDTH = 96
private const val MAP_HEIGHT = 48
private const val TAU = PI * 2

/** Draws rotating, lit surface maps at the same virtual resolution as the orbital scene. */
internal class FocusScene(val size: SceneSize, starDensity: Float = 1f) {
    private val raster = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
    private val background = starField(starDensity)
    private val canvas = Canvas(raster)
    private val paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
    }
    private val surfaceMaps = mutableMapOf<String, IntArray>()
    private var surface = GlobeSurface(1)

    fun render(body: CelestialBody, elapsedSeconds: Double, zoom: Float = 1f): Bitmap {
        val seconds = if (elapsedSeconds.isFinite()) elapsedSeconds else 0.0
        val scale = if (zoom.isFinite()) zoom.coerceIn(.65f, 2.5f) else 1f
        val moons = CelestialCatalog.moonsOf(body)
        val hasRings = body.planet == Planet.SATURN
        val centerX = size.width / 2
        val centerY = (size.height * .51).roundToInt()
        val shortSide = minOf(size.width, size.height)
        val relativeRadius = when {
            hasRings -> .22
            moons.isNotEmpty() -> .26
            else -> .33
        }
        val radius = (shortSide * relativeRadius * scale).roundToInt().coerceAtLeast(3)
        val moonsOnScreen = satellites(moons, seconds, centerX, centerY, scale, shortSide, relativeRadius)

        canvas.drawBitmap(background, 0f, 0f, null)
        moonsOnScreen.forEach(::drawOrbit)
        moonsOnScreen.filter { it.behind }.forEach(::drawSatellite)
        if (body.id == "sun") drawSolarGlow(centerX, centerY, radius)
        if (hasRings) drawRings(centerX, centerY, radius, nearSide = false)

        val detailRadius = radius.coerceAtMost(56)
        if (surface.radius != detailRadius) surface = GlobeSurface(detailRadius)
        val rotation = 8.0 + ln1p(body.rotationDays) * 3.7
        val direction = if (body.retrogradeRotation) -1 else 1
        val offset = (seconds.mod(rotation) / rotation * MAP_WIDTH * direction).roundToInt()
        val bitmap = surface.render(surfaceMaps.getOrPut(body.id) { texture(body) }, offset, body.id == "sun")
        val verticalRadius = when (body.id) {
            "phobos" -> (radius * .73).roundToInt()
            "deimos" -> (radius * .83).roundToInt()
            else -> radius
        }
        canvas.drawBitmap(
            bitmap, null,
            Rect(centerX - radius, centerY - verticalRadius, centerX + radius + 1, centerY + verticalRadius + 1),
            paint
        )

        if (hasRings) drawRings(centerX, centerY, radius, nearSide = true)
        moonsOnScreen.filterNot { it.behind }.forEach(::drawSatellite)
        return raster
    }

    private data class Satellite(
        val body: CelestialBody,
        val centerX: Int,
        val centerY: Int,
        val orbitX: Double,
        val orbitY: Double,
        val x: Int,
        val y: Int,
        val radius: Int,
        val behind: Boolean
    )

    private fun satellites(
        moons: List<CelestialBody>,
        seconds: Double,
        centerX: Int,
        centerY: Int,
        scale: Float,
        shortSide: Int,
        globeRadiusRatio: Double
    ): List<Satellite> = moons.mapIndexed { index, moon ->
        val ringIndex = if (moons.size == 1) .47 else index / (moons.size - 1.0)
        val horizontalMin = shortSide * globeRadiusRatio * 1.46
        val horizontalMax = maxOf(horizontalMin * 1.17, size.width * .43)
        val horizontal = horizontalMin + (horizontalMax - horizontalMin) * ringIndex
        val orbitX = horizontal * scale
        val orbitY = minOf(size.height * (.16 + .18 * ringIndex), horizontal * .52) * scale
        val period = 8.0 + ln1p(moon.orbitDays) * 8.0
        val turn = seconds.mod(period) / period * if (moon.retrogradeOrbit) -1 else 1
        val angle = TAU * (turn + .11 + .23 * index)
        val radius = (shortSide * if (moon.id == "deimos" || moon.id == "phobos") .023 else .038)
            .roundToInt().coerceIn(2, 7)
        Satellite(
            moon, centerX, centerY, orbitX, orbitY,
            centerX + (cos(angle) * orbitX).roundToInt(),
            centerY + (sin(angle) * orbitY).roundToInt(),
            radius, sin(angle) < 0
        )
    }

    private fun drawOrbit(moon: Satellite) {
        paint.color = 0xFF343752.toInt()
        val points = (moon.orbitX * 1.2).roundToInt().coerceIn(28, 136)
        repeat(points) { i ->
            val angle = TAU * i / points
            val x = moon.centerX + (cos(angle) * moon.orbitX).roundToInt()
            val y = moon.centerY + (sin(angle) * moon.orbitY).roundToInt()
            canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
        }
    }

    private fun drawSatellite(moon: Satellite) {
        val radius = moon.radius
        paint.color = opaque(shade(moon.body.color, 11))
        canvas.drawCircle(moon.x.toFloat(), moon.y.toFloat(), radius.toFloat(), paint)
        paint.color = opaque(moon.body.color)
        canvas.drawCircle(moon.x - radius * .18f, moon.y - radius * .22f, radius * .76f, paint)
        paint.color = opaque(blend(moon.body.color, 0xF6E7D4, .52))
        canvas.drawRect(moon.x - 1f, moon.y - 2f, moon.x + 1f, moon.y - 1f, paint)
    }

    private fun drawRings(x: Int, y: Int, radius: Int, nearSide: Boolean) {
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        canvas.rotate(-13f)
        paint.style = Paint.Style.STROKE
        val ringColors = if (nearSide) FRONT_RINGS else BACK_RINGS
        ringColors.forEachIndexed { i, color ->
            val rx = radius * (1.28f + i * .10f)
            val ry = rx * .32f
            paint.color = opaque(color)
            paint.strokeWidth = (radius * if (i == 4) .035f else .068f).coerceAtLeast(1f)
            canvas.drawArc(-rx, -ry, rx, ry, if (nearSide) 0f else 180f, 180f, false, paint)
        }
        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    private fun drawSolarGlow(x: Int, y: Int, radius: Int) {
        for (index in SOLAR_GLOW.indices) {
            paint.color = opaque(SOLAR_GLOW[index])
            canvas.drawCircle(x.toFloat(), y.toFloat(), radius * (1.46f - index * .1f), paint)
        }
    }

    private fun starField(starDensity: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val field = Canvas(bitmap)
        field.drawColor(0xFF080C21.toInt())
        val dot = Paint()
        val random = Random(238)
        repeat(size.width * size.height / 22) { i ->
            val x = random.nextInt(size.width)
            val y = ((.64 - .29 * x / size.width + (random.nextDouble() - random.nextDouble()) * .65) *
                size.height).roundToInt()
            dot.color = opaque(NEBULA[i % NEBULA.size])
            field.drawRect(x.toFloat(), y.toFloat(), x + 2f, y + 1f, dot)
        }
        val starCount = (size.width * size.height / 220f * starDensity).roundToInt().coerceAtLeast(0)
        repeat(starCount) { i ->
            val x = random.nextInt(size.width).toFloat()
            val y = random.nextInt(size.height).toFloat()
            if (i % 29 == 0) {
                dot.color = 0xFF788AB2.toInt()
                field.drawRect(x - 1f, y, x + 2f, y + 1f, dot)
                field.drawRect(x, y - 1f, x + 1f, y + 2f, dot)
            }
            dot.color = opaque(STARS[i % STARS.size])
            field.drawRect(x, y, x + 1f, y + 1f, dot)
        }
        return bitmap
    }

    private class GlobeSurface(val radius: Int) {
        private val edge = radius * 2 + 1
        private val pixels = IntArray(edge * edge)
        private val longitudes = IntArray(pixels.size)
        private val latitudes = IntArray(pixels.size)
        private val light = IntArray(pixels.size)
        private val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)

        init {
            for (py in -radius..radius) {
                val y = py.toDouble() / radius
                val latitude = ((asin(y) / PI + .5) * (MAP_HEIGHT - 1)).roundToInt()
                for (px in -radius..radius) {
                    val x = px.toDouble() / radius
                    val distance = x * x + y * y
                    if (distance > 1.0) continue
                    val z = sqrt((1 - distance).coerceAtLeast(0.0))
                    val index = (py + radius) * edge + px + radius
                    longitudes[index] = ((atan2(x, z) / TAU + .5) * MAP_WIDTH).roundToInt()
                    latitudes[index] = latitude * MAP_WIDTH
                    val sunward = ((-.44 * x - .48 * y + .76 * z) * 1.18).coerceIn(0.0, 1.0)
                    light[index] = 5 + (sunward * 13).roundToInt()
                }
            }
        }

        fun render(texture: IntArray, rotationOffset: Int, luminous: Boolean): Bitmap {
            for (index in pixels.indices) {
                if (light[index] == 0) continue
                val texel = latitudes[index] + (longitudes[index] + rotationOffset).mod(MAP_WIDTH)
                val brightness = if (luminous) 12 + light[index] / 3 else light[index]
                pixels[index] = opaque(shade(texture[texel], brightness))
            }
            bitmap.setPixels(pixels, 0, edge, 0, 0, edge, edge)
            return bitmap
        }
    }

    companion object {
        private val FRONT_RINGS = intArrayOf(0xA87654, 0xD7A778, 0xFFE4AB, 0xD6AA77, 0x5C4353, 0xC5A279, 0xE4CC9A, 0x957A70)
        private val BACK_RINGS = intArrayOf(0x705557, 0xA17B66, 0xC9A77F, 0xA78368, 0x463848, 0x907765, 0xAE9680, 0x6A5961)
        private val SOLAR_GLOW = intArrayOf(0x20182E, 0x342139, 0x633143, 0xA74C3D, 0xED7839)
        private val NEBULA = intArrayOf(0x181B3B, 0x1C2047, 0x29244B, 0x202141)
        private val STARS = intArrayOf(0x4C567B, 0x5F729C, 0x9CA8C9, 0xD4C3BA, 0xB1DAE8)

        private data class Crater(val x: Double, val y: Double, val radius: Double)

        private fun texture(body: CelestialBody): IntArray {
            val random = Random(body.id.hashCode())
            val craters = List(if (body.id == "callisto") 29 else 14) {
                Crater(random.nextDouble(), .11 + random.nextDouble() * .78, .019 + random.nextDouble() * .067)
            }
            return IntArray(MAP_WIDTH * MAP_HEIGHT) { pixel ->
                val x = pixel % MAP_WIDTH
                val y = pixel / MAP_WIDTH
                val u = x.toDouble() / MAP_WIDTH
                val v = y.toDouble() / (MAP_HEIGHT - 1)
                val waviness = sin(TAU * u * 3 + v * 12) * .018 + cos(TAU * u) * .02
                val grain = ((random.nextInt(7) - 3) * .025)
                val color = when (body.id) {
                    "sun" -> blend(body.color, body.accentColor, .53 + .42 * sin(u * TAU * 5 + v * 18 + 3 * sin(v * 12)))
                    "earth" -> earth(u, v, waviness)
                    "venus", "titan" -> blend(body.color, body.accentColor, .37 + .31 * sin((v + waviness) * 41))
                    "jupiter" -> jupiter(body, u, v, waviness)
                    "saturn" -> blend(body.color, body.accentColor, .15 + .43 * abs(sin((v + waviness / 2) * 38)))
                    "uranus" -> blend(body.color, body.accentColor, .37 + .22 * sin((v + waviness) * 22))
                    "neptune" -> blend(body.color, body.accentColor, .28 + .33 * sin((v + waviness) * 28))
                    "io" -> blend(body.color, body.accentColor, abs(sin(TAU * u * 4 + v * 12) * cos(v * 23)) * .8)
                    "europa", "enceladus" ->
                        blend(body.color, body.accentColor, if (abs(sin(TAU * u * 2 + (v + waviness) * 15)) < .12) .77 else .05)
                    else -> rock(body, u, v, waviness, craters)
                }
                blend(color, if (grain > 0) 0xFFFFFF else 0x382B42, abs(grain))
            }
        }

        private fun jupiter(body: CelestialBody, u: Double, v: Double, wave: Double): Int {
            val spotX = wrappedDistance(u, .59) / .075
            val spotY = (v - .63) / .043
            val storm = spotX * spotX + spotY * spotY
            return when {
                storm < .58 -> 0x9B493D
                storm < 1 -> 0xBC6651
                else -> blend(body.color, body.accentColor, .11 + .68 * abs(sin((v + wave) * 35)))
            }
        }

        private fun earth(u: Double, v: Double, wave: Double): Int = when {
            v < .09 + wave || v > .91 + wave -> 0xD0EDF0
            abs(sin(TAU * u * 2 + (v + wave) * 22)) < .065 -> 0xC1DCE3
            CONTINENTS.any { inside(u, v, it) } -> blend(0x53936A, 0xADAA63, .3 + .27 * sin(v * 44))
            else -> blend(0x254B9C, 0x4894D2, .34 + .19 * sin(TAU * u + (v + wave) * 13))
        }

        private fun inside(u: Double, v: Double, vertices: DoubleArray): Boolean {
            var inside = false
            var previous = vertices.size - 2
            for (current in vertices.indices step 2) {
                val a = vertices[current + 1]
                val b = vertices[previous + 1]
                if ((a > v) != (b > v)) {
                    val edgeX = vertices[current] + (vertices[previous] - vertices[current]) * (v - a) / (b - a)
                    if (u < edgeX) inside = !inside
                }
                previous = current
            }
            return inside
        }

        private fun rock(
            body: CelestialBody,
            u: Double,
            v: Double,
            wave: Double,
            craters: List<Crater>
        ): Int {
            if (body.id == "mars" && (v < .12 + wave || v > .88 + wave)) return 0xDDA9A1
            val variation = .21 + .19 * sin(TAU * u * 2 + 25 * (v + wave))
            var color = blend(body.color, body.accentColor, variation)
            for (crater in craters) {
                val x = wrappedDistance(u, crater.x) * 1.7
                val y = v - crater.y
                val distance = x * x + y * y
                val border = crater.radius * crater.radius
                if (distance < border) {
                    color = blend(color, body.accentColor, if (distance < border * .66) .72 else .3)
                } else if (distance < border * 1.24) {
                    color = blend(color, 0xE4DDD1, .26)
                }
            }
            return color
        }

        private fun wrappedDistance(a: Double, b: Double): Double {
            val distance = abs(a - b)
            return minOf(distance, 1 - distance)
        }

        private fun blend(first: Int, second: Int, factor: Double): Int {
            val weight = (factor.coerceIn(0.0, 1.0) * 64).roundToInt()
            val other = 64 - weight
            val red = (((first shr 16) and 255) * other + ((second shr 16) and 255) * weight) shr 6
            val green = (((first shr 8) and 255) * other + ((second shr 8) and 255) * weight) shr 6
            val blue = ((first and 255) * other + (second and 255) * weight) shr 6
            return (red shl 16) or (green shl 8) or blue
        }

        private fun shade(color: Int, level: Int): Int {
            val red = ((((color shr 16) and 255) * level) shr 4).coerceAtMost(255)
            val green = ((((color shr 8) and 255) * level) shr 4).coerceAtMost(255)
            val blue = (((color and 255) * level) shr 4).coerceAtMost(255)
            return (red shl 16) or (green shl 8) or blue
        }

        private fun opaque(color: Int) = color or 0xFF000000.toInt()

        // Stylized outlines plotted on the surface map for the globe artwork.
        private val CONTINENTS = arrayOf(
            doubleArrayOf(.05, .24, .17, .17, .34, .20, .38, .29, .31, .35, .26, .38, .25, .47, .23, .42, .15, .37, .12, .29),
            doubleArrayOf(.29, .44, .37, .47, .40, .57, .36, .64, .34, .76, .29, .81, .26, .71, .27, .66, .23, .53, .25, .46),
            doubleArrayOf(.44, .35, .53, .34, .61, .40, .60, .52, .56, .69, .50, .66, .48, .58, .42, .52, .42, .42),
            doubleArrayOf(.43, .30, .45, .24, .49, .19, .65, .18, .72, .17, .88, .19, .96, .27, .93, .33, .87, .36, .80, .37,
                .77, .43, .72, .45, .65, .51, .60, .44, .57, .40, .52, .37, .54, .32, .46, .35),
            doubleArrayOf(.79, .60, .87, .58, .92, .62, .93, .69, .86, .72, .81, .68),
            doubleArrayOf(.31, .11, .39, .09, .43, .14, .40, .23, .36, .25, .35, .20)
        )
    }
}
