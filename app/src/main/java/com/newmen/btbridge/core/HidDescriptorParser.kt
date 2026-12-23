package com.newmen.btbridge.core

/** Key-array input field (standard 6KRO boot-style array, report size 8 bits). */
data class ArrayKeyField(val byteOffset: Int, val count: Int, val usageOffset: Int)

/** Bitmap input field (NKRO keyboard, one bit per usage). */
data class BitmapKeyField(val bitOffset: Int, val count: Int, val firstUsage: Int)

/** Input report layout for the keyboard collection of a USB HID report descriptor. */
data class KeyboardLayout(
    val reportId: Int,
    val payloadBytes: Int,
    val modifierBitOffset: Int,
    val keyArray: ArrayKeyField?,
    val keyBitmap: BitmapKeyField?
)

/** Result of converting one report-protocol packet into a boot keyboard report. */
data class BootConversion(val report: ByteArray, val rollover: Boolean, val overflowKeys: Int)

/**
 * Small HID report descriptor parser used only as a fallback when a USB keyboard
 * interface refuses the boot protocol. It finds the keyboard application
 * collection and its modifier field plus either a key array (6KRO) or a key
 * bitmap (NKRO). The normal bridge path uses the simpler boot protocol.
 */
object HidDescriptorParser {
    private const val PAGE_GENERIC_DESKTOP = 0x01
    private const val PAGE_KEYBOARD = 0x07
    private const val USAGE_KEYBOARD = 0x06
    private const val MAX_KEY_USAGE = 0xDF // modifier usages 0xE0..0xE7 live in byte 0

    private class Candidate(val reportId: Int) {
        var modifierBitOffset = -1
        var keyArray: ArrayKeyField? = null
        var keyBitmap: BitmapKeyField? = null
        var endBit = 0
        var order = 0
    }

    fun parse(descriptor: ByteArray): KeyboardLayout? {
        val candidates = LinkedHashMap<Int, Candidate>()
        val inputBitOffsets = HashMap<Int, Int>()
        val globalStack = ArrayDeque<IntArray>()

        var usagePage = 0
        var reportSize = 0
        var reportCount = 0
        var reportId = 0
        var logicalMin = 0
        var depth = 0
        var keyboardDepth = 0

        val usages = ArrayList<Int>()
        var usageMin = -1
        var usageMax = -1
        var order = 0

        fun clearLocals() {
            usages.clear()
            usageMin = -1
            usageMax = -1
        }

        var i = 0
        while (i < descriptor.size) {
            val prefix = descriptor[i].toInt() and 0xFF
            i++
            if (prefix == 0xFE) break // Long item: not used by keyboard descriptors.
            val sizeCode = prefix and 0x03
            val dataLen = if (sizeCode == 3) 4 else sizeCode
            if (i + dataLen > descriptor.size) return null
            var raw = 0
            for (b in 0 until dataLen) raw = raw or ((descriptor[i + b].toInt() and 0xFF) shl (8 * b))
            val signed = when (dataLen) {
                1 -> raw.toByte().toInt()
                2 -> raw.toShort().toInt()
                4 -> raw
                else -> 0
            }
            i += dataLen
            val type = (prefix shr 2) and 0x03
            val tag = (prefix shr 4) and 0x0F

            when (type) {
                1 -> { // Global item
                    when (tag) {
                        0x0 -> usagePage = raw
                        0x1 -> logicalMin = signed
                        0x7 -> reportSize = raw
                        0x8 -> reportId = raw and 0xFF
                        0x9 -> reportCount = raw
                        0xA -> globalStack.addLast(intArrayOf(usagePage, reportSize, reportCount, reportId, logicalMin))
                        0xB -> globalStack.removeLastOrNull()?.let {
                            usagePage = it[0]; reportSize = it[1]; reportCount = it[2]; reportId = it[3]; logicalMin = it[4]
                        }
                    }
                }
                2 -> { // Local item
                    when (tag) {
                        0x0 -> if (usages.size < 256) usages.add(if (dataLen == 4) raw and 0xFFFF else raw)
                        0x1 -> usageMin = raw
                        0x2 -> usageMax = raw
                    }
                }
                0 -> { // Main item
                    when (tag) {
                        0xA -> { // Collection
                            depth++
                            val firstUsage = usages.firstOrNull() ?: -1
                            if (valueOf(raw) == 0x01 && usagePage == PAGE_GENERIC_DESKTOP && firstUsage == USAGE_KEYBOARD) {
                                keyboardDepth = depth
                            }
                            clearLocals()
                        }
                        0xC -> { // End Collection
                            if (keyboardDepth == depth) keyboardDepth = 0
                            if (depth > 0) depth--
                            clearLocals()
                        }
                        0x8 -> { // Input
                            val bits = reportSize * reportCount
                            val start = inputBitOffsets[reportId] ?: 0
                            val end = start + bits
                            if (bits > 0) inputBitOffsets[reportId] = end

                            if (keyboardDepth != 0 && bits > 0 && usagePage == PAGE_KEYBOARD) {
                                val constant = (raw and 0x01) != 0
                                val variable = (raw and 0x02) != 0
                                if (!constant) {
                                    val cand = candidates.getOrPut(reportId) { Candidate(reportId) }
                                    val first = if (usageMin >= 0) usageMin else usages.firstOrNull() ?: -1
                                    val last = if (usageMax >= 0) usageMax else usages.lastOrNull() ?: first
                                    if (cand.modifierBitOffset < 0 && variable && reportSize == 1 && reportCount == 8 &&
                                        first == 0xE0 && last == 0xE7
                                    ) {
                                        cand.modifierBitOffset = start
                                        cand.endBit = maxOf(cand.endBit, end)
                                    } else if (!variable && reportSize == 8 && reportCount in 1..32 &&
                                        first >= 0 && start % 8 == 0 && cand.keyArray == null
                                    ) {
                                        cand.keyArray = ArrayKeyField(start / 8, reportCount, first - logicalMin)
                                        if (cand.order == 0) cand.order = ++order
                                        cand.endBit = maxOf(cand.endBit, end)
                                    } else if (variable && reportSize == 1 && reportCount >= 4 && first >= 0 && cand.keyBitmap == null) {
                                        // Keep up to 256 usages so a bitmap that also carries the modifier
                                        // usages 0xE0..0xE7 does not lose the GUI/Alt/Ctrl bits.
                                        cand.keyBitmap = BitmapKeyField(start, minOf(reportCount, 0x100), first)
                                        if (cand.order == 0) cand.order = ++order
                                        cand.endBit = maxOf(cand.endBit, end)
                                    }
                                }
                            }
                            clearLocals()
                        }
                        0x9, 0xB -> clearLocals() // Output / Feature: separate report streams.
                        else -> clearLocals()
                    }
                }
            }
        }

        val usable = candidates.values.filter { it.keyArray != null || it.keyBitmap != null }
        if (usable.isEmpty()) return null
        // Prefer a full bitmap (NKRO) when one exists; otherwise the largest array.
        val best = usable.sortedWith(
            compareByDescending<Candidate> { it.keyBitmap != null }
                .thenByDescending { (it.keyBitmap?.count ?: 0) + (it.keyArray?.count ?: 0) * 8 }
                .thenBy { it.order }
        ).first()
        val payloadBytes = ((best.endBit + 7) / 8).coerceAtLeast(1)
        return KeyboardLayout(
            reportId = best.reportId,
            payloadBytes = payloadBytes,
            modifierBitOffset = best.modifierBitOffset,
            keyArray = best.keyArray,
            keyBitmap = best.keyBitmap
        )
    }

    /** Converts a raw report-protocol packet to an 8-byte boot report. Returns null if malformed. */
    fun toBootReport(layout: KeyboardLayout, raw: ByteArray, length: Int = raw.size): BootConversion? {
        var base = 0
        if (layout.reportId != 0) {
            if (length < 1 || (raw[0].toInt() and 0xFF) != layout.reportId) return null
            base = 1
        }
        if (length - base < layout.payloadBytes) return null

        val out = ByteArray(Hid.REPORT_SIZE)
        if (layout.modifierBitOffset >= 0) {
            var mods = 0
            for (b in 0 until 8) {
                if (bitAt(raw, base, layout.modifierBitOffset + b, length)) mods = mods or (1 shl b)
            }
            out[0] = mods.toByte()
        }

        var rollover = false
        var overflow = 0
        var slot = 2
        val array = layout.keyArray
        if (array != null) {
            for (n in 0 until array.count) {
                val pos = base + array.byteOffset + n
                if (pos >= length) return null
                val value = raw[pos].toInt() and 0xFF
                if (value == 0) continue
                val usage = value + array.usageOffset
                if (usage in 1..3) {
                    rollover = true
                    continue
                }
                if (usage < 4 || usage > MAX_KEY_USAGE) continue
                if (slot < Hid.REPORT_SIZE) out[slot++] = usage.toByte() else overflow++
            }
        } else {
            val bitmap = layout.keyBitmap ?: return null
            var mods = out[0].toInt() and 0xFF
            for (n in 0 until bitmap.count) {
                if (!bitAt(raw, base, bitmap.bitOffset + n, length)) continue
                val usage = bitmap.firstUsage + n
                // A combined NKRO bitmap can include the modifier usages 0xE0..0xE7.
                // Map them to the boot modifier byte so Left/Right GUI and all other
                // modifiers are forwarded instead of being dropped.
                if (usage in Hid.USAGE_LCTRL..Hid.USAGE_RGUI) {
                    mods = mods or (1 shl (usage - Hid.USAGE_LCTRL))
                    continue
                }
                if (usage < 4 || usage > MAX_KEY_USAGE) continue
                if (slot < Hid.REPORT_SIZE) out[slot++] = usage.toByte() else overflow++
            }
            out[0] = mods.toByte()
        }
        if (rollover) for (k in 2 until Hid.REPORT_SIZE) out[k] = 0
        return BootConversion(out, rollover, overflow)
    }

    private fun valueOf(raw: Int): Int = raw and 0xFF

    private fun bitAt(data: ByteArray, base: Int, bitIndex: Int, length: Int): Boolean {
        val pos = base + (bitIndex ushr 3)
        if (pos >= length || bitIndex < 0) return false
        return ((data[pos].toInt() ushr (bitIndex and 7)) and 1) != 0
    }
}
