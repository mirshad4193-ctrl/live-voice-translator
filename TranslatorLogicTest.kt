package com.example

import com.example.model.CallRoomStatus
import com.example.model.LanguageCatalog
import com.example.ui.components.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslatorLogicTest {

    @Test
    fun languageCatalog_findsByExactAndBaseTag() {
        val spanish = LanguageCatalog.findByBcp47("es-ES")
        assertEquals("ES", spanish.code)
        assertEquals("Spanish", spanish.englishName)

        val hindiFallback = LanguageCatalog.findByBcp47("hi-Latn")
        assertEquals("HI", hindiFallback.code)

        val unknown = LanguageCatalog.findByBcp47("xx-YY")
        assertEquals(LanguageCatalog.defaultPersonA.bcp47, unknown.bcp47)
    }

    @Test
    fun languageCatalog_hasUniqueBcp47AndMlKitCodes() {
        val bcp47s = LanguageCatalog.supported.map { it.bcp47 }
        val mlKitCodes = LanguageCatalog.supported.map { it.mlKitCode }
        assertEquals(bcp47s.size, bcp47s.toSet().size)
        assertEquals(mlKitCodes.size, mlKitCodes.toSet().size)
        assertTrue(LanguageCatalog.supported.size >= 15)
    }

    @Test
    fun callRoomStatus_parsesSafelyWithFallback() {
        assertEquals(CallRoomStatus.WAITING, CallRoomStatus.fromWire("waiting"))
        assertEquals(CallRoomStatus.CONNECTING, CallRoomStatus.fromWire("connecting"))
        assertEquals(CallRoomStatus.ACTIVE, CallRoomStatus.fromWire("active"))
        assertEquals(CallRoomStatus.ENDED, CallRoomStatus.fromWire("ended"))
        assertEquals(CallRoomStatus.WAITING, CallRoomStatus.fromWire("unknown_future_value"))
        assertEquals(CallRoomStatus.WAITING, CallRoomStatus.fromWire(null))
    }

    @Test
    fun formatDuration_formatsMinutesAndSeconds() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("00:09", formatDuration(9))
        assertEquals("01:05", formatDuration(65))
        assertEquals("12:34", formatDuration(754))
    }
}
