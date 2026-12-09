package com.pocketcosmos.app

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPresentationTest {
    @Test
    fun unavailableBatteryValuesDoNotBecomeZeroPercent() {
        assertNull(widgetBattery(-1, 100, BatteryManager.BATTERY_STATUS_UNKNOWN))
        assertNull(widgetBattery(50, 0, BatteryManager.BATTERY_STATUS_UNKNOWN))
        assertNull(widgetBattery(101, 100, BatteryManager.BATTERY_STATUS_UNKNOWN))
    }

    @Test
    fun batteryGaugeUsesScaleAndRetainsChargingStatus() {
        assertEquals(
            WidgetBattery(63, WidgetCharge.CHARGING),
            widgetBattery(5, 8, BatteryManager.BATTERY_STATUS_CHARGING)
        )
        assertEquals(
            WidgetBattery(100, WidgetCharge.FULL),
            widgetBattery(8, 8, BatteryManager.BATTERY_STATUS_FULL)
        )
    }

    @Test
    fun expandedHudAllowsTheTypicalFourByThreeHeight() {
        assertFalse(hasExpandedHud(250, 100))
        assertFalse(hasExpandedHud(340, 124))
        assertFalse(hasExpandedHud(160, 190))
        assertTrue(hasExpandedHud(250, 150))
        assertTrue(hasExpandedHud(340, 170))
    }

    @Test
    fun shortWidgetReservesRoomForTheClockInEveryMode() {
        for (mode in WidgetMode.entries) {
            val profile = WidgetConfig(mode = mode, clockSize = ClockSize.LARGE)
            val size = widgetViewSize(320, 40, 1.3f, profile)

            assertTrue(size.short)
            assertFalse(size.canShowBattery)
            assertFalse(size.canShowAstronomyEvent)
            assertTrue(size.clockScale < 1f)
            assertTrue(profile.clockSize.timeSp * size.clockScale * 1.3f * 1.2f <= 30.01f)
        }
    }

    @Test
    fun expandingTheSameWidgetRestoresItsClockSizeAndHudSpace() {
        val profile = WidgetConfig(mode = WidgetMode.SPACESHIP_HUD, clockSize = ClockSize.LARGE)
        assertTrue(widgetViewSize(320, 42, 1f, profile).short)

        val twoRows = widgetViewSize(320, 105, 1f, profile)
        assertFalse(twoRows.short)
        assertEquals(1f, twoRows.clockScale, 0f)
        assertTrue(twoRows.canShowBattery)
        assertFalse(twoRows.canShowAstronomyEvent)

        val threeRows = widgetViewSize(320, 160, 1f, profile)
        assertEquals(1f, threeRows.clockScale, 0f)
        assertTrue(threeRows.tall)
        assertTrue(threeRows.canShowAstronomyEvent)
    }

    @Test
    fun onlySolarSystemWithVisiblePlanetsUsesLiveFrames() {
        assertTrue(WidgetConfig().hasLivePlanets())
        assertFalse(WidgetConfig(showPlanets = false).hasLivePlanets())
        assertFalse(WidgetConfig(mode = WidgetMode.PLANET_FOCUS).hasLivePlanets())
        assertFalse(WidgetConfig(mode = WidgetMode.SPACESHIP_HUD).hasLivePlanets())
        assertFalse(WidgetConfig(mode = WidgetMode.STELLAR_OBJECTS).hasLivePlanets())
        assertFalse(WidgetConfig(mode = WidgetMode.STAR_MAP).hasLivePlanets())
    }

    @Test
    fun astronomyLabelKeepsCountdownBeforeTheEventName() {
        assertEquals("今日　皆既月食", astronomyEventLabel("皆既月食", 0))
        assertEquals("あと3日　ふたご座流星群", astronomyEventLabel("ふたご座流星群", 3))
    }
}
