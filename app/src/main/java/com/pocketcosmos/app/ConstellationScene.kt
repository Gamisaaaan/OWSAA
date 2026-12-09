package com.pocketcosmos.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal enum class SkySeason(val label: String) {
    SPRING("春"),
    SUMMER("夏"),
    AUTUMN("秋"),
    WINTER("冬"),
    YEAR_ROUND("通年")
}

internal data class ConstellationStar(
    val id: String,
    val name: String,
    val x: Float,
    val y: Float,
    val color: Int = 0xE4EDFF,
    val prominent: Boolean = false
)

internal data class ConstellationLine(val from: String, val to: String)

private const val BLUE_STAR = 0xB7D5FF
private const val GOLD_STAR = 0xFFDD9F
private const val RED_STAR = 0xFFA477

// Positions describe a normalized drawing. Seasons indicate when the pattern is easy to see in Japan.
internal enum class Constellation(
    val label: String,
    val season: SkySeason,
    val description: String,
    val stars: List<ConstellationStar>,
    val lines: List<ConstellationLine>
) {
    ORION(
        "オリオン座", SkySeason.WINTER,
        "冬の夜空で見つけやすい星座。中央の三つ星を挟んで、赤みのあるベテルギウスと青白いリゲルが向かい合います。",
        listOf(
            ConstellationStar("meissa", "メイサ", .50f, .11f),
            ConstellationStar("betelgeuse", "ベテルギウス", .29f, .25f, RED_STAR, true),
            ConstellationStar("bellatrix", "ベラトリックス", .68f, .25f, BLUE_STAR),
            ConstellationStar("alnitak", "アルニタク", .39f, .57f, BLUE_STAR),
            ConstellationStar("alnilam", "アルニラム", .49f, .52f, BLUE_STAR),
            ConstellationStar("mintaka", "ミンタカ", .59f, .47f, BLUE_STAR),
            ConstellationStar("saiph", "サイフ", .29f, .86f, BLUE_STAR),
            ConstellationStar("rigel", "リゲル", .72f, .83f, BLUE_STAR, true)
        ),
        outline(
            "meissa betelgeuse alnitak saiph rigel mintaka bellatrix meissa",
            "alnitak alnilam mintaka"
        )
    ),
    URSA_MAJOR(
        "おおぐま座", SkySeason.SPRING,
        "春に見つけやすい北の星座。この図には、おおぐま座の中にあるひしゃく形の北斗七星を描いています。",
        listOf(
            ConstellationStar("alkaid", "アルカイド", .10f, .62f, BLUE_STAR),
            ConstellationStar("mizar", "ミザール", .24f, .47f),
            ConstellationStar("alioth", "アリオト", .37f, .41f, prominent = true),
            ConstellationStar("megrez", "メグレズ", .51f, .37f),
            ConstellationStar("dubhe", "ドゥーベ", .82f, .26f, GOLD_STAR, true),
            ConstellationStar("merak", "メラク", .86f, .56f),
            ConstellationStar("phecda", "フェクダ", .59f, .62f)
        ),
        outline("alkaid mizar alioth megrez dubhe merak phecda megrez")
    ),
    URSA_MINOR(
        "こぐま座", SkySeason.YEAR_ROUND,
        "日本では北の空で一年を通して探せます。小さなひしゃく形の柄の先端に、真北の目印になる北極星があります。",
        listOf(
            ConstellationStar("polaris", "北極星", .86f, .19f, GOLD_STAR, true),
            ConstellationStar("yildun", "イルドゥン", .72f, .32f),
            ConstellationStar("epsilon", "こぐま座ε星", .56f, .43f),
            ConstellationStar("zeta", "こぐま座ζ星", .41f, .47f),
            ConstellationStar("eta", "こぐま座η星", .38f, .68f),
            ConstellationStar("pherkad", "フェルカド", .17f, .71f),
            ConstellationStar("kochab", "コカブ", .13f, .47f, GOLD_STAR)
        ),
        outline("polaris yildun epsilon zeta eta pherkad kochab zeta")
    ),
    CASSIOPEIA(
        "カシオペヤ座", SkySeason.AUTUMN,
        "秋の北の空で見つけやすい星座。主な五つの星はW字形に並び、向きによってはM字にも見えます。",
        listOf(
            ConstellationStar("caph", "カフ", .10f, .32f),
            ConstellationStar("schedar", "シェダル", .28f, .65f, GOLD_STAR, true),
            ConstellationStar("gamma", "カシオペヤ座γ星", .49f, .32f, BLUE_STAR, true),
            ConstellationStar("ruchbah", "ルクバー", .68f, .54f),
            ConstellationStar("segin", "セギン", .88f, .22f, BLUE_STAR)
        ),
        outline("caph schedar gamma ruchbah segin")
    ),
    CYGNUS(
        "はくちょう座", SkySeason.SUMMER,
        "夏の天の川に沿って十字を描く星座。尾のデネブは、こと座のベガやわし座のアルタイルと夏の大三角をつくります。",
        listOf(
            ConstellationStar("deneb", "デネブ", .51f, .12f, BLUE_STAR, true),
            ConstellationStar("sadr", "サドル", .50f, .43f),
            ConstellationStar("albireo", "アルビレオ", .47f, .85f, GOLD_STAR, true),
            ConstellationStar("fawaris", "ファワーリス", .22f, .34f, BLUE_STAR),
            ConstellationStar("aljanah", "アルジャナー", .80f, .57f, GOLD_STAR)
        ),
        outline("deneb sadr albireo", "fawaris sadr aljanah")
    ),
    LYRA(
        "こと座", SkySeason.SUMMER,
        "夏の空で明るく輝くベガが目印。ベガの近くには小さな平行四辺形があり、日本ではベガが七夕の織り姫星として知られます。",
        listOf(
            ConstellationStar("vega", "ベガ", .29f, .19f, BLUE_STAR, true),
            ConstellationStar("epsilon", "こと座ε星", .52f, .19f),
            ConstellationStar("zeta", "こと座ζ星", .40f, .43f),
            ConstellationStar("delta", "こと座δ星", .67f, .46f),
            ConstellationStar("sheliak", "シェリアク", .44f, .70f),
            ConstellationStar("sulafat", "スラファト", .71f, .75f, BLUE_STAR)
        ),
        outline("vega epsilon zeta vega", "zeta delta sulafat sheliak zeta")
    ),
    SCORPIUS(
        "さそり座", SkySeason.SUMMER,
        "夏の南の低い空に見える星座。赤いアンタレスを目印に、釣り針のように曲がる尾をたどれます。",
        listOf(
            ConstellationStar("acrab", "アクラブ", .28f, .17f, BLUE_STAR),
            ConstellationStar("dschubba", "ジュバ", .25f, .36f, BLUE_STAR),
            ConstellationStar("fang", "ファン", .23f, .55f, BLUE_STAR),
            ConstellationStar("antares", "アンタレス", .40f, .43f, RED_STAR, true),
            ConstellationStar("epsilon", "さそり座ε星", .46f, .56f),
            ConstellationStar("mu", "さそり座μ星", .49f, .70f),
            ConstellationStar("zeta", "さそり座ζ星", .56f, .81f),
            ConstellationStar("eta", "さそり座η星", .64f, .85f),
            ConstellationStar("sargas", "サルガス", .74f, .80f),
            ConstellationStar("iota", "さそり座ι星", .83f, .70f),
            ConstellationStar("shaula", "シャウラ", .82f, .54f, BLUE_STAR, true),
            ConstellationStar("lesath", "レサト", .73f, .51f, BLUE_STAR)
        ),
        outline("acrab dschubba fang", "dschubba antares epsilon mu zeta eta sargas iota shaula lesath")
    ),
    LEO(
        "しし座", SkySeason.SPRING,
        "春に見つけやすい星座。レグルスから頭を描く曲線は「ししの大鎌」と呼ばれ、尾の先にはデネボラがあります。",
        listOf(
            ConstellationStar("algenubi", "アルゲヌビ", .12f, .32f, GOLD_STAR),
            ConstellationStar("rasalas", "ラサラス", .20f, .19f, GOLD_STAR),
            ConstellationStar("adhafera", "アダフェラ", .32f, .24f),
            ConstellationStar("algieba", "アルギエバ", .36f, .42f, GOLD_STAR),
            ConstellationStar("eta", "しし座η星", .31f, .55f),
            ConstellationStar("regulus", "レグルス", .34f, .72f, BLUE_STAR, true),
            ConstellationStar("zosma", "ゾスマ", .68f, .44f),
            ConstellationStar("chertan", "シェルタン", .71f, .65f),
            ConstellationStar("denebola", "デネボラ", .87f, .56f, BLUE_STAR, true)
        ),
        outline(
            "algenubi rasalas adhafera algieba eta regulus chertan",
            "algieba zosma chertan denebola zosma"
        )
    )
}

private fun outline(vararg paths: String): List<ConstellationLine> =
    paths.flatMap { path -> path.split(' ').zipWithNext(::ConstellationLine) }

internal class ConstellationScene(val size: SceneSize, starDensity: Float = 1f) {
    private data class Twinkle(val x: Int, val y: Int, val phase: Double, val speed: Double)
    private data class Point(val x: Float, val y: Float)
    private data class Drawing(val constellation: Constellation, val lines: Boolean, val names: Boolean)

    private val background = newBitmap()
    private val chart = newBitmap()
    private val raster = newBitmap()
    private val chartCanvas = Canvas(chart)
    private val canvas = Canvas(raster)
    private val paint = Paint()
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        textSize = (size.height / 17f).coerceIn(8f, 11f)
    }
    private val twinkles = fillBackground(starDensity)
    private var lastDrawing: Drawing? = null

    fun render(
        constellation: Constellation,
        seconds: Double,
        showLines: Boolean,
        showNames: Boolean
    ): Bitmap {
        val drawing = Drawing(constellation, showLines, showNames)
        if (lastDrawing != drawing) {
            drawChart(drawing)
            lastDrawing = drawing
        }
        canvas.drawBitmap(background, 0f, 0f, null)
        for (star in twinkles) {
            val glow = (.5 + .5 * sin(star.phase + seconds * star.speed)).toFloat()
            paint.color = ((28 + 90 * glow).toInt() shl 24) or 0xA9C6FF
            val x = star.x.toFloat()
            val y = star.y.toFloat()
            canvas.drawRect(x, y, x + 1f, y + 1f, paint)
        }
        canvas.drawBitmap(chart, 0f, 0f, null)
        return raster
    }

    private fun newBitmap() = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)

    private fun fillBackground(density: Float): List<Twinkle> {
        val backdrop = Canvas(background)
        backdrop.drawColor(0xFF080D22.toInt())
        val random = Random(73129)
        val stars = (size.width * size.height / 205f * density.coerceIn(0f, 3f)).roundToInt()
        val palette = intArrayOf(
            0xFF222B4D.toInt(), 0xFF304164.toInt(), 0xFF40537C.toInt(), 0xFF596991.toInt()
        )
        val animated = mutableListOf<Twinkle>()
        repeat(stars) { index ->
            val x = random.nextInt(size.width)
            val y = random.nextInt(size.height)
            paint.color = palette[random.nextInt(palette.size)]
            backdrop.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
            if (index % 11 == 0) {
                animated += Twinkle(x, y, random.nextDouble(6.3), random.nextDouble(.9, 2.6))
            }
        }
        return animated
    }

    private fun drawChart(drawing: Drawing) {
        chartCanvas.drawColor(0, PorterDuff.Mode.CLEAR)
        val constellation = drawing.constellation
        // Avoid stretching the diagram across the full width of a shallow widget.
        val chartWidth = minOf(size.width * .86f, size.height * 1.86f)
        val chartHeight = minOf(size.height * .87f, size.width * .72f)
        val left = (size.width - chartWidth) / 2f
        val top = (size.height - chartHeight) / 2f
        val points = constellation.stars.associate { star ->
            star.id to Point(
                (left + star.x * chartWidth).roundToInt().toFloat(),
                (top + star.y * chartHeight).roundToInt().toFloat()
            )
        }
        if (drawing.lines) {
            paint.color = 0xFF566BAA.toInt()
            for (line in constellation.lines) {
                val from = points.getValue(line.from)
                val to = points.getValue(line.to)
                chartCanvas.drawLine(from.x, from.y, to.x, to.y, paint)
            }
        }
        for (star in constellation.stars) {
            val point = points.getValue(star.id)
            val radius = if (star.prominent) 3f else 2f
            val center = if (star.prominent) 2f else 1f
            paint.color = (0x58 shl 24) or star.color
            chartCanvas.drawRect(point.x - radius, point.y, point.x + radius + 1f, point.y + 1f, paint)
            chartCanvas.drawRect(point.x, point.y - radius, point.x + 1f, point.y + radius + 1f, paint)
            paint.color = 0xFF000000.toInt() or star.color
            chartCanvas.drawRect(point.x, point.y, point.x + center, point.y + center, paint)
        }
        if (drawing.names) drawLabels(constellation, points)
    }

    private fun drawLabels(constellation: Constellation, points: Map<String, Point>) {
        val taken = mutableListOf<RectF>()
        val metrics = labelPaint.fontMetrics
        val lineHeight = metrics.descent - metrics.ascent
        for (star in constellation.stars.sortedByDescending { it.prominent }) {
            val point = points.getValue(star.id)
            val textWidth = labelPaint.measureText(star.name)
            val center = point.x - textWidth / 2f
            val middle = point.y - lineHeight / 2f
            val candidates = listOf(
                Point(point.x + 5f, middle), Point(point.x - 5f - textWidth, middle),
                Point(center, point.y + 5f), Point(center, point.y - lineHeight - 4f)
            )
            val label = candidates.firstNotNullOfOrNull { candidate ->
                val x = candidate.x.coerceIn(1f, (size.width - textWidth - 1f).coerceAtLeast(1f))
                val y = candidate.y.coerceIn(1f, (size.height - lineHeight - 1f).coerceAtLeast(1f))
                RectF(x, y, x + textWidth, y + lineHeight).takeIf { bounds ->
                    taken.none { RectF.intersects(it, bounds) } &&
                        points.values.none { bounds.contains(it.x, it.y) }
                }
            } ?: continue
            val baseline = label.top - metrics.ascent
            labelPaint.style = Paint.Style.STROKE
            labelPaint.strokeWidth = 2f
            labelPaint.color = 0xFF080D22.toInt()
            chartCanvas.drawText(star.name, label.left, baseline, labelPaint)
            labelPaint.style = Paint.Style.FILL
            labelPaint.color = 0xFFE2ECFF.toInt()
            chartCanvas.drawText(star.name, label.left, baseline, labelPaint)
            label.inset(-1f, -1f)
            taken += label
        }
    }
}
