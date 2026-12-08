package com.pocketcosmos.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class WidgetClockResourceTest {
    @Test fun usesSystemTextClocksForLocalTimeAndDate() {
        val layout = File("src/main/res/layout/cosmos_widget.xml")
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val clocks = factory.newDocumentBuilder().parse(layout).getElementsByTagName("TextClock")
        val android = "http://schemas.android.com/apk/res/android"
        assertEquals(2, clocks.length)
        val expectedFormats = mapOf("@+id/widget_time" to "HH:mm", "@+id/widget_date" to "MM/dd EEE")
        repeat(clocks.length) { index ->
            val clock = clocks.item(index) as Element
            val format = expectedFormats.getValue(clock.getAttributeNS(android, "id"))
            assertEquals(format, clock.getAttributeNS(android, "format12Hour"))
            assertEquals(format, clock.getAttributeNS(android, "format24Hour"))
            assertEquals("@font/cosmos_pixel", clock.getAttributeNS(android, "fontFamily"))
            assertEquals(false, clock.hasAttributeNS(android, "timeZone"))
        }
    }
}
