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
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Representative examples and rounded values, rather than class boundaries.
// NASA Stars: https://science.nasa.gov/universe/stars/
// EHT image of M87*: https://www.eso.org/public/images/eso1907a/
// NASA Crab Nebula: https://science.nasa.gov/mission/hubble/science/explore-the-night-sky/hubble-messier-catalog/messier-1/
internal enum class StellarObject(
    val label: String,
    val description: String,
    val example: String,
    val mass: String,
    val radius: String,
    val temperature: String,
    val detail: String,
    val surfaceColor: Int,
    val flareColor: Int,
    val haloColor: Int,
    val sizeRatio: Double
) {
    BLACK_HOLE(
        "ブラックホール",
        "光さえ外に届かなくなる境界、事象の地平面を持つ天体。周囲のガスが降着円盤をつくると、高温になって光を放つ。",
        "M87*",
        "約65億太陽質量",
        "約190億 km（非回転を仮定）",
        "—（固体表面なし）",
        "暗い円はブラックホールの影。オレンジ色は周囲から届く光を表す。円盤の見え方は観察方向や光の曲がり方で変わる。",
        0x1B142B, 0xFFDB86, 0xCE5B32, .19
    ),
    RED_DWARF(
        "赤色矮星",
        "低温で小さな主系列星。中心で水素をヘリウムに変え、太陽より長く輝く。",
        "プロキシマ・ケンタウリ",
        "約0.12太陽質量",
        "約0.15太陽半径",
        "約3,000 K",
        "小さな赤色矮星にも、磁気活動に伴って急に明るくなるフレアが起こることがある。",
        0xB63D39, 0xFFC26B, 0xC33E38, .23
    ),
    RED_GIANT(
        "赤色巨星",
        "中心部の水素を使い切り、外層が大きく膨らんだ恒星。広がった表面は冷えて赤みを帯びる。",
        "アルデバラン",
        "約1〜数太陽質量（目安）",
        "太陽の数十倍（目安）",
        "約3,500〜5,000 K（目安）",
        "恒星がどの段階にあるかによって大きさや明るさが変わる。ここには赤色巨星の代表的な目安を示す。",
        0xDC513C, 0xFFDB8B, 0xED7249, .36
    ),
    BLUE_SUPERGIANT(
        "青色超巨星",
        "高温で非常に明るい大質量星。強い恒星風によって表面付近の物質を放出することがある。",
        "リゲルA",
        "約18太陽質量",
        "約80太陽半径",
        "約12,000 K",
        "青白い色は高い表面温度を反映する。青色超巨星の寿命は太陽のような恒星より短い。",
        0x587DDC, 0xF4F9FF, 0x79B7FF, .33
    ),
    WHITE_DWARF(
        "白色矮星",
        "太陽程度の質量の恒星が外層を失ったあとに残る、高密度の核。持続的な核融合を終え、時間とともに冷える。",
        "シリウスB",
        "約1.0太陽質量",
        "約5,800 km",
        "約25,000 K",
        "地球に近い大きさに、太陽ほどの質量が詰まっている。",
        0xA0C6F1, 0xF8F8FF, 0xB1DAF9, .15
    ),
    NEUTRON_STAR(
        "中性子星",
        "大質量星の核が崩壊し、超新星爆発のあとに残ることのある高密度の天体。主に中性子からなる。",
        "RX J1856.5−3754",
        "約1.4太陽質量（目安）",
        "約10〜14 km（目安）",
        "年齢や冷却の進み方で変化",
        "質量と半径は中性子星の代表値。内部の物質の性質を調べるため、観測からより精密な値が求められている。",
        0x6574D4, 0xE1EDF9, 0xA09AFB, .13
    ),
    PULSAR(
        "パルサー",
        "磁極付近から放射を出す自転する中性子星。放射のビームが地球の方向を横切るたび、規則的なパルスとして観測される。",
        "かにパルサー",
        "約1.4太陽質量（中性子星の目安）",
        "約10〜14 km（中性子星の目安）",
        "天体ごとに異なる",
        "かにパルサーの自転周期は約33ミリ秒。図はビームが回る仕組みをゆっくり描いている。",
        0x7471DB, 0xDDF4FB, 0x74A8FF, .13
    )
}

private const val STELLAR_TURN = PI * 2
private const val STELLAR_MAP_WIDTH = 80
private const val STELLAR_MAP_HEIGHT = 40

/** Renders illustrative stellar portraits in a fixed, low-resolution bitmap. */
internal class StellarScene(val size: SceneSize, starDensity: Float = 1f) {
    private val raster = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(raster)
    private val backdrop = starField(starDensity)
    private val paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
    }
    private val surfaces = mutableMapOf<StellarObject, IntArray>()
    private val globes = mutableMapOf<Int, EmittingGlobe>()
    private val diskParticles = diskParticles()

    fun render(objectType: StellarObject, seconds: Double): Bitmap {
        val time = if (seconds.isFinite()) seconds else 0.0
        val x = size.width / 2f
        val y = size.height / 2f
        val radius = (minOf(size.width, size.height) * objectType.sizeRatio).roundToInt().coerceAtLeast(3)

        canvas.drawBitmap(backdrop, 0f, 0f, null)
        if (objectType == StellarObject.BLACK_HOLE) {
            drawBlackHole(x, y, radius, time)
        } else {
            drawCorona(objectType, x, y, radius, time)
            if (objectType == StellarObject.PULSAR) drawBeam(x, y, radius, time)
            drawGlobe(objectType, x, y, radius, time)
        }
        return raster
    }

    private fun drawCorona(type: StellarObject, x: Float, y: Float, radius: Int, seconds: Double) {
        val phase = seconds.mod(5.6) / 5.6 * STELLAR_TURN
        val flareSize = when (type) {
            StellarObject.BLUE_SUPERGIANT -> .47f
            StellarObject.RED_GIANT -> .33f
            else -> .29f
        }
        for (i in 0..4) {
            val width = radius * (1.2f + flareSize * (4 - i) / 4)
            paint.color = ((8 + i * 8) shl 24) or type.haloColor
            canvas.drawCircle(x, y, width, paint)
        }
        repeat(24) { i ->
            val angle = STELLAR_TURN * i / 24 + phase * .11
            val tremor = (.5 + .5 * sin(phase + i * 2.72))
            val length = radius * (1.08 + flareSize * (.18 + .64 * tremor))
            val inner = radius * .87
            val ax = cos(angle)
            val ay = sin(angle)
            paint.color = ((20 + 49 * tremor).roundToInt() shl 24) or type.flareColor
            canvas.drawLine(
                x + (ax * inner).toFloat(), y + (ay * inner).toFloat(),
                x + (ax * length).toFloat(), y + (ay * length).toFloat(), paint
            )
        }
    }

    private fun drawGlobe(type: StellarObject, x: Float, y: Float, radius: Int, seconds: Double) {
        val detailRadius = radius.coerceAtMost(60)
        val globe = globes.getOrPut(detailRadius) { EmittingGlobe(detailRadius) }
        val map = surfaces.getOrPut(type) { surfaceMap(type) }
        val period = when (type) {
            StellarObject.RED_GIANT -> 23.0
            StellarObject.BLUE_SUPERGIANT -> 15.0
            StellarObject.PULSAR -> 5.3
            else -> 13.0
        }
        val rotation = (seconds.mod(period) / period * STELLAR_MAP_WIDTH).roundToInt()
        val bitmap = globe.render(map, rotation)
        val ix = x.roundToInt()
        val iy = y.roundToInt()
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawBitmap(bitmap, null, Rect(ix - radius, iy - radius, ix + radius + 1, iy + radius + 1), paint)
    }

    private fun drawBeam(x: Float, y: Float, radius: Int, seconds: Double) {
        val phase = seconds.mod(5.3) / 5.3 * STELLAR_TURN
        val angle = phase + .38 * sin(phase)
        val length = minOf(size.width, size.height) * (.47 + .045 * sin(phase))
        val pulse = abs(cos(phase)).pow(8)
        val dx = (cos(angle) * length).toFloat()
        val dy = (sin(angle) * length * .59).toFloat()
        val thickness = radius * (.36 + .46 * pulse).toFloat()
        for (direction in -1..1 step 2) {
            for (layer in 0..2) {
                val opacity = (24 + layer * 35 + pulse * 48).roundToInt()
                val color = when (layer) {
                    0 -> 0x366ADB
                    1 -> 0x71CCFF
                    else -> 0xDFF7FF
                }
                paint.color = (opacity shl 24) or color
                paint.strokeWidth = (thickness / (1 + layer * 2)).coerceAtLeast(1f)
                canvas.drawLine(x, y, x + direction * dx, y + direction * dy, paint)
            }
        }
        paint.strokeWidth = 1f
    }

    private fun drawBlackHole(x: Float, y: Float, radius: Int, seconds: Double) {
        for (i in 0..4) {
            paint.color = ((10 + i * 9) shl 24) or 0xC45839
            canvas.drawCircle(x, y, radius * (1.67f - i * .12f), paint)
        }
        drawDisk(x, y, radius, seconds, nearSide = false)

        // The curve glows because surrounding light bends around the shadow.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = (radius * .13f).coerceAtLeast(1f)
        paint.color = 0x779C473B
        canvas.drawCircle(x, y, radius * 1.13f, paint)
        paint.color = 0xFFD2623A.toInt()
        val edge = radius * 1.08f
        canvas.drawArc(x - edge, y - edge, x + edge, y + edge, 198f, 146f, false, paint)
        paint.strokeWidth = 1f
        paint.color = 0xFFFFC97C.toInt()
        canvas.drawArc(x - edge, y - edge, x + edge, y + edge, 229f, 71f, false, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFF020309.toInt()
        canvas.drawCircle(x, y, radius.toFloat(), paint)

        drawDisk(x, y, radius, seconds, nearSide = true)
    }

    private fun drawDisk(x: Float, y: Float, radius: Int, seconds: Double, nearSide: Boolean) {
        val minorAxis = .37f
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(-11f)
        paint.style = Paint.Style.STROKE
        DISK_TRACKS.forEachIndexed { i, color ->
            val r = radius * (2.76f - i * .245f)
            paint.color = if (nearSide) color else (color and 0xFFFFFF) or 0x66000000
            paint.strokeWidth = (radius * (.06f + i * .012f)).coerceAtLeast(1f)
            canvas.drawArc(-r, -r * minorAxis, r, r * minorAxis, if (nearSide) 0f else 180f, 180f, false, paint)
        }
        paint.style = Paint.Style.FILL
        paint.strokeWidth = 1f
        for (particle in diskParticles) {
            val rotation = seconds.mod(particle.period) / particle.period * STELLAR_TURN
            val angle = particle.phase + rotation
            val projectedY = sin(angle)
            if ((projectedY >= 0) != nearSide) continue
            val r = radius * particle.radius
            val px = (cos(angle) * r).roundToInt()
            val py = (projectedY * r * minorAxis).roundToInt()
            val brilliance = particle.brightness * (.63 + .37 * cos(angle))
            val baseColor = DISK_GLOW[particle.color]
            paint.color = ((brilliance * if (nearSide) 230 else 165).roundToInt() shl 24) or baseColor
            val width = if (particle.color == 3 && brilliance > .72) 3f else 2f
            canvas.drawRect(px.toFloat(), py.toFloat(), px + width, py + 1f, paint)
        }
        canvas.restore()
    }

    private fun starField(starDensity: Float): Bitmap {
        val image = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val sky = Canvas(image)
        val dot = Paint()
        val random = Random(3609)
        sky.drawColor(0xFF080B22.toInt())
        repeat(size.width * size.height / 24) { i ->
            val x = random.nextInt(size.width)
            val swath = size.height * (.17 + .59 * x / size.width)
            val y = (swath + size.height * (random.nextDouble() - random.nextDouble()) * .55).roundToInt()
            dot.color = opaque(SKY_GRAIN[i % SKY_GRAIN.size])
            sky.drawRect(x.toFloat(), y.toFloat(), x + 2f, y + 1f, dot)
        }
        val count = (size.width * size.height / 195f * starDensity).roundToInt().coerceAtLeast(0)
        repeat(count) { i ->
            val x = random.nextInt(size.width).toFloat()
            val y = random.nextInt(size.height).toFloat()
            if (i % 28 == 0) {
                dot.color = 0xFF676995.toInt()
                sky.drawRect(x - 1f, y, x + 2f, y + 1f, dot)
                sky.drawRect(x, y - 1f, x + 1f, y + 2f, dot)
            }
            dot.color = opaque(SKY_STARS[i % SKY_STARS.size])
            sky.drawRect(x, y, x + 1f, y + 1f, dot)
        }
        return image
    }

    private data class DiskParticle(
        val radius: Double,
        val phase: Double,
        val period: Double,
        val brightness: Double,
        val color: Int
    )

    private fun diskParticles(): List<DiskParticle> {
        val random = Random(314159)
        return List(540) {
            val radius = 1.21 + random.nextDouble().pow(1.55) * 1.59
            DiskParticle(
                radius = radius,
                phase = random.nextDouble() * STELLAR_TURN,
                period = radius.pow(1.5) * 2.5,
                brightness = .23 + random.nextDouble() * .77,
                color = when {
                    radius < 1.52 -> 3
                    radius < 1.93 -> 2
                    radius < 2.39 -> 1
                    else -> 0
                }
            )
        }
    }

    private class EmittingGlobe(radius: Int) {
        private val width = radius * 2 + 1
        private val pixels = IntArray(width * width)
        private val u = IntArray(pixels.size)
        private val v = IntArray(pixels.size)
        private val light = IntArray(pixels.size)
        private val bitmap = Bitmap.createBitmap(width, width, Bitmap.Config.ARGB_8888)

        init {
            for (y in -radius..radius) {
                val ny = y.toDouble() / radius
                val latitudeRow = ((asin(ny) / PI + .5) * (STELLAR_MAP_HEIGHT - 1)).roundToInt()
                for (x in -radius..radius) {
                    val nx = x.toDouble() / radius
                    val distance = nx * nx + ny * ny
                    if (distance > 1) continue
                    val nz = sqrt((1 - distance).coerceAtLeast(0.0))
                    val index = (y + radius) * width + x + radius
                    u[index] = ((atan2(nx, nz) / STELLAR_TURN + .5) * STELLAR_MAP_WIDTH).roundToInt()
                    v[index] = latitudeRow * STELLAR_MAP_WIDTH
                    light[index] = 11 + ((nz * 1.17 - nx * .19 - ny * .21).coerceIn(0.0, 1.0) * 7).roundToInt()
                }
            }
        }

        fun render(map: IntArray, shift: Int): Bitmap {
            for (i in pixels.indices) {
                if (light[i] == 0) continue
                val color = map[v[i] + (u[i] + shift).mod(STELLAR_MAP_WIDTH)]
                pixels[i] = opaque(brightness(color, light[i]))
            }
            bitmap.setPixels(pixels, 0, width, 0, 0, width, width)
            return bitmap
        }
    }

    companion object {
        private val DISK_TRACKS = intArrayOf(
            0x46773A48, 0x56A84240, 0x6AC05737, 0x9CD2693A.toInt(), 0xB9E88943.toInt(),
            0xE1FFA55C.toInt(), 0xE8FFCC7F.toInt()
        )
        private val DISK_GLOW = intArrayOf(0xD25240, 0xF27843, 0xFF9C55, 0xFFE6AC)
        private val SKY_GRAIN = intArrayOf(0x131A3C, 0x191F46, 0x241D47, 0x1D2043, 0x172141)
        private val SKY_STARS = intArrayOf(0x415382, 0x737FA9, 0xA9B8D8, 0xE1CEBB, 0xB2DCF0)

        private fun surfaceMap(type: StellarObject): IntArray {
            val seed = Random(618 + type.ordinal)
            return IntArray(STELLAR_MAP_WIDTH * STELLAR_MAP_HEIGHT) { pixel ->
                val u = pixel % STELLAR_MAP_WIDTH / STELLAR_MAP_WIDTH.toDouble() * STELLAR_TURN
                val v = pixel / STELLAR_MAP_WIDTH / (STELLAR_MAP_HEIGHT - 1.0)
                val swirl = sin(7 * u + 19 * v + sin(u + v * 11) * 2.4) * .23
                val cells = cos(13 * u - 29 * v + sin(3 * u) * 2) * sin(34 * v + 9 * u) * .19
                val grain = (seed.nextDouble() - .5) * .32
                val uniformity = if (type == StellarObject.WHITE_DWARF) .57 else .37
                val flare = (uniformity + swirl + cells + grain).coerceIn(.035, .96)
                blend(type.surfaceColor, type.flareColor, flare)
            }
        }

        private fun blend(first: Int, second: Int, fraction: Double): Int {
            val weight = (fraction * 64).roundToInt()
            val inverse = 64 - weight
            val red = (((first shr 16) and 255) * inverse + ((second shr 16) and 255) * weight) shr 6
            val green = (((first shr 8) and 255) * inverse + ((second shr 8) and 255) * weight) shr 6
            val blue = ((first and 255) * inverse + (second and 255) * weight) shr 6
            return (red shl 16) or (green shl 8) or blue
        }

        private fun brightness(color: Int, level: Int): Int {
            val red = ((((color shr 16) and 255) * level) shr 4).coerceAtMost(255)
            val green = ((((color shr 8) and 255) * level) shr 4).coerceAtMost(255)
            val blue = (((color and 255) * level) shr 4).coerceAtMost(255)
            return (red shl 16) or (green shl 8) or blue
        }

        private fun opaque(color: Int) = color or 0xFF000000.toInt()
    }
}
