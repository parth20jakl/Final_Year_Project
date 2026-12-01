package com.sitelog.app.data

import com.sitelog.app.security.Passwords
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class Role { SUPERVISOR, GUARD }

enum class Decision { APPROVED, REJECTED }

data class User(val userId: String, val phone: String, val name: String, val role: Role, val active: Boolean)

data class Entry(
    val id: Int = 0,
    val date: String = "",
    val time: String = "",
    val location: String = "",
    val direction: String = "",
    val plate: String = "",
    val state: String = "",
    val rtoCode: String = "",
    val rtoOffice: String = "",
    val series: String = "",
    val number: String = "",
    val decodeStatus: String = "",
    val rawText: String = "",
    val detectionConfidence: String = "",
    val ocrConfidence: String = "",
    val model: String = "",
    val imageFile: String = "",
    val decision: Decision = Decision.APPROVED,
    val markedBy: String = "",
    val visitorId: String = "",
    val visitorName: String = "",
)

/** What the file already knows about a person (phone or ID) or a plate that has arrived again. */
data class History(
    val matchedById: Boolean,
    val matchedByPlate: Boolean,
    val visits: Int,
    val approved: Int,
    val rejected: Int,
    val last: Entry,
    val knownName: String,
)

class DatabaseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The database is one Excel workbook with the sheets Users, Entries and Visitors.
 * Every change rewrites the file through a temporary copy and keeps the previous version as .bak.
 * Extra sheets and columns added by hand in Excel are preserved (cell formatting is not).
 */
class ExcelStore(
    private val file: File,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    private val backup = File(file.parentFile, file.name + ".bak")

    // ---- users --------------------------------------------------------------------------------------------

    @Synchronized
    fun users(): List<User> = sheet(load(), USERS).rows.map(::toUser)

    @Synchronized
    fun hasUsers(): Boolean = users().any { it.active }

    /** The login may be the user ID or the phone number. Returns null when it does not match. */
    @Synchronized
    fun signIn(login: String, password: String): User? {
        val key = key(login)
        if (key.isEmpty()) return null
        val row = sheet(load(), USERS).rows.firstOrNull {
            key(it["user_id"]) == key || key(it["phone"]) == key
        } ?: return null
        val user = toUser(row)
        val ok = Passwords.matches(password, row["password_hash"].orEmpty(), row["password_salt"].orEmpty())
        return if (ok && user.active) user else null
    }

    @Synchronized
    fun addUser(userId: String, phone: String, name: String, password: String, role: Role): User {
        require(userId.isNotBlank()) { "Enter a user ID." }
        require(name.isNotBlank()) { "Enter the name." }
        require(password.length >= Passwords.MIN_LENGTH) { "Use at least ${Passwords.MIN_LENGTH} characters." }
        val book = load()
        val users = sheet(book, USERS)
        val taken = users.rows.flatMap { listOf(key(it["user_id"]), key(it["phone"])) }.filter { it.isNotEmpty() }
        require(key(userId) !in taken && (phone.isBlank() || key(phone) !in taken)) {
            "That user ID or phone number is already registered."
        }
        val hashed = Passwords.hash(password)
        val row = mapOf(
            "user_id" to userId.trim(), "phone" to phone.trim(), "name" to name.trim(), "role" to role.name,
            "password_hash" to hashed.hash, "password_salt" to hashed.salt, "active" to "YES",
            "created_at" to STAMP.format(now()),
        )
        save(replace(book, users.copy(rows = users.rows + row)))
        return toUser(row)
    }

    @Synchronized
    fun setUserActive(userId: String, active: Boolean) {
        val book = load()
        val users = sheet(book, USERS)
        val rows = users.rows.map {
            if (key(it["user_id"]) == key(userId)) it + ("active" to if (active) "YES" else "NO") else it
        }
        require(rows.any { toUser(it).let { u -> u.active && u.role == Role.SUPERVISOR } }) {
            "At least one supervisor must stay active."
        }
        save(replace(book, users.copy(rows = rows)))
    }

    // ---- entries ------------------------------------------------------------------------------------------

    /** Newest first. */
    @Synchronized
    fun entries(): List<Entry> = sheet(load(), ENTRIES).rows.map(::toEntry).sortedByDescending { it.id }

    /** Stores the entry with a new number, the current date and time, and updates the visitor summary. */
    @Synchronized
    fun addEntry(entry: Entry): Entry {
        val book = load()
        val sheet = sheet(book, ENTRIES)
        val moment = now()
        val saved = entry.copy(
            id = (sheet.rows.maxOfOrNull { it["entry_id"]?.toIntOrNull() ?: 0 } ?: 0) + 1,
            date = DATE.format(moment),
            time = TIME.format(moment),
        )
        val entries = sheet.copy(rows = sheet.rows + toRow(saved))
        var next = replace(book, entries)
        next = replace(next, visitors(sheet(next, VISITORS), entries.rows.map(::toEntry)))
        save(next)
        return saved
    }

    @Synchronized
    fun deleteEntries(ids: Set<Int>) {
        val book = load()
        val sheet = sheet(book, ENTRIES)
        val entries = sheet.copy(rows = sheet.rows.filterNot { (it["entry_id"]?.toIntOrNull() ?: -1) in ids })
        var next = replace(book, entries)
        next = replace(next, visitors(sheet(next, VISITORS), entries.rows.map(::toEntry)))
        save(next)
    }

    /** Earlier entries for the same phone/ID or the same plate. */
    @Synchronized
    fun history(visitorId: String, plate: String): History? {
        val id = key(visitorId)
        val car = key(plate)
        val all = entries()
        val byId = if (id.isEmpty()) emptyList() else all.filter { key(it.visitorId) == id }
        val byPlate = if (car.isEmpty()) emptyList() else all.filter { key(it.plate) == car }
        val matches = (byId + byPlate).distinctBy { it.id }.sortedByDescending { it.id }
        if (matches.isEmpty()) return null
        return History(
            matchedById = byId.isNotEmpty(),
            matchedByPlate = byPlate.isNotEmpty(),
            visits = matches.size,
            approved = matches.count { it.decision == Decision.APPROVED },
            rejected = matches.count { it.decision == Decision.REJECTED },
            last = matches.first(),
            knownName = (byId.ifEmpty { matches }).firstOrNull { it.visitorName.isNotBlank() }?.visitorName.orEmpty(),
        )
    }

    // ---- files --------------------------------------------------------------------------------------------

    /** Entries and visitors only, for sharing: no user accounts or password hashes. */
    @Synchronized
    fun exportEntries(output: OutputStream, ids: Set<Int>? = null) {
        val book = load()
        val sheet = sheet(book, ENTRIES)
        val rows = sheet.rows.filter { ids == null || (it["entry_id"]?.toIntOrNull() ?: -1) in ids }
        val chosen = sheet.copy(rows = rows)
        Xlsx.write(listOf(chosen, visitors(Sheet(VISITORS, VISITOR_COLUMNS, emptyList()), rows.map(::toEntry))), output)
    }

    /** The whole database, including the user sheet. */
    @Synchronized
    fun backupTo(output: OutputStream) = Xlsx.write(load(), output)

    /** Replaces the database with an edited workbook after checking that someone can still sign in. */
    @Synchronized
    fun importFrom(input: InputStream) {
        val sheets = try {
            Xlsx.read(input)
        } catch (e: Exception) {
            throw DatabaseException("This is not a readable Excel (.xlsx) file.", e)
        }
        val users = sheets.firstOrNull { it.name == USERS }
            ?: throw DatabaseException("The file has no \"$USERS\" sheet.")
        if (sheets.none { it.name == ENTRIES }) throw DatabaseException("The file has no \"$ENTRIES\" sheet.")
        val usable = users.rows.any {
            val u = toUser(it)
            u.active && u.role == Role.SUPERVISOR && !it["password_hash"].isNullOrBlank()
        }
        if (!usable) throw DatabaseException("The file has no active supervisor who can sign in.")
        save(withDefaults(sheets))
    }

    private fun load(): List<Sheet> {
        if (!file.exists()) {
            if (backup.exists()) throw DatabaseException("The database file is missing but a backup exists.")
            return withDefaults(emptyList())
        }
        return try {
            withDefaults(file.inputStream().buffered().use(Xlsx::read))
        } catch (e: Exception) {
            // Never overwrite a file that cannot be read.
            throw DatabaseException("The database file could not be read.", e)
        }
    }

    private fun save(sheets: List<Sheet>) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, file.name + ".tmp")
        temporary.outputStream().use { stream ->
            Xlsx.write(sheets, stream.buffered())
        }
        if (file.exists()) Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun withDefaults(sheets: List<Sheet>): List<Sheet> {
        val result = sheets.toMutableList()
        for ((name, columns) in listOf(USERS to USER_COLUMNS, ENTRIES to ENTRY_COLUMNS, VISITORS to VISITOR_COLUMNS)) {
            val index = result.indexOfFirst { it.name == name }
            if (index < 0) {
                result += Sheet(name, columns, emptyList())
            } else {
                val have = result[index].columns
                result[index] = result[index].copy(columns = have + columns.filterNot { it in have })
            }
        }
        return result
    }

    private fun sheet(book: List<Sheet>, name: String) = book.first { it.name == name }

    private fun replace(book: List<Sheet>, sheet: Sheet) = book.map { if (it.name == sheet.name) sheet else it }

    private fun visitors(sheet: Sheet, entries: List<Entry>): Sheet {
        val rows = entries.filter { it.visitorId.isNotBlank() }.groupBy { key(it.visitorId) }.values.map { visits ->
            val last = visits.maxBy { it.id }
            mapOf(
                "visitor_id" to last.visitorId,
                "name" to visits.sortedByDescending { it.id }.firstOrNull { it.visitorName.isNotBlank() }
                    ?.visitorName.orEmpty(),
                "last_plate" to last.plate,
                "visits" to visits.size.toString(),
                "approved_visits" to visits.count { it.decision == Decision.APPROVED }.toString(),
                "last_visit" to "${last.date} ${last.time}",
                "last_decision" to last.decision.name,
                "last_marked_by" to last.markedBy,
            )
        }
        return sheet.copy(rows = rows)
    }

    private fun toUser(row: Map<String, String>) = User(
        userId = row["user_id"].orEmpty(),
        phone = row["phone"].orEmpty(),
        name = row["name"].orEmpty(),
        role = if (row["role"].equals(Role.SUPERVISOR.name, ignoreCase = true)) Role.SUPERVISOR else Role.GUARD,
        active = !row["active"].equals("NO", ignoreCase = true),
    )

    private fun toEntry(row: Map<String, String>) = Entry(
        id = row["entry_id"]?.toIntOrNull() ?: 0,
        date = row["date"].orEmpty(),
        time = row["time"].orEmpty(),
        location = row["location"].orEmpty(),
        direction = row["direction"].orEmpty(),
        plate = row["plate_number"].orEmpty(),
        state = row["state"].orEmpty(),
        rtoCode = row["rto_code"].orEmpty(),
        rtoOffice = row["rto_office"].orEmpty(),
        series = row["series"].orEmpty(),
        number = row["number"].orEmpty(),
        decodeStatus = row["status"].orEmpty(),
        rawText = row["raw_ocr_text"].orEmpty(),
        detectionConfidence = row["detection_confidence"].orEmpty(),
        ocrConfidence = row["ocr_confidence"].orEmpty(),
        model = row["model"].orEmpty(),
        imageFile = row["image_file"].orEmpty(),
        decision = if (row["decision"].equals(Decision.REJECTED.name, ignoreCase = true)) {
            Decision.REJECTED
        } else {
            Decision.APPROVED
        },
        markedBy = row["marked_by"].orEmpty(),
        visitorId = row["visitor_id"].orEmpty(),
        visitorName = row["visitor_name"].orEmpty(),
    )

    private fun toRow(e: Entry) = mapOf(
        "entry_id" to e.id.toString(), "date" to e.date, "time" to e.time, "location" to e.location,
        "direction" to e.direction, "plate_number" to e.plate, "state" to e.state, "rto_code" to e.rtoCode,
        "rto_office" to e.rtoOffice, "series" to e.series, "number" to e.number, "status" to e.decodeStatus,
        "raw_ocr_text" to e.rawText, "detection_confidence" to e.detectionConfidence,
        "ocr_confidence" to e.ocrConfidence, "model" to e.model, "image_file" to e.imageFile,
        "decision" to e.decision.name, "marked_by" to e.markedBy, "visitor_id" to e.visitorId,
        "visitor_name" to e.visitorName,
    )

    /** Compare IDs, phone numbers and plates without spaces, punctuation or letter case. */
    private fun key(value: String?) = value.orEmpty().filter { it.isLetterOrDigit() }.lowercase()

    companion object {
        const val USERS = "Users"
        const val ENTRIES = "Entries"
        const val VISITORS = "Visitors"
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val USER_COLUMNS = listOf(
            "user_id", "phone", "name", "role", "password_hash", "password_salt", "active", "created_at",
        )
        private val ENTRY_COLUMNS = listOf(
            "entry_id", "date", "time", "location", "direction", "plate_number", "state", "rto_code", "rto_office",
            "series", "number", "status", "raw_ocr_text", "detection_confidence", "ocr_confidence", "model",
            "image_file", "decision", "marked_by", "visitor_id", "visitor_name",
        )
        private val VISITOR_COLUMNS = listOf(
            "visitor_id", "name", "last_plate", "visits", "approved_visits", "last_visit", "last_decision",
            "last_marked_by",
        )
    }
}
