package com.sitelog.app

import android.app.Application
import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sitelog.app.data.Decision
import com.sitelog.app.data.Entry
import com.sitelog.app.data.ExcelStore
import com.sitelog.app.data.Role
import com.sitelog.app.data.User
import com.sitelog.app.plate.PlateCodes
import com.sitelog.app.plate.PlateDecoder
import com.sitelog.app.settings.AppSettings
import com.sitelog.app.settings.SettingsStore
import com.sitelog.app.ui.screens.ReviewState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
private const val MAX_IMAGE_BYTES = 30L * 1024 * 1024

data class UiState(
    /** null while the database is being opened. */
    val needsSetup: Boolean? = null,
    val user: User? = null,
    val busy: Boolean = false,
    val authError: String? = null,
    val databaseError: String? = null,
    val entries: List<Entry>? = null,
    val users: List<User> = emptyList(),
    val usersAdded: Int = 0,
    val userError: String? = null,
    val dataMessage: String? = null,
    val dataError: String? = null,
    val review: ReviewState = ReviewState(),
    /** One-time requests handled by the activity. */
    val share: Uri? = null,
    val toast: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val context: Context get() = getApplication()
    private val store = ExcelStore(File(context.filesDir, "sitelog.xlsx"))
    private val settingsStore = SettingsStore(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
    private val decoder = PlateDecoder(
        PlateCodes.parse(context.assets.open("plate_codes.json").bufferedReader().use { it.readText() }),
    )
    private val captures = File(context.filesDir, "captures")
    private var imageFile: File? = null
    private var historyJob: Job? = null
    /** The driver name filled in from an earlier visit, so that it is replaced when the ID changes. */
    private var filledName = ""

    var ui by mutableStateOf(UiState())
        private set
    var settings by mutableStateOf(settingsStore.load())
        private set

    init {
        openDatabase()
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    /** Runs a database or file task and reports a readable message if it fails. */
    private fun task(onError: (String) -> Unit, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e.message ?: "Something went wrong.")
        }
    }

    private fun openDatabase() = task({ ui = ui.copy(needsSetup = false, authError = it, databaseError = it) }) {
        val hasUsers = io { store.hasUsers() }
        ui = ui.copy(needsSetup = !hasUsers, databaseError = null)
    }

    // ---- accounts -------------------------------------------------------------------------------------

    fun createSupervisor(userId: String, phone: String, name: String, password: String) {
        ui = ui.copy(busy = true, authError = null)
        task({ ui = ui.copy(busy = false, authError = it) }) {
            val user = io { store.addUser(userId, phone, name, password, Role.SUPERVISOR) }
            ui = ui.copy(busy = false, needsSetup = false, user = user)
            reload()
        }
    }

    fun signIn(login: String, password: String) {
        ui = ui.copy(busy = true, authError = null)
        task({ ui = ui.copy(busy = false, authError = it) }) {
            val user = io { store.signIn(login, password) }
            ui = if (user == null) {
                ui.copy(busy = false, authError = "Incorrect user ID, phone number or password. Try again.")
            } else {
                ui.copy(busy = false, user = user)
            }
            if (user != null) reload()
        }
    }

    fun signOut() {
        discardReview()
        ui = UiState(needsSetup = false)
        openDatabase()
    }

    fun addUser(userId: String, phone: String, name: String, password: String, role: Role) {
        if (ui.user?.role != Role.SUPERVISOR) return
        task({ ui = ui.copy(userError = it) }) {
            io { store.addUser(userId, phone, name, password, role) }
            ui = ui.copy(userError = null, usersAdded = ui.usersAdded + 1, toast = "$name can now sign in.")
            reload()
        }
    }

    fun setUserActive(userId: String, active: Boolean) {
        if (ui.user?.role != Role.SUPERVISOR) return
        task({ ui = ui.copy(userError = it) }) {
            io { store.setUserActive(userId, active) }
            ui = ui.copy(userError = null)
            reload()
        }
    }

    fun reload() {
        task({ ui = ui.copy(databaseError = it, entries = emptyList()) }) {
            val (entries, users) = io { store.entries() to store.users() }
            ui = ui.copy(entries = entries, users = users, databaseError = null)
        }
    }

    fun updateSettings(value: AppSettings) {
        settings = value
        settingsStore.save(value)
    }

    // ---- review ---------------------------------------------------------------------------------------

    /** The file the system camera writes into. */
    fun cameraTarget(): Uri {
        val file = cameraFile()
        file.parentFile?.mkdirs()
        file.delete()
        return uriFor(file)
    }

    fun lastCameraTarget(): Uri = uriFor(cameraFile())

    private fun cameraFile() = File(context.cacheDir, "share/capture.jpg")

    /** Starts a new entry, optionally with a photo that is copied into the app's own storage. */
    fun startReview(photo: Uri?, onReady: () -> Unit) {
        val user = ui.user ?: return
        discardReview()
        task({ ui = ui.copy(toast = it) }) {
            var preview: ImageBitmap? = null
            if (photo != null) {
                val (file, bitmap) = io {
                    captures.mkdirs()
                    val file = File(captures, "capture_${System.currentTimeMillis()}.img")
                    copyImage(photo, file)
                    file to decodeImage(file)
                }
                if (bitmap == null) {
                    file.delete()
                    ui = ui.copy(toast = "That file is not a readable photo.")
                    return@task
                }
                imageFile = file
                preview = bitmap
            }
            ui = ui.copy(
                review = ReviewState(
                    image = preview,
                    hasImage = imageFile != null,
                    entryTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd MMM yyyy · HH:mm")),
                    markedBy = user.userId,
                    location = settings.location,
                ),
            )
            onReady()
        }
    }

    fun setPlate(text: String) {
        val decoded = if (text.isBlank()) null else decoder.decode(text)
        ui = ui.copy(review = ui.review.copy(plateText = text.uppercase().take(24), decoded = decoded, error = null))
        lookUpHistory()
    }

    fun setVisitorId(value: String) {
        ui = ui.copy(review = ui.review.copy(visitorId = value.take(40)))
        lookUpHistory()
    }

    fun setVisitorName(value: String) {
        ui = ui.copy(review = ui.review.copy(visitorName = value.take(60)))
    }

    fun setDirection(value: String) {
        ui = ui.copy(review = ui.review.copy(direction = value))
    }

    private fun lookUpHistory() {
        historyJob?.cancel()
        val id = ui.review.visitorId
        val plate = ui.review.decoded?.plate.orEmpty()
        historyJob = task({ ui = ui.copy(review = ui.review.copy(error = it)) }) {
            delay(300) // wait for a pause in typing before reading the file
            val history = io { store.history(id, plate) }
            var name = ui.review.visitorName
            if (name.isBlank() || name == filledName) {
                filledName = history?.takeIf { it.matchedById }?.knownName.orEmpty()
                name = filledName
            }
            ui = ui.copy(review = ui.review.copy(history = history, visitorName = name))
        }
    }

    fun save(decision: Decision, onSaved: () -> Unit) {
        val user = ui.user ?: return
        val review = ui.review
        val decoded = review.decoded ?: return
        if (review.saving) return
        if (decoded.plate.isBlank()) {
            ui = ui.copy(review = review.copy(error = "Enter the plate number."))
            return
        }
        ui = ui.copy(review = review.copy(saving = true, error = null))
        task({ ui = ui.copy(review = ui.review.copy(saving = false, error = it)) }) {
            val entry = Entry(
                location = settings.location,
                direction = review.direction,
                plate = decoded.plate,
                state = decoded.state,
                rtoCode = decoded.rtoCode,
                rtoOffice = decoded.rtoOffice,
                series = decoded.series,
                number = decoded.number,
                decodeStatus = decoded.status.name,
                rawText = decoded.rawText,
                model = "manual entry",
                imageFile = imageFile?.name.orEmpty(),
                decision = decision,
                markedBy = user.userId,
                visitorId = review.visitorId.trim(),
                visitorName = review.visitorName.trim(),
            )
            val saved = io {
                val result = store.addEntry(entry)
                cameraFile().delete()
                result
            }
            imageFile = null
            ui = ui.copy(
                review = ReviewState(),
                toast = "Entry ${saved.id} " + if (decision == Decision.APPROVED) "approved." else "rejected.",
            )
            reload()
            onSaved()
        }
    }

    fun discardReview() {
        historyJob?.cancel()
        imageFile?.delete()
        imageFile = null
        filledName = ""
        ui = ui.copy(review = ReviewState())
    }

    // ---- saved entries and files -----------------------------------------------------------------------

    suspend fun entryImage(entry: Entry): ImageBitmap? {
        if (entry.imageFile.isBlank()) return null
        // The name comes from the spreadsheet, which can be edited: only a plain file name is accepted.
        val file = File(captures, File(entry.imageFile).name)
        return io { if (file.isFile) decodeImage(file) else null }
    }

    fun deleteEntry(id: Int, onDone: () -> Unit) {
        if (ui.user?.role != Role.SUPERVISOR) return
        task({ ui = ui.copy(toast = it) }) {
            val image = ui.entries?.firstOrNull { it.id == id }?.imageFile.orEmpty()
            io {
                store.deleteEntries(setOf(id))
                if (image.isNotBlank()) File(captures, File(image).name).delete()
            }
            ui = ui.copy(toast = "Entry $id deleted.")
            reload()
            onDone()
        }
    }

    fun share(ids: Set<Int>?) {
        task({ ui = ui.copy(toast = it, dataError = it) }) {
            val uri = io {
                val folder = File(context.cacheDir, "share")
                folder.mkdirs()
                folder.listFiles { f -> f.name.endsWith(".xlsx") }?.forEach { it.delete() }
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
                val file = File(folder, "sitelog_entries_$stamp.xlsx")
                file.outputStream().use { store.exportEntries(it, ids) }
                uriFor(file)
            }
            ui = ui.copy(share = uri)
        }
    }

    fun backupTo(target: Uri) {
        if (ui.user?.role != Role.SUPERVISOR) return
        task({ ui = ui.copy(dataError = it, dataMessage = null) }) {
            io {
                val stream = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write that file.")
                stream.use { store.backupTo(it) }
            }
            ui = ui.copy(dataMessage = "Backup saved.", dataError = null)
        }
    }

    fun importFrom(source: Uri) {
        if (ui.user?.role != Role.SUPERVISOR) return
        task({ ui = ui.copy(dataError = it, dataMessage = null) }) {
            io {
                val stream = context.contentResolver.openInputStream(source) ?: error("Cannot read that file.")
                stream.use { store.importFrom(it) }
            }
            // Accounts may have changed, so everyone signs in again.
            signOut()
            ui = ui.copy(toast = "Database loaded. Sign in again.")
        }
    }

    fun shareHandled() {
        ui = ui.copy(share = null)
    }

    fun toastShown() {
        ui = ui.copy(toast = null)
    }

    fun clearDataMessages() {
        ui = ui.copy(dataMessage = null, dataError = null, userError = null)
    }

    private fun uriFor(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    private fun copyImage(source: Uri, target: File) {
        val input = context.contentResolver.openInputStream(source) ?: error("Cannot read that photo.")
        input.use { from ->
            target.outputStream().use { to ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val count = from.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_IMAGE_BYTES) {
                        target.delete()
                        error("That photo is too large.")
                    }
                    to.write(buffer, 0, count)
                }
            }
        }
    }

    /** Decodes at screen size; ImageDecoder applies the camera's rotation. */
    private fun decodeImage(file: File): ImageBitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            decoder.setTargetSampleSize(maxOf(1, longest / 1600))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }.asImageBitmap()
    }.getOrNull()
}
