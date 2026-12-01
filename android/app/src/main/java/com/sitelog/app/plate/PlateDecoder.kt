package com.sitelog.app.plate

import org.json.JSONObject

enum class DecodeStatus { VALID, OFFICE_UNKNOWN, CORRECTED, UNRECOGNISED }

data class DecodedPlate(
    val rawText: String,
    /** Spaced form for display, or the cleaned text when the plate is not recognised. */
    val plate: String,
    val status: DecodeStatus,
    val state: String = "",
    val rtoCode: String = "",
    val rtoOffice: String = "",
    val series: String = "",
    val number: String = "",
    val note: String = "",
)

/** Lookup tables from configs/plate_codes.json. */
class PlateCodes(
    val states: Map<String, String>,
    val offices: Map<String, Map<String, String>>,
    private val aliases: Map<String, String>,
) {
    fun office(state: String, code: String): String? = offices[aliases[state] ?: state]?.get(code)

    companion object {
        fun parse(json: String): PlateCodes {
            val root = JSONObject(json)
            fun strings(o: JSONObject?): Map<String, String> =
                o?.keys()?.asSequence()?.associateWith { o.getString(it) }.orEmpty()
            val rto = root.getJSONObject("rto")
            return PlateCodes(
                states = strings(root.getJSONObject("states")) +
                    strings(root.optJSONObject("old_state_codes_still_on_road")),
                offices = rto.keys().asSequence().associateWith { strings(rto.getJSONObject(it)) },
                aliases = strings(root.optJSONObject("rto_aliases")),
            )
        }
    }
}

/**
 * Turns plate text into state, RTO office, series and number (spec: docs/plate_decoding.md).
 * It never invents a missing character and never guesses a state.
 */
class PlateDecoder(private val codes: PlateCodes) {

    fun decode(raw: String): DecodedPlate {
        val text = normalise(raw)
        bharat(raw, text)?.let { return it }
        special(raw, text)?.let { return it }
        exact(raw, text)?.let { return it }
        corrected(raw, text)?.let { return it }
        return DecodedPlate(raw, text, DecodeStatus.UNRECOGNISED, note = "Check the number and edit it if needed.")
    }

    fun normalise(raw: String): String {
        val tokens = raw.uppercase().split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() && it != "IND" }
        val joined = tokens.joinToString("")
        // The blue "IND" band is sometimes read as a prefix of the first word.
        return if (joined.startsWith("IND") && joined.length > 8 && joined.substring(3, 5) in codes.states) {
            joined.drop(3)
        } else {
            joined
        }
    }

    private fun bharat(raw: String, text: String): DecodedPlate? {
        val m = Regex("^(\\d{2})BH(\\d{4})([A-Z]{1,2})$").matchEntire(text) ?: return null
        val (year, number, series) = m.destructured
        return DecodedPlate(
            raw, "$year BH $number $series", DecodeStatus.VALID, state = "Bharat series", series = series,
            number = number, note = "Registered in 20$year. Not tied to a state.",
        )
    }

    private fun special(raw: String, text: String): DecodedPlate? {
        val temporary = Regex("^([A-Z]{2})(\\d{1,2})(TC|TEMP|TR)(\\d{1,5})$").matchEntire(text)
        if (temporary != null) {
            val (code, rto, kind, number) = temporary.destructured
            val state = codes.states[code] ?: return null
            val office = rto.padStart(2, '0')
            return DecodedPlate(
                raw, "$code $office $kind $number", DecodeStatus.VALID, state = state, rtoCode = "$code$office",
                rtoOffice = codes.office(code, office).orEmpty(), number = number,
                note = "Special registration (temporary or trade).",
            )
        }
        if (Regex("^\\d{1,3}(CD|CC|UN)\\d{1,4}$").matches(text)) {
            return DecodedPlate(raw, text, DecodeStatus.VALID, note = "Special registration (diplomatic).")
        }
        return null
    }

    private fun exact(raw: String, text: String): DecodedPlate? {
        if (text.startsWith("DL")) delhi(raw, text)?.let { return it }
        val m = STANDARD.matchEntire(text) ?: return null
        val (code, rto, series, number) = m.destructured
        if (code !in codes.states) return null
        return build(raw, code, rto, series, number)
    }

    /** Delhi: district digits, then a vehicle category letter, then the series. */
    private fun delhi(raw: String, text: String): DecodedPlate? {
        val m = Regex("^DL(\\d{1,2})([A-Z])([A-Z]{0,3})(\\d{1,4})$").matchEntire(text) ?: return null
        val (district, category, series, number) = m.destructured
        val code = district.padStart(2, '0')
        val office = codes.office("DL", code)
        return DecodedPlate(
            raw, listOf("DL", district, category + series, number).filter { it.isNotEmpty() }.joinToString(" "),
            if (office == null) DecodeStatus.OFFICE_UNKNOWN else DecodeStatus.VALID,
            state = codes.states.getValue("DL"), rtoCode = "DL$code", rtoOffice = office.orEmpty(),
            series = series, number = number, note = "Delhi vehicle category: $category.",
        )
    }

    private fun build(raw: String, code: String, rto: String, series: String, number: String): DecodedPlate {
        val padded = rto.padStart(2, '0')
        val office = codes.office(code, padded)
        return DecodedPlate(
            raw, listOf(code, padded, series, number).filter { it.isNotEmpty() }.joinToString(" "),
            if (office == null) DecodeStatus.OFFICE_UNKNOWN else DecodeStatus.VALID,
            state = codes.states.getValue(code), rtoCode = "$code$padded", rtoOffice = office.orEmpty(),
            series = series, number = number,
        )
    }

    /**
     * Repairs look-alike characters only where the position fixes whether it is a letter or a digit.
     * Applies when exactly one reading needs the fewest changes (at most two); otherwise nothing is guessed.
     */
    private fun corrected(raw: String, text: String): DecodedPlate? {
        if (text.length !in 6..11) return null
        data class Candidate(val parts: List<String>, val changes: Int)

        val found = mutableListOf<Candidate>()
        for (rtoLength in listOf(2, 1)) {
            for (numberLength in listOf(4, 3, 2, 1)) {
                val seriesLength = text.length - 2 - rtoLength - numberLength
                if (seriesLength !in 0..3) continue
                // A short number is only believable when the full four digits cannot be read.
                if (numberLength < 4 && found.isNotEmpty()) continue
                val code = text.substring(0, 2)
                val rto = text.substring(2, 2 + rtoLength)
                val series = text.substring(2 + rtoLength, 2 + rtoLength + seriesLength)
                val number = text.takeLast(numberLength)
                val parts = listOf(
                    fix(code, TO_LETTER, Char::isLetter), fix(rto, TO_DIGIT, Char::isDigit),
                    fix(series, TO_LETTER, Char::isLetter), fix(number, TO_DIGIT, Char::isDigit),
                )
                if (parts.any { it == null }) continue
                val fixed = parts.map { it!! }
                if (fixed[0] !in codes.states) continue
                val changes = fixed.joinToString("").indices.count { fixed.joinToString("")[it] != text[it] }
                if (changes in 1..2) found += Candidate(fixed, changes)
            }
        }
        val fewest = found.minOfOrNull { it.changes } ?: return null
        val best = found.filter { it.changes == fewest }.distinctBy { it.parts }
        if (best.size != 1) return null
        val (code, rto, series, number) = best.single().parts
        return build(raw, code, rto, series, number)
            .copy(status = DecodeStatus.CORRECTED, note = "Look-alike characters were corrected. Please verify.")
    }

    private fun fix(part: String, table: Map<Char, Char>, ok: (Char) -> Boolean): String? {
        val out = part.map { if (ok(it)) it else table[it] ?: return null }
        return out.joinToString("")
    }

    private companion object {
        val STANDARD = Regex("^([A-Z]{2})(\\d{1,2})([A-Z]{0,3})(\\d{1,4})$")
        val TO_LETTER = mapOf('0' to 'O', '1' to 'I', '2' to 'Z', '5' to 'S', '8' to 'B')
        val TO_DIGIT = mapOf('O' to '0', 'D' to '0', 'Q' to '0', 'I' to '1', 'L' to '1', 'Z' to '2', 'S' to '5', 'B' to '8')
    }
}
