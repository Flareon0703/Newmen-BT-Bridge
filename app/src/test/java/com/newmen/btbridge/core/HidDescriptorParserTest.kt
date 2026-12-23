package com.newmen.btbridge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HidDescriptorParserTest {

    private val reportIdDescriptor = bytesOf(
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01,
        0x85, 0x01,                                     // Report ID (1)
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7,
        0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
        0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
        0xC0
    )

    private val nkroDescriptor = bytesOf(
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7,
        0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x19, 0x00, 0x29, 0x77, 0x95, 0x78, 0x81, 0x02,
        0xC0
    )

    // A single NKRO bitmap that covers usages 0x00..0xE7, including the modifier
    // usages 0xE0..0xE7 (no separate modifier byte).
    private val combinedBitmapDescriptor = bytesOf(
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01,
        0x05, 0x07, 0x19, 0x00, 0x29, 0xE7,
        0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0xE8, 0x81, 0x02,
        0xC0
    )

    private val mouseDescriptor = bytesOf(
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01,
        0x09, 0x01, 0xA1, 0x00, 0x05, 0x09,
        0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01,
        0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x15, 0x81, 0x25, 0x7F,
        0x75, 0x08, 0x95, 0x02, 0x81, 0x06,
        0xC0, 0xC0
    )

    @Test
    fun parsesStandardBootKeyboardDescriptor() {
        val layout = HidDescriptorParser.parse(Hid.KEYBOARD_REPORT_DESCRIPTOR)
        assertNotNull(layout)
        layout!!
        assertEquals(0, layout.reportId)
        assertEquals(8, layout.payloadBytes)
        assertEquals(0, layout.modifierBitOffset)
        val array = layout.keyArray
        assertNotNull(array)
        assertEquals(2, array!!.byteOffset)
        assertEquals(6, array.count)
        assertEquals(0, array.usageOffset)
        assertNull(layout.keyBitmap)
    }

    @Test
    fun convertsStandardBootPacketWithoutLoss() {
        val layout = HidDescriptorParser.parse(Hid.KEYBOARD_REPORT_DESCRIPTOR)!!
        val raw = bytesOf(0x02, 0x00, 0x04, 0x05, 0x28, 0x00, 0x00, 0x00)
        val conversion = HidDescriptorParser.toBootReport(layout, raw)
        assertNotNull(conversion)
        conversion!!
        assertEquals(raw.toList(), conversion.report.toList())
        assertFalse(conversion.rollover)
        assertEquals(0, conversion.overflowKeys)
    }

    @Test
    fun standardConversionReportsRolloverAndClearsKeys() {
        val layout = HidDescriptorParser.parse(Hid.KEYBOARD_REPORT_DESCRIPTOR)!!
        val raw = bytesOf(0x02, 0x00, 0x01, 0x04, 0x05, 0x00, 0x00, 0x00)
        val conversion = HidDescriptorParser.toBootReport(layout, raw)!!
        assertTrue(conversion.rollover)
        assertEquals(0x02.toByte(), conversion.report[0])
        assertTrue(BootReport.keys(conversion.report).isEmpty())
    }

    @Test
    fun shortPacketIsRejected() {
        val layout = HidDescriptorParser.parse(Hid.KEYBOARD_REPORT_DESCRIPTOR)!!
        assertNull(HidDescriptorParser.toBootReport(layout, bytesOf(0x00, 0x00, 0x04)))
    }

    @Test
    fun parsesAndConvertsReportIdDescriptor() {
        val layout = HidDescriptorParser.parse(reportIdDescriptor)
        assertNotNull(layout)
        layout!!
        assertEquals(1, layout.reportId)
        assertEquals(0, layout.modifierBitOffset)
        // Payload byte 0 is modifiers, byte 1 is the reserved byte, the key array starts at byte 2.
        assertEquals(2, layout.keyArray!!.byteOffset)
        val raw = bytesOf(0x01, 0x02, 0x00, 0x04, 0x05, 0x00, 0x00, 0x00, 0x00)
        val conversion = HidDescriptorParser.toBootReport(layout, raw)
        assertNotNull(conversion)
        conversion!!
        assertEquals(0x02.toByte(), conversion.report[0])
        assertEquals(listOf(0x04, 0x05), BootReport.keys(conversion.report))
        // Wrong report ID is ignored.
        assertNull(HidDescriptorParser.toBootReport(layout, bytesOf(0x02, 0x02, 0x00, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00)))
        // Packet shorter than the payload is rejected.
        assertNull(HidDescriptorParser.toBootReport(layout, bytesOf(0x01, 0x02, 0x00, 0x04)))
    }

    @Test
    fun parsesNkroBitmapDescriptor() {
        val layout = HidDescriptorParser.parse(nkroDescriptor)
        assertNotNull(layout)
        layout!!
        assertEquals(0, layout.reportId)
        assertEquals(0, layout.modifierBitOffset)
        assertNull(layout.keyArray)
        val bitmap = layout.keyBitmap
        assertNotNull(bitmap)
        assertEquals(8, bitmap!!.bitOffset)
        assertEquals(0x78, bitmap.count)
        assertEquals(0, bitmap.firstUsage)
        assertEquals(16, layout.payloadBytes)
    }

    @Test
    fun convertsNkroBitmapToBootReport() {
        val layout = HidDescriptorParser.parse(nkroDescriptor)!!
        val raw = ByteArray(16)
        raw[0] = 0x01 // Left Ctrl
        // Usage 0x04 (A): bit 8 + 4 = 12 -> byte 1, bit 4.
        raw[1] = (1 shl 4).toByte()
        // Usage 0x1D (Z): bit 8 + 29 = 37 -> byte 4, bit 5.
        raw[4] = (1 shl 5).toByte()
        val conversion = HidDescriptorParser.toBootReport(layout, raw)!!
        assertEquals(0x01.toByte(), conversion.report[0])
        assertEquals(listOf(0x04, 0x1D), BootReport.keys(conversion.report))
        assertEquals(0, conversion.overflowKeys)
        assertFalse(conversion.rollover)
    }

    @Test
    fun nkroOverflowIsCountedNotSilentlyLost() {
        val layout = HidDescriptorParser.parse(nkroDescriptor)!!
        val raw = ByteArray(16)
        // Use usages 4..11 (8 keys): bits 12..19 -> raw[1] bits 4..7, raw[2] bits 0..3.
        raw[1] = 0xF0.toByte()
        raw[2] = 0x0F
        val conversion = HidDescriptorParser.toBootReport(layout, raw)!!
        assertEquals(6, BootReport.keys(conversion.report).size)
        assertEquals(2, conversion.overflowKeys)
    }

    @Test
    fun combinedBitmapMapsGuiAndModifiersToModifierByte() {
        val layout = HidDescriptorParser.parse(combinedBitmapDescriptor)
        assertNotNull(layout)
        layout!!
        assertEquals(-1, layout.modifierBitOffset)
        assertEquals(29, layout.payloadBytes)
        val raw = ByteArray(29)
        // Usage 0x04 (A): byte 0, bit 4.
        raw[0] = (1 shl 4).toByte()
        // Usages 0xE3 (Left GUI, bit 227 -> byte 28 bit 3) and 0xE7 (Right GUI, byte 28 bit 7).
        raw[28] = ((1 shl 3) or (1 shl 7)).toByte()
        val conversion = HidDescriptorParser.toBootReport(layout, raw)
        assertNotNull(conversion)
        conversion!!
        assertEquals((Hid.MOD_LGUI or Hid.MOD_RGUI).toByte(), conversion.report[0])
        assertEquals(listOf(Hid.USAGE_A), BootReport.keys(conversion.report))
        assertFalse(conversion.rollover)
    }

    @Test
    fun nonKeyboardAndBrokenDescriptorsReturnNull() {
        assertNull(HidDescriptorParser.parse(mouseDescriptor))
        assertNull(HidDescriptorParser.parse(ByteArray(0)))
        assertNull(HidDescriptorParser.parse(bytesOf(0x05, 0x01, 0x09)))
        assertNull(HidDescriptorParser.parse(bytesOf(0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0xC0)))
    }

    @Test
    fun layoutWithoutArrayOrBitmapCannotConvert() {
        val layout = KeyboardLayout(
            reportId = 0,
            payloadBytes = 1,
            modifierBitOffset = 0,
            keyArray = null,
            keyBitmap = null
        )
        assertNull(HidDescriptorParser.toBootReport(layout, bytesOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)))
    }

    @Test
    fun oversizedArrayIsReducedWithOverflowCount() {
        val layout = KeyboardLayout(
            reportId = 0,
            payloadBytes = 9,
            modifierBitOffset = 0,
            keyArray = ArrayKeyField(byteOffset = 1, count = 8, usageOffset = 0),
            keyBitmap = null
        )
        val raw = bytesOf(0x00, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B)
        val conversion = HidDescriptorParser.toBootReport(layout, raw)!!
        assertEquals(listOf(0x04, 0x05, 0x06, 0x07, 0x08, 0x09), BootReport.keys(conversion.report))
        assertEquals(2, conversion.overflowKeys)
    }
}
