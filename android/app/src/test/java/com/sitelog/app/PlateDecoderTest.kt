package com.sitelog.app

import com.sitelog.app.plate.DecodeStatus
import com.sitelog.app.plate.PlateCodes
import com.sitelog.app.plate.PlateDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlateDecoderTest {
    private val decoder = PlateDecoder(PlateCodes.parse(File("../../configs/plate_codes.json").readText()))

    @Test
    fun standardPlate() {
        val p = decoder.decode("MH12CP5156")
        assertEquals(DecodeStatus.VALID, p.status)
        assertEquals("MH 12 CP 5156", p.plate)
        assertEquals("Maharashtra", p.state)
        assertEquals("MH12", p.rtoCode)
        assertTrue(p.rtoOffice, "Pune" in p.rtoOffice)
        assertEquals("CP", p.series)
        assertEquals("5156", p.number)
    }

    @Test
    fun spacingCaseDotsAndIndBandAreIgnored() {
        for (text in listOf("mh 12 cp 5156", "IND MH12 CP-5156", "MH.12.CP.5156", "INDMH12CP5156")) {
            assertEquals(text, "MH 12 CP 5156", decoder.decode(text).plate)
        }
    }

    @Test
    fun shortNumberAndSingleDigitOffice() {
        val p = decoder.decode("KL 7 BZ 99")
        assertEquals("KL07", p.rtoCode)
        assertEquals("BZ", p.series)
        assertEquals("99", p.number)
    }

    @Test
    fun delhiCategoryLetter() {
        val p = decoder.decode("DL 3C AB 1234")
        assertEquals("DL03", p.rtoCode)
        assertEquals("AB", p.series)
        assertEquals("1234", p.number)
        assertTrue(p.note, p.note.endsWith("C."))
    }

    @Test
    fun bharatAndTemporarySeries() {
        assertEquals("Bharat series", decoder.decode("22BH1234AA").state)
        val t = decoder.decode("MH14TC206")
        assertEquals("Maharashtra", t.state)
        assertTrue(t.note, "Special" in t.note)
    }

    @Test
    fun oldStateCodeUsesNewOfficeTable() {
        val p = decoder.decode("OR05AL3759")
        assertEquals("Odisha", p.state)
        assertEquals(DecodeStatus.VALID, p.status)
    }

    @Test
    fun unknownOfficeIsReportedNotGuessed() {
        val p = decoder.decode("MH99AB1234")
        assertEquals(DecodeStatus.OFFICE_UNKNOWN, p.status)
        assertEquals("", p.rtoOffice)
    }

    @Test
    fun lookAlikesAreCorrectedAndFlagged() {
        val state = decoder.decode("0D02BE8497")
        assertEquals(DecodeStatus.CORRECTED, state.status)
        assertEquals("OD 02 BE 8497", state.plate)
        assertEquals("0D02BE8497", state.rawText)
        assertEquals("MH 12 CP 5156", decoder.decode("MH12CP51S6").plate)
    }

    @Test
    fun nonsenseStaysUnrecognised() {
        for (text in listOf("", "HELLO", "XX12AB1234", "SCORPIO", "9035132547")) {
            assertEquals(text, DecodeStatus.UNRECOGNISED, decoder.decode(text).status)
        }
    }
}
