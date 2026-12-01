package com.sitelog.app

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sitelog.app.data.Decision
import com.sitelog.app.data.Entry
import com.sitelog.app.data.Role
import com.sitelog.app.ui.Loading
import com.sitelog.app.ui.Page
import com.sitelog.app.ui.screens.AboutScreen
import com.sitelog.app.ui.screens.CaptureScreen
import com.sitelog.app.ui.screens.DashboardScreen
import com.sitelog.app.ui.screens.DataScreen
import com.sitelog.app.ui.screens.DatabaseScreen
import com.sitelog.app.ui.screens.DetectorScreen
import com.sitelog.app.ui.screens.EntryScreen
import com.sitelog.app.ui.screens.FiltersScreen
import com.sitelog.app.ui.screens.LoginScreen
import com.sitelog.app.ui.screens.PerformanceScreen
import com.sitelog.app.ui.screens.ReviewScreen
import com.sitelog.app.ui.screens.SettingsScreen
import com.sitelog.app.ui.screens.SetupScreen
import com.sitelog.app.ui.screens.UsersScreen
import com.sitelog.app.ui.screens.VehicleModuleScreen
import java.time.LocalDate
import java.time.LocalTime

fun greeting(name: String, time: LocalTime): String {
    val part = when (time.hour) {
        in 4..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    return "$part, ${name.trim().substringBefore(' ')}"
}

@Composable
fun SiteLogApp(model: AppViewModel, onShare: (Uri) -> Unit, onToast: (String) -> Unit) {
    val ui = model.ui

    LaunchedEffect(ui.share) {
        ui.share?.let {
            onShare(it)
            model.shareHandled()
        }
    }
    LaunchedEffect(ui.toast) {
        ui.toast?.let {
            onToast(it)
            model.toastShown()
        }
    }

    val user = ui.user
    if (user == null) {
        when (ui.needsSetup) {
            null -> Page { Loading("Opening the database") }
            true -> SetupScreen(ui.authError, ui.busy, model::createSupervisor)
            false -> LoginScreen(ui.authError, ui.busy, model::signIn)
        }
        return
    }

    val nav = rememberNavController()
    val supervisor = user.role == Role.SUPERVISOR
    val entries = ui.entries
    // Going back is ignored while a screen change is already running, so the start screen is never popped.
    fun back() {
        if (nav.previousBackStackEntry != null) nav.popBackStack()
    }
    fun open(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun openEntry(entry: Entry) = open("entry/${entry.id}")
    fun showReview() {
        nav.navigate("review") {
            popUpTo("vehicle")
            launchSingleTop = true
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) model.startReview(model.lastCameraTarget(), ::showReview)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.startReview(uri, ::showReview)
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(XLSX_MIME)) { uri ->
        if (uri != null) model.backupTo(uri)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importFrom(uri)
    }
    fun takePhoto() = try {
        camera.launch(model.cameraTarget())
    } catch (e: ActivityNotFoundException) {
        onToast("No camera app was found.")
    }
    fun choosePhoto() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    NavHost(nav, startDestination = "dashboard") {
        composable("dashboard") {
            DashboardScreen(
                greeting = greeting(user.name, LocalTime.now()),
                platesToday = entries.orEmpty().count { it.date == LocalDate.now().toString() },
                plateWasLastUsed = !entries.isNullOrEmpty(),
                databaseError = ui.databaseError,
                onVehiclePlate = { open("vehicle") },
                onDatabase = { open("database") },
                onSettings = { open("settings") },
                onSignOut = model::signOut,
            )
        }
        composable("vehicle") {
            VehicleModuleScreen(
                latest = entries.orEmpty().take(3),
                onBack = ::back,
                onCamera = { open("capture") },
                onStorage = ::choosePhoto,
                onEntry = ::openEntry,
                onDatabase = { open("database") },
            )
        }
        composable("capture") {
            CaptureScreen(
                modelName = model.settings.model.label,
                onBack = ::back,
                onTakePhoto = ::takePhoto,
                onChoosePhoto = ::choosePhoto,
                onTypeNumber = { model.startReview(null, ::showReview) },
                onSettings = { open("settings") },
            )
        }
        composable("review") {
            ReviewScreen(
                state = ui.review,
                onPlate = model::setPlate,
                onVisitorId = model::setVisitorId,
                onVisitorName = model::setVisitorName,
                onDirection = model::setDirection,
                onApprove = { model.save(Decision.APPROVED, ::back) },
                onReject = { model.save(Decision.REJECTED, ::back) },
                onDiscard = {
                    model.discardReview()
                    back()
                },
            )
        }
        composable("database") {
            DatabaseScreen(entries, LocalDate.now(), ::back, ::openEntry, model::share)
        }
        composable("entry/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) { stack ->
            val id = stack.arguments?.getInt("id")
            val entry = entries?.firstOrNull { it.id == id }
            val image by produceState<ImageBitmap?>(null, entry?.imageFile) {
                value = entry?.let { model.entryImage(it) }
            }
            EntryScreen(entry, image, supervisor, ::back, model::share) { model.deleteEntry(it, ::back) }
        }
        composable("settings") {
            SettingsScreen(
                settings = model.settings,
                isSupervisor = supervisor,
                onChange = model::updateSettings,
                onBack = ::back,
                onDetector = { open("detector") },
                onFilters = { open("filters") },
                onPerformance = { open("performance") },
                onUsers = {
                    model.clearDataMessages()
                    open("users")
                },
                onData = {
                    model.clearDataMessages()
                    open("data")
                },
                onAbout = { open("about") },
            )
        }
        composable("detector") {
            DetectorScreen(model.settings.model, { model.updateSettings(model.settings.copy(model = it)) }, ::back)
        }
        composable("filters") { FiltersScreen(model.settings, model::updateSettings, ::back) }
        composable("performance") { PerformanceScreen(model.settings, ::back) }
        composable("users") {
            if (supervisor) {
                UsersScreen(
                    ui.users, user.userId, ui.userError, ::back, model::addUser, model::setUserActive, ui.usersAdded,
                )
            }
        }
        composable("data") {
            DataScreen(
                entryCount = entries?.size ?: 0,
                isSupervisor = supervisor,
                message = ui.dataMessage,
                error = ui.dataError,
                onBack = ::back,
                onShareEntries = { model.share(null) },
                onBackup = { backup.launch("sitelog_backup_${LocalDate.now()}.xlsx") },
                onImport = { import.launch(arrayOf(XLSX_MIME, "application/octet-stream")) },
            )
        }
        composable("about") { AboutScreen("0.1.0", ::back) }
    }
}
