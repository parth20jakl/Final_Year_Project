package com.sitelog.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sitelog.app.data.Role
import com.sitelog.app.data.User
import com.sitelog.app.security.Passwords
import com.sitelog.app.settings.AppSettings
import com.sitelog.app.settings.DetectorModel
import com.sitelog.app.ui.AppCard
import com.sitelog.app.ui.Banner
import com.sitelog.app.ui.Choice
import com.sitelog.app.ui.ConfirmDialog
import com.sitelog.app.ui.EmptyState
import com.sitelog.app.ui.Field
import com.sitelog.app.ui.Gap
import com.sitelog.app.ui.Header
import com.sitelog.app.ui.LabelValue
import com.sitelog.app.ui.Page
import com.sitelog.app.ui.Palette
import com.sitelog.app.ui.Pill
import com.sitelog.app.ui.PrimaryButton
import com.sitelog.app.ui.SecondaryButton
import com.sitelog.app.ui.SectionTitle
import com.sitelog.app.ui.Supporting
import com.sitelog.app.ui.Tone
import kotlin.math.roundToInt

@Composable
private fun Link(title: String, text: String, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.Text)
        Supporting(text)
    }
    Gap(12.dp)
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    isSupervisor: Boolean,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    onDetector: () -> Unit,
    onFilters: () -> Unit,
    onPerformance: () -> Unit,
    onUsers: () -> Unit,
    onData: () -> Unit,
    onAbout: () -> Unit,
) {
    var location by rememberSaveable { mutableStateOf(settings.location) }
    Page {
        Header("Settings", onBack)
        Gap(24.dp)
        SectionTitle("This site")
        Gap(12.dp)
        Field("Location name (saved with every entry)", location, {
            location = it
            onChange(settings.copy(location = it))
        }, placeholder = "Main Gate")
        Gap(24.dp)
        SectionTitle("Detection")
        Gap(12.dp)
        Link("Detector model", settings.model.label, onDetector)
        Link("Frame filters", "Time, region and movement", onFilters)
        Link("Performance", "Speed measurements on this phone", onPerformance)
        Gap(12.dp)
        SectionTitle("Data and access")
        Gap(12.dp)
        if (isSupervisor) Link("People who can sign in", "Add or switch off accounts", onUsers)
        Link("Excel database", "Export, back up or load the file", onData)
        Link("About", "Version and credits", onAbout)
    }
}

@Composable
fun DetectorScreen(selected: DetectorModel, onSelect: (DetectorModel) -> Unit, onBack: () -> Unit) {
    Page {
        Header("Detector model", onBack)
        Gap()
        Banner("Models not added yet", "Your choice is saved. It takes effect after the trained models are put into the app.")
        Gap()
        DetectorModel.entries.forEach { model ->
            AppCard(onClick = { onSelect(model) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = model == selected, onClick = { onSelect(model) })
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(model.label, style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                        Supporting(if (model.distilled) "Student trained with FGD" else "Baseline, no distillation")
                    }
                    Pill("Not installed", Palette.Amber, Palette.AmberSoft)
                }
            }
            Gap(12.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FiltersScreen(settings: AppSettings, onChange: (AppSettings) -> Unit, onBack: () -> Unit) {
    Page {
        Header("Frame filters", onBack)
        Gap()
        Banner("Used in live detection", "These skip frames that do not need processing. Photos are always processed.")
        Gap()
        AppCard {
            FilterHeading("Time filter", settings.timeFilter) { onChange(settings.copy(timeFilter = it)) }
            Supporting("Process at most one frame in each interval.")
            Gap(8.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSettings.INTERVALS.forEach { ms ->
                    Choice("$ms ms", settings.intervalMs == ms, { onChange(settings.copy(intervalMs = ms)) })
                }
            }
        }
        Gap(12.dp)
        AppCard {
            FilterHeading("Region filter", settings.regionFilter) { onChange(settings.copy(regionFilter = it)) }
            Supporting("Look only at the part of the picture where vehicles pass: the middle ${settings.regionPercent}%.")
            Slider(
                value = settings.regionPercent.toFloat(), valueRange = 30f..100f,
                onValueChange = { onChange(settings.copy(regionPercent = it.roundToInt())) },
                enabled = settings.regionFilter,
            )
        }
        Gap(12.dp)
        AppCard {
            FilterHeading("Movement filter", settings.areaFilter) { onChange(settings.copy(areaFilter = it)) }
            Supporting("Skip frames where less than ${settings.areaPercent}% of the region changes.")
            Slider(
                value = settings.areaPercent.toFloat(), valueRange = 1f..30f,
                onValueChange = { onChange(settings.copy(areaPercent = it.roundToInt())) },
                enabled = settings.areaFilter,
            )
        }
    }
}

@Composable
private fun FilterHeading(title: String, on: Boolean, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.Text, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onToggle)
    }
}

@Composable
fun PerformanceScreen(settings: AppSettings, onBack: () -> Unit) {
    Page {
        Header("Performance", onBack)
        Gap()
        EmptyState(
            "No measurements yet",
            "Speed is measured on this phone after a detector model is added. No example numbers are shown.",
        )
        Gap()
        SectionTitle("What will be measured")
        Gap(12.dp)
        AppCard {
            listOf(
                "Frames per second" to "detector and whole app",
                "Latency" to "median and 95th percentile",
                "Stage times" to "preparation, detection, reading",
                "Frames skipped" to "for each filter",
                "Memory and size" to "RAM use and model size",
            ).forEach { (name, detail) -> LabelValue(name, detail) }
        }
        Gap(12.dp)
        Supporting("Current choice: ${settings.model.label}")
    }
}

@Composable
fun UsersScreen(
    users: List<User>,
    currentUserId: String,
    error: String?,
    onBack: () -> Unit,
    onAdd: (userId: String, phone: String, name: String, password: String, role: Role) -> Unit,
    onActive: (String, Boolean) -> Unit,
    addedCount: Int = 0,
) {
    var name by rememberSaveable(addedCount) { mutableStateOf("") }
    var userId by rememberSaveable(addedCount) { mutableStateOf("") }
    var phone by rememberSaveable(addedCount) { mutableStateOf("") }
    var password by rememberSaveable(addedCount) { mutableStateOf("") }
    var supervisor by rememberSaveable(addedCount) { mutableStateOf(false) }
    Page {
        Header("People who can sign in", onBack)
        Gap()
        users.forEach { user ->
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(user.name, style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                        Supporting(listOf(user.userId, user.phone).filter { it.isNotBlank() }.joinToString(" · "))
                        Supporting(if (user.role == Role.SUPERVISOR) "Supervisor" else "Guard")
                    }
                    Switch(
                        checked = user.active,
                        enabled = !user.userId.equals(currentUserId, ignoreCase = true),
                        onCheckedChange = { onActive(user.userId, it) },
                    )
                }
            }
            Gap(12.dp)
        }
        Gap(12.dp)
        SectionTitle("Add a person")
        Gap(12.dp)
        Field("Name", name, { name = it })
        Gap()
        Field("User ID", userId, { userId = it })
        Gap()
        Field("Phone number (optional)", phone, { phone = it }, keyboard = KeyboardType.Phone)
        Gap()
        Field("Password (at least ${Passwords.MIN_LENGTH} characters)", password, { password = it }, password = true)
        Gap(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Guard", !supervisor, { supervisor = false })
            Choice("Supervisor", supervisor, { supervisor = true })
        }
        if (error != null) {
            Gap(12.dp)
            Supporting(error, color = Palette.Error)
        }
        Gap(20.dp)
        PrimaryButton(
            "Add person",
            { onAdd(userId, phone, name, password, if (supervisor) Role.SUPERVISOR else Role.GUARD) },
            enabled = name.isNotBlank() && userId.isNotBlank() && password.length >= Passwords.MIN_LENGTH,
        )
    }
}

@Composable
fun DataScreen(
    entryCount: Int,
    isSupervisor: Boolean,
    message: String?,
    error: String?,
    onBack: () -> Unit,
    onShareEntries: () -> Unit,
    onBackup: () -> Unit,
    onImport: () -> Unit,
) {
    var askImport by remember { mutableStateOf(false) }
    Page {
        Header("Excel database", onBack)
        Gap()
        AppCard {
            LabelValue("File", "sitelog.xlsx")
            LabelValue("Entries", entryCount.toString())
            Gap(4.dp)
            Supporting("Sheets: Users, Entries, Visitors. The file stays inside the app until you export it.")
        }
        Gap(20.dp)
        PrimaryButton("Share entries (Excel)", onShareEntries)
        Gap(8.dp)
        Supporting("Entries and visitors only. No accounts or passwords.")
        if (isSupervisor) {
            Gap(20.dp)
            SecondaryButton("Save a full backup", onBackup)
            Gap(8.dp)
            Supporting("Includes the accounts. Keep this file private.")
            Gap(20.dp)
            SecondaryButton("Load an Excel file", { askImport = true }, tone = Tone.AMBER)
            Gap(8.dp)
            Supporting("Replaces the database with a file you edited. The previous file is kept as a backup copy.")
        }
        if (message != null) {
            Gap()
            Supporting(message, color = Palette.Success)
        }
        if (error != null) {
            Gap()
            Supporting(error, color = Palette.Error)
        }
    }
    if (askImport) {
        ConfirmDialog(
            "Replace the database?", "All current entries and accounts are replaced by the chosen file.",
            "Choose file", "Cancel",
            onConfirm = {
                askImport = false
                onImport()
            },
            onDismiss = { askImport = false },
        )
    }
}

@Composable
fun AboutScreen(version: String, onBack: () -> Unit) {
    Page {
        Header("About", onBack)
        Gap()
        AppCard {
            LabelValue("App", "SiteLog")
            LabelValue("Version", version)
            LabelValue("Scope", "Vehicle number plate entry log")
        }
        Gap()
        SectionTitle("Credits")
        Gap(12.dp)
        AppCard {
            Text("Roboto typeface", style = MaterialTheme.typography.titleSmall)
            Supporting("© The Roboto Project Authors. SIL Open Font License 1.1.")
            Gap(12.dp)
            Text("RTO office names", style = MaterialTheme.typography.titleSmall)
            Supporting(
                "Wikipedia contributors, \"List of Regional Transport Office districts in India\", CC BY-SA 4.0; " +
                    "adapted into a table. AN01 and AN02 come from other public listings. Not checked against " +
                    "official records.",
            )
        }
        Gap()
        Supporting("The number plate shows where a vehicle was registered, not where it or its owner is now.")
    }
}
