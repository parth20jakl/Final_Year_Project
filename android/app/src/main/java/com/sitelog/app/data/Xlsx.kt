package com.sitelog.app.data

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/** One worksheet: the first row holds the column names, every other row is a map of column name to text. */
data class Sheet(
    val name: String,
    val columns: List<String>,
    val rows: List<Map<String, String>>,
)

/**
 * A small .xlsx reader and writer for plain text tables, so that the app needs no Office library.
 * Writing keeps values only (no formulas, no formatting beyond a bold header row).
 * Reading accepts files re-saved by Excel (shared strings, numeric cells).
 */
object Xlsx {
    private const val MAX_PART_BYTES = 20 * 1024 * 1024

    fun write(sheets: List<Sheet>, output: OutputStream) {
        require(sheets.isNotEmpty()) { "A workbook needs at least one sheet" }
        ZipOutputStream(output).use { zip ->
            fun part(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n$xml").toByteArray())
                zip.closeEntry()
            }

            val overrides = sheets.indices.joinToString("") {
                "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" " +
                    "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
            }
            part(
                "[Content_Types].xml",
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/xl/workbook.xml\" " +
                    "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                    "<Override PartName=\"/xl/styles.xml\" " +
                    "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
                    "$overrides</Types>",
            )
            part(
                "_rels/.rels",
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" " +
                    "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" " +
                    "Target=\"xl/workbook.xml\"/></Relationships>",
            )
            val sheetTags = sheets.mapIndexed { i, sheet ->
                "<sheet name=\"${escape(sheet.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>"
            }.joinToString("")
            part(
                "xl/workbook.xml",
                "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
                    "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                    "<sheets>$sheetTags</sheets></workbook>",
            )
            val sheetRels = sheets.indices.joinToString("") {
                "<Relationship Id=\"rId${it + 1}\" " +
                    "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" " +
                    "Target=\"worksheets/sheet${it + 1}.xml\"/>"
            }
            part(
                "xl/_rels/workbook.xml.rels",
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">$sheetRels" +
                    "<Relationship Id=\"rId${sheets.size + 1}\" " +
                    "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" " +
                    "Target=\"styles.xml\"/></Relationships>",
            )
            part(
                "xl/styles.xml",
                "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                    "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
                    "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
                    "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill>" +
                    "<fill><patternFill patternType=\"gray125\"/></fill></fills>" +
                    "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
                    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
                    "<cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
                    "<xf numFmtId=\"49\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyNumberFormat=\"1\"/>" +
                    "<xf numFmtId=\"49\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
                    "</cellXfs></styleSheet>",
            )
            sheets.forEachIndexed { i, sheet ->
                val body = StringBuilder()
                fun row(number: Int, values: List<String>, style: Int) {
                    body.append("<row r=\"").append(number).append("\">")
                    values.forEachIndexed { column, value ->
                        // Every cell is text: phone numbers keep leading zeros and nothing is run as a formula.
                        body.append("<c r=\"").append(columnName(column)).append(number)
                            .append("\" s=\"").append(style).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            .append(escape(value)).append("</t></is></c>")
                    }
                    body.append("</row>")
                }
                row(1, sheet.columns, 1)
                sheet.rows.forEachIndexed { r, values -> row(r + 2, sheet.columns.map { values[it].orEmpty() }, 2) }
                val widths = if (sheet.columns.isEmpty()) "" else
                    "<cols><col min=\"1\" max=\"${sheet.columns.size}\" width=\"18\" customWidth=\"1\"/></cols>"
                part(
                    "xl/worksheets/sheet${i + 1}.xml",
                    "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                        "$widths<sheetData>$body</sheetData></worksheet>",
                )
            }
        }
    }

    fun read(input: InputStream): List<Sheet> {
        val parts = HashMap<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name.endsWith(".xml") || entry.name.endsWith(".rels")) {
                    parts[entry.name] = readLimited(zip)
                }
            }
        }
        val workbook = parse(parts["xl/workbook.xml"] ?: error("Not an Excel (.xlsx) file"))
        val rels = parse(parts["xl/_rels/workbook.xml.rels"] ?: error("Workbook links are missing"))
        val targets = rels.elements("Relationship").associate { it.getAttribute("Id") to it.getAttribute("Target") }
        val shared = parts["xl/sharedStrings.xml"]?.let { bytes ->
            parse(bytes).elements("si").map { item -> item.elements("t").joinToString("") { it.textContent } }
        }.orEmpty()

        return workbook.elements("sheet").map { tag ->
            val target = targets[tag.getAttribute("r:id")] ?: error("Sheet link is missing")
            val path = if (target.startsWith("/")) target.drop(1) else "xl/$target"
            val document = parse(parts[path] ?: error("Sheet data is missing: $path"))
            val table = document.elements("row").map { row ->
                val cells = sortedMapOf<Int, String>()
                var next = 0
                row.elements("c").forEach { cell ->
                    val reference = cell.getAttribute("r")
                    val column = if (reference.isEmpty()) next else columnIndex(reference)
                    next = column + 1
                    cells[column] = cellText(cell, shared)
                }
                cells
            }
            val header = table.firstOrNull().orEmpty().filterValues { it.isNotBlank() }
            val columns = header.values.map { it.trim() }
            val rows = table.drop(1).map { cells ->
                header.entries.associate { (index, name) -> name.trim() to cells[index].orEmpty() }
            }.filter { values -> values.values.any { it.isNotBlank() } }
            Sheet(tag.getAttribute("name"), columns, rows)
        }
    }

    private fun cellText(cell: Element, shared: List<String>): String {
        val type = cell.getAttribute("t")
        if (type == "inlineStr") return cell.elements("t").joinToString("") { it.textContent }
        val raw = cell.elements("v").firstOrNull()?.textContent.orEmpty()
        return when (type) {
            "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
            "b" -> if (raw == "1") "YES" else "NO"
            "str", "e" -> raw
            else -> plainNumber(raw)
        }
    }

    /** Excel may store a typed phone number as 9.87654321E9; give back 9876543210. */
    private fun plainNumber(raw: String): String =
        raw.toBigDecimalOrNull()?.let { number ->
            if (number.compareTo(BigDecimal.ZERO) == 0) "0" else number.stripTrailingZeros().toPlainString()
        } ?: raw

    private fun readLimited(zip: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = zip.read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
            require(out.size() <= MAX_PART_BYTES) { "The Excel file is too large" }
        }
        return out.toByteArray()
    }

    private fun parse(bytes: ByteArray): Element {
        // Spreadsheet files never declare a DOCTYPE; refusing it blocks XML entity attacks from imported files.
        require(!String(bytes, Charsets.UTF_8).contains("<!DOCTYPE", ignoreCase = true)) { "Unsupported Excel file" }
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }

    private fun Element.elements(name: String): List<Element> {
        val all = getElementsByTagName("*")
        return (0 until all.length).mapNotNull { all.item(it) as? Element }
            .filter { it.tagName == name || it.tagName.endsWith(":$name") }
    }

    private fun escape(value: String): String = buildString {
        for (c in value) {
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '"' -> append("&quot;")
                c < ' ' && c != '\n' && c != '\t' -> Unit
                c == '￾' || c == '￿' -> Unit
                else -> append(c)
            }
        }
    }

    private fun columnName(index: Int): String {
        var n = index + 1
        val name = StringBuilder()
        while (n > 0) {
            n--
            name.insert(0, 'A' + n % 26)
            n /= 26
        }
        return name.toString()
    }

    private fun columnIndex(reference: String): Int =
        reference.takeWhile { it.isLetter() }.uppercase().fold(0) { total, c -> total * 26 + (c - 'A' + 1) } - 1
}
