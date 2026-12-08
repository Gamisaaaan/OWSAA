package com.pocketcosmos.app

import java.util.Locale

internal data class CelestialBody(
    val id: String,
    val name: String,
    val diameterKm: String,
    val mass: String,
    val orbitalPeriod: String,
    val rotationPeriod: String,
    val description: String,
    val parentId: String?,
    val planet: Planet?,
    val color: Int,
    val accentColor: Int,
    val rotationDays: Double,
    val orbitDays: Double = 0.0,
    val retrogradeRotation: Boolean = false,
    val retrogradeOrbit: Boolean = false
) {
    val isMoon: Boolean get() = parentId != null && parentId != "sun"
}

internal object CelestialCatalog {
    // Diameters are rounded mean diameters. Masses and periods are approximate.
    // NASA Sun Facts: https://science.nasa.gov/sun/facts/
    // JPL Planetary Physical Parameters: https://ssd.jpl.nasa.gov/planets/phys_par.html
    // JPL Planetary Satellite Physical Parameters: https://ssd.jpl.nasa.gov/sats/phys_par/
    // JPL Planetary Satellite Mean Elements: https://ssd.jpl.nasa.gov/sats/elem/
    // NASA Galilean satellite periods: https://nssdc.gsfc.nasa.gov/planetary/factsheet/joviansatfact.html
    val sun = CelestialBody(
        id = "sun",
        name = "太陽",
        diameterKm = "約1,400,000",
        mass = "1.99 × 10³⁰ kg",
        orbitalPeriod = "約2.3億年（天の川銀河の中心）",
        rotationPeriod = "約25日（赤道付近）",
        description = "太陽系の中心にある恒星。中心部の核融合によって光と熱を放つ。自転周期は緯度によって異なる。",
        parentId = null,
        planet = null,
        color = 0xFFC04D,
        accentColor = 0xFF7935,
        rotationDays = 25.0
    )

    private val planets = listOf(
        planet(Planet.MERCURY, "3.301 × 10²³ kg", "58.65日", 58.646, 0x6C5C65, 0xB7A4A0),
        planet(Planet.VENUS, "4.867 × 10²⁴ kg", "243.0日（逆行）", 243.0, 0xE7A655, 0xFFF1B0, retrograde = true),
        planet(Planet.EARTH, "5.972 × 10²⁴ kg", "23時間56分", 0.99727, 0x285DAD, 0x83C784),
        planet(Planet.MARS, "6.417 × 10²³ kg", "24時間37分", 1.02596, 0xCB603E, 0x773744),
        planet(Planet.JUPITER, "1.898 × 10²⁷ kg", "約9時間55分", 0.41354, 0xE3B389, 0xA65F51),
        planet(Planet.SATURN, "5.683 × 10²⁶ kg", "約10時間39分", 0.44401, 0xE7C687, 0xAC835E),
        planet(Planet.URANUS, "8.681 × 10²⁵ kg", "約17時間14分（逆行）", 0.71833, 0x84CAD3, 0xB3E7DC, retrograde = true),
        planet(Planet.NEPTUNE, "1.024 × 10²⁶ kg", "約16時間7分", 0.67125, 0x426DD1, 0x75B2E5)
    )

    private val moons = listOf(
        moon(
            "moon", "月", "earth", "3,475", "7.346 × 10²² kg", 27.322, "27.32日",
            0xA6A6B2, 0x596074, "地球の唯一の自然衛星。暗い玄武岩の平原は月の海と呼ばれる。"
        ),
        moon(
            "phobos", "フォボス", "mars", "22.2", "1.06 × 10¹⁶ kg", 0.3187, "約7時間39分",
            0xA78C81, 0x625159, "火星に近い方の衛星。いびつな形をしており、スティックニー・クレーターが目立つ。"
        ),
        moon(
            "deimos", "ダイモス", "mars", "12.4", "1.44 × 10¹⁵ kg", 1.2625, "1.26日",
            0xB6A497, 0x736577, "火星の外側を回る小さな衛星。表面は細かな粉状の物質に覆われている。"
        ),
        moon(
            "io", "イオ", "jupiter", "3,643", "8.932 × 10²² kg", 1.7691, "1.77日",
            0xE7CC57, 0xC27136, "木星のガリレオ衛星。活発な火山と硫黄化合物が表面を彩る。"
        ),
        moon(
            "europa", "エウロパ", "jupiter", "3,122", "4.799 × 10²² kg", 3.5512, "3.55日",
            0xD7C6A2, 0x935F56, "木星のガリレオ衛星。亀裂が走る氷の地殻の下に海があると考えられている。"
        ),
        moon(
            "ganymede", "ガニメデ", "jupiter", "5,262", "1.482 × 10²³ kg", 7.1546, "7.15日",
            0xA69B86, 0x6B6565, "太陽系最大の衛星。明るい溝のある地形と暗いクレーター地形が混在する。"
        ),
        moon(
            "callisto", "カリスト", "jupiter", "4,821", "1.076 × 10²³ kg", 16.689, "16.69日",
            0x807587, 0x514B64, "ガリレオ衛星の中で最も外側を回る。表面には古いクレーターが数多く残る。"
        ),
        moon(
            "enceladus", "エンケラドゥス", "saturn", "504", "1.080 × 10²⁰ kg", 1.3702, "1.37日",
            0xCBDDEC, 0x729AC4, "明るい氷に覆われた土星の衛星。南極付近から水蒸気と氷粒子を噴き出す。"
        ),
        moon(
            "titan", "タイタン", "saturn", "5,150", "1.345 × 10²³ kg", 15.9454, "15.95日",
            0xD49247, 0xF1C177, "窒素を主成分とする厚い大気を持つ土星最大の衛星。地表にはメタンなどの湖がある。"
        ),
        moon(
            "titania", "チタニア", "uranus", "1,578", "3.40 × 10²¹ kg", 8.7059, "8.71日",
            0xA0A5AF, 0x6D6E89, "天王星最大の衛星。氷と岩石を含み、表面には長い峡谷が見られる。"
        ),
        moon(
            "oberon", "オベロン", "uranus", "1,523", "3.08 × 10²¹ kg", 13.4632, "13.46日",
            0x9C8285, 0x5E5165, "天王星の主要な衛星の中で最も外側を回る。大きなクレーターが散在する。"
        ),
        moon(
            "triton", "トリトン", "neptune", "2,705", "2.140 × 10²² kg", 5.8769, "5.88日",
            0xD3ACB5, 0x96789A, "海王星最大の衛星。海王星の自転に逆らう向きに公転し、窒素の氷が地表を覆う。",
            retrograde = true
        )
    )

    val bodies: List<CelestialBody> = listOf(sun) + planets + moons
    private val byId = bodies.associateBy(CelestialBody::id)
    private val byParent = moons.groupBy(CelestialBody::parentId)

    fun find(id: String): CelestialBody? = byId[id]
    fun forPlanet(planet: Planet): CelestialBody = planets[planet.ordinal]
    fun moonsOf(body: CelestialBody): List<CelestialBody> = byParent[body.id].orEmpty()

    private fun planet(
        planet: Planet,
        mass: String,
        rotationPeriod: String,
        rotationDays: Double,
        color: Int,
        accentColor: Int,
        retrograde: Boolean = false
    ) = CelestialBody(
        id = planet.name.lowercase(Locale.ROOT),
        name = planet.japaneseName,
        diameterKm = planet.diameterKm,
        mass = mass,
        orbitalPeriod = "${planet.periodDays}日",
        rotationPeriod = rotationPeriod,
        description = planet.detail,
        parentId = "sun",
        planet = planet,
        color = color,
        accentColor = accentColor,
        rotationDays = rotationDays,
        orbitDays = planet.periodDays,
        retrogradeRotation = retrograde
    )

    private fun moon(
        id: String,
        name: String,
        parentId: String,
        diameterKm: String,
        mass: String,
        orbitalDays: Double,
        period: String,
        color: Int,
        accentColor: Int,
        description: String,
        retrograde: Boolean = false
    ) = CelestialBody(
        id = id,
        name = name,
        diameterKm = diameterKm,
        mass = mass,
        orbitalPeriod = if (retrograde) "${period}（逆行）" else period,
        rotationPeriod = "${period}（同期自転）",
        description = description,
        parentId = parentId,
        planet = null,
        color = color,
        accentColor = accentColor,
        rotationDays = orbitalDays,
        orbitDays = orbitalDays,
        retrogradeRotation = retrograde,
        retrogradeOrbit = retrograde
    )
}
