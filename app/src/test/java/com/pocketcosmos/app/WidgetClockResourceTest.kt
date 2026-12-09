package com.pocketcosmos.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class WidgetClockResourceTest {
    @Test fun usesSystemTextClocksForLocalTimeAndDate() {
        val expectedFormats = mapOf("widget_time" to "HH:mm", "widget_date" to "MM/dd EEE")
        for (layout in listOf(NORMAL_LAYOUT, COMPACT_LAYOUT)) {
            val clocks = clocksIn(layout)
            assertEquals(layout, expectedFormats.keys, clocks.keys)
            for ((id, format) in expectedFormats) {
                val clock = clocks.getValue(id)
                val description = "$layout/$id"
                assertEquals(description, format, clock.androidAttr("format12Hour"))
                assertEquals(description, format, clock.androidAttr("format24Hour"))
                assertEquals(description, "@font/cosmos_pixel", clock.androidAttr("fontFamily"))
                assertFalse(description, clock.hasAttributeNS(ANDROID, "timeZone"))
            }
        }
    }

    @Test fun compactClockAndDateShareAHorizontalPanel() {
        val clocks = clocksIn(COMPACT_LAYOUT)
        val panel = clocks.getValue("widget_time").parentNode as Element

        assertSame(panel, clocks.getValue("widget_date").parentNode)
        assertEquals("LinearLayout", panel.tagName)
        assertEquals("horizontal", panel.androidAttr("orientation"))
    }

    @Test fun providerKeepsTwoRowsByDefaultAndAllowsOneRowResize() {
        val provider = resource("xml/cosmos_widget.xml")
        assertEquals("appwidget-provider", provider.tagName)
        assertEquals("4", provider.androidAttr("targetCellWidth"))
        assertEquals("2", provider.androidAttr("targetCellHeight"))
        assertEquals("32dp", provider.androidAttr("minResizeHeight"))
        assertTrue("vertical" in provider.androidAttr("resizeMode").split('|'))
    }

    private fun clocksIn(layout: String): Map<String, Element> {
        val clocks = resource("layout/$layout").getElementsByTagName("TextClock")
        assertEquals(layout, 2, clocks.length)
        return (0 until clocks.length).associate { index ->
            val clock = clocks.item(index) as Element
            clock.androidAttr("id").substringAfterLast('/') to clock
        }
    }

    private fun resource(path: String): Element {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(File("src/main/res/$path")).documentElement
    }

    private fun Element.androidAttr(name: String): String = getAttributeNS(ANDROID, name)

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
        const val NORMAL_LAYOUT = "cosmos_widget.xml"
        const val COMPACT_LAYOUT = "cosmos_widget_compact.xml"
    }
}
