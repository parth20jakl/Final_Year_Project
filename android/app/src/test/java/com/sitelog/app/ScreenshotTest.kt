package com.sitelog.app

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import com.sitelog.app.data.Decision
import com.sitelog.app.data.Entry
import com.sitelog.app.data.History
import com.sitelog.app.data.Role
import com.sitelog.app.data.User
import com.sitelog.app.plate.PlateCodes
import com.sitelog.app.plate.PlateDecoder
import com.sitelog.app.settings.AppSettings
import com.sitelog.app.ui.SiteLogTheme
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
import com.sitelog.app.ui.screens.ReviewState
import com.sitelog.app.ui.screens.SettingsScreen
import com.sitelog.app.ui.screens.SetupScreen
import com.sitelog.app.ui.screens.UsersScreen
import com.sitelog.app.ui.screens.VehicleModuleScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Renders every screen to build/screens/ with made-up sample data (used only here). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xhdpi")
class ScreenshotTest {
    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("build/screens/$name.png") { SiteLogTheme { content() } }

    private val entries = listOf(
        Entry(
            id = 2, date = "2026-12-01", time = "10:05:12", plate = "MH 14 AB 1234", state = "Maharashtra",
            visitorName = "A. Sharma", visitorId = "98765 00000", markedBy = "ravi.kumar", direction = "IN",
            rtoCode = "MH14", rtoOffice = "Pimpri-Chinchwad", series = "AB", number = "1234", location = "Main Gate",
        ),
        Entry(
            id = 1, date = "2026-12-01", time = "09:12:40", plate = "GJ 01 RN 6852", state = "Gujarat",
            markedBy = "ravi.kumar", decision = Decision.REJECTED,
        ),
    )

    @Test
    fun login() = shot("01_login_error") {
        LoginScreen("Incorrect user ID, phone number or password. Try again.", false, { _, _ -> }, "ravi.kumar")
    }

    @Test
    fun setup() = shot("00_setup") { SetupScreen(null, false) { _, _, _, _ -> } }

    @Test
    fun dashboard() = shot("02_dashboard") {
        DashboardScreen("Good morning, Ravi", 2, true, null, {}, {}, {}, {})
    }

    @Test
    fun vehicle() = shot("03_vehicle") { VehicleModuleScreen(entries, {}, {}, {}, {}, {}) }

    @Test
    fun vehicleEmpty() = shot("03b_vehicle_empty") { VehicleModuleScreen(emptyList(), {}, {}, {}, {}, {}) }

    @Test
    fun capture() = shot("03c_capture") { CaptureScreen("YOLO11n baseline", {}, {}, {}, {}, {}) }

    @Test
    @Config(qualifiers = "w390dp-h1500dp-xhdpi")
    fun review() {
        val decoder = PlateDecoder(PlateCodes.parse(File("../../configs/plate_codes.json").readText()))
        shot("04_review") {
            ReviewScreen(
                ReviewState(
                    plateText = "MH14AB1234", visitorId = "98765 00000", visitorName = "A. Sharma",
                    decoded = decoder.decode("MH14AB1234"),
                    history = History(true, true, 3, 3, 0, entries[0], "A. Sharma"),
                    entryTime = "01 Dec 2026 · 10:05", markedBy = "ravi.kumar", location = "Main Gate",
                ),
                {}, {}, {}, {}, {}, {}, {},
            )
        }
    }

    @Test
    fun database() = shot("05_database") { DatabaseScreen(entries, LocalDate.of(2026, 12, 1), {}, {}, {}) }

    @Test
    @Config(qualifiers = "w390dp-h1100dp-xhdpi")
    fun entry() = shot("05b_entry") { EntryScreen(entries[0], null, true, {}, {}, {}) }

    @Test
    @Config(qualifiers = "w390dp-h1000dp-xhdpi")
    fun settings() = shot("06_settings") {
        SettingsScreen(AppSettings(location = "Main Gate"), true, {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    @Config(qualifiers = "w390dp-h1000dp-xhdpi")
    fun detector() = shot("07_detector") { DetectorScreen(AppSettings().model, {}, {}) }

    @Test
    fun filters() = shot("08_filters") { FiltersScreen(AppSettings(), {}, {}) }

    @Test
    fun performance() = shot("09_performance") { PerformanceScreen(AppSettings(), {}) }

    @Test
    @Config(qualifiers = "w390dp-h1100dp-xhdpi")
    fun users() = shot("10_users") {
        UsersScreen(
            listOf(User("ravi.kumar", "98765 43210", "Ravi Kumar", Role.SUPERVISOR, true)),
            "ravi.kumar", null, {}, { _, _, _, _, _ -> }, { _, _ -> },
        )
    }

    @Test
    fun data() = shot("11_data") { DataScreen(2, true, null, null, {}, {}, {}, {}) }

    @Test
    fun about() = shot("12_about") { AboutScreen("0.1.0", {}) }
}
