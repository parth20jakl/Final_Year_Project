package com.sitelog.app

import com.sitelog.app.data.DatabaseException
import com.sitelog.app.data.Decision
import com.sitelog.app.data.Entry
import com.sitelog.app.data.ExcelStore
import com.sitelog.app.data.Role
import com.sitelog.app.data.Sheet
import com.sitelog.app.data.Xlsx
import com.sitelog.app.security.Passwords
import com.sitelog.app.ui.screens.filterEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

class ExcelStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var clock = LocalDateTime.of(2026, 12, 1, 10, 5, 0)
    private fun database() = File(folder.root, "sitelog.xlsx")
    private fun store(file: File = database()) = ExcelStore(file) { clock }
    private fun sheets() = database().inputStream().use(Xlsx::read)

    private fun ready(): ExcelStore = store().also {
        it.addUser("ravi.kumar", "98765 43210", "Ravi Kumar", "secret-1", Role.SUPERVISOR)
    }

    private fun car(visitor: String, plate: String, decision: Decision = Decision.APPROVED) = Entry(
        plate = plate, visitorId = visitor, visitorName = "A. Sharma", decision = decision, markedBy = "ravi.kumar",
    )

    @Test
    fun signInWithIdOrPhone() {
        val s = ready()
        assertEquals("Ravi Kumar", s.signIn("RAVI.KUMAR", "secret-1")?.name)
        assertEquals("Ravi Kumar", s.signIn("9876543210", "secret-1")?.name)
        assertNull(s.signIn("ravi.kumar", "wrong-password"))
        assertNull(s.signIn("someone", "secret-1"))
        assertNull(s.signIn("", ""))
    }

    @Test
    fun passwordIsNotStored() {
        ready()
        assertFalse("secret-1" in sheets().toString())
        val hashed = Passwords.hash("secret-1")
        assertTrue(Passwords.matches("secret-1", hashed.hash, hashed.salt))
        assertFalse(Passwords.matches("secret-2", hashed.hash, hashed.salt))
        assertFalse(Passwords.matches("secret-1", "not hex", hashed.salt))
    }

    @Test
    fun duplicateAccountsAndShortPasswordsAreRefused() {
        val s = ready()
        assertThrows(IllegalArgumentException::class.java) { s.addUser("Ravi.Kumar", "", "X", "secret-2", Role.GUARD) }
        assertThrows(IllegalArgumentException::class.java) {
            s.addUser("guard", "9876543210", "X", "secret-2", Role.GUARD)
        }
        assertThrows(IllegalArgumentException::class.java) { s.addUser("guard", "", "X", "123", Role.GUARD) }
    }

    @Test
    fun switchedOffUserCannotSignInAndOneSupervisorRemains() {
        val s = ready()
        s.addUser("guard", "", "Guard", "secret-2", Role.GUARD)
        s.setUserActive("guard", false)
        assertNull(s.signIn("guard", "secret-2"))
        assertThrows(IllegalArgumentException::class.java) { s.setUserActive("ravi.kumar", false) }
    }

    @Test
    fun entriesAreNumberedDatedAndReloaded() {
        val s = ready()
        val first = s.addEntry(car("111", "MH 12 CP 5156"))
        clock = clock.plusDays(1)
        val second = s.addEntry(car("222", "GJ 01 RN 6852"))
        assertEquals(1, first.id)
        assertEquals(2, second.id)
        assertEquals("2026-12-02", second.date)
        assertEquals(listOf(2, 1), store().entries().map { it.id })
        assertEquals("10:05:00", store().entries().last().time)
    }

    @Test
    fun returningPersonIsFoundByIdOrPlate() {
        val s = ready()
        assertNull(s.history("98111", "MH 12 CP 5156"))
        s.addEntry(car("98-111", "MH 12 CP 5156"))
        s.addEntry(car("98111", "KA 01 AB 1111", Decision.REJECTED))
        val byId = s.history("98111", "")!!
        assertTrue(byId.matchedById)
        assertEquals(2, byId.visits)
        assertEquals(1, byId.approved)
        assertEquals(Decision.REJECTED, byId.last.decision)
        assertEquals("A. Sharma", byId.knownName)
        val byPlate = s.history("", "mh12cp5156")!!
        assertTrue(byPlate.matchedByPlate)
        assertFalse(byPlate.matchedById)
        assertEquals(1, byPlate.visits)
    }

    @Test
    fun visitorSheetSummarisesAndDeletingUpdatesIt() {
        val s = ready()
        val a = s.addEntry(car("111", "MH 12 CP 5156"))
        s.addEntry(car("111", "MH 12 CP 5156"))
        fun visitors() = sheets().first { it.name == "Visitors" }
        assertEquals("2", visitors().rows.single()["visits"])
        s.deleteEntries(setOf(a.id))
        assertEquals("1", visitors().rows.single()["visits"])
    }

    @Test
    fun sharedExportHasNoAccounts() {
        val s = ready()
        s.addEntry(car("111", "MH 12 CP 5156"))
        s.addEntry(car("222", "GJ 01 RN 6852"))
        val out = ByteArrayOutputStream()
        s.exportEntries(out, setOf(2))
        val exported = Xlsx.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(listOf("Entries", "Visitors"), exported.map { it.name })
        assertEquals("GJ 01 RN 6852", exported[0].rows.single()["plate_number"])
        assertEquals("222", exported[1].rows.single()["visitor_id"])
        assertFalse("password" in exported.toString())
    }

    @Test
    fun readsFileSavedByAnotherProgramAndKeepsExtraData() {
        javaClass.getResourceAsStream("/edited_elsewhere.xlsx")!!.use { it.copyTo(database().outputStream()) }
        val s = store()
        assertEquals("9876543210", s.users().single().phone)
        assertEquals("MH 12 CP 5156", s.entries().single().plate)
        s.addEntry(car("111", "GJ 01 RN 6852"))
        assertEquals("added by hand", sheets().first { it.name == "Users" }.rows.single()["notes"])
        assertEquals("keep <me> & \"this\"", sheets().first { it.name == "My notes" }.rows.single()["note"])
    }

    @Test
    fun damagedDatabaseIsNeverOverwritten() {
        database().writeText("this is not a spreadsheet")
        assertThrows(DatabaseException::class.java) { store().addEntry(car("1", "MH 12 CP 5156")) }
        assertEquals("this is not a spreadsheet", database().readText())
    }

    @Test
    fun importNeedsASupervisorAndKeepsABackup() {
        val s = ready()
        val noSupervisor = ByteArrayOutputStream()
        Xlsx.write(
            listOf(Sheet("Users", listOf("user_id"), emptyList()), Sheet("Entries", listOf("entry_id"), emptyList())),
            noSupervisor,
        )
        assertThrows(DatabaseException::class.java) {
            s.importFrom(ByteArrayInputStream(noSupervisor.toByteArray()))
        }
        assertThrows(DatabaseException::class.java) { s.importFrom(ByteArrayInputStream("junk".toByteArray())) }
        val good = ByteArrayOutputStream()
        s.backupTo(good)
        s.addEntry(car("111", "MH 12 CP 5156"))
        s.importFrom(ByteArrayInputStream(good.toByteArray()))
        assertTrue(s.entries().isEmpty())
        assertTrue(File(folder.root, "sitelog.xlsx.bak").exists())
        assertNotNull(s.signIn("ravi.kumar", "secret-1"))
    }

    @Test
    fun textThatLooksLikeAFormulaOrMarkupStaysText() {
        val s = ready()
        s.addEntry(car("007", "=1+1 <b> & \u0001"))
        val entry = s.entries().single()
        assertEquals("=1+1 <b> & ", entry.plate)
        assertEquals("007", entry.visitorId)
        // For checking the file with another spreadsheet library.
        File("build/test-output").mkdirs()
        File("build/test-output/sample.xlsx").outputStream().use { s.backupTo(it) }
    }

    @Test
    fun databaseSearchAndFilters() {
        val list = listOf(
            Entry(id = 1, date = "2026-11-20", plate = "MH 12 CP 5156", markedBy = "ravi"),
            Entry(id = 2, date = "2026-12-01", plate = "GJ 01 RN 6852", visitorName = "A. Sharma", markedBy = "vik"),
        )
        assertEquals(listOf(1), filterEntries(list, "mh12cp", null, null).map { it.id })
        assertEquals(listOf(2), filterEntries(list, "sharma", null, null).map { it.id })
        assertEquals(listOf(2), filterEntries(list, "", LocalDate.of(2026, 11, 25), null).map { it.id })
        assertEquals(listOf(1), filterEntries(list, "", null, "ravi").map { it.id })
    }
}
