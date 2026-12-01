package com.sitelog.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sitelog.app.R
import com.sitelog.app.ui.AppCard
import com.sitelog.app.ui.Banner
import com.sitelog.app.ui.Gap
import com.sitelog.app.ui.Header
import com.sitelog.app.ui.IconTile
import com.sitelog.app.ui.MenuItem
import com.sitelog.app.ui.Page
import com.sitelog.app.ui.Palette
import com.sitelog.app.ui.Pill
import com.sitelog.app.ui.SecondaryButton
import com.sitelog.app.ui.SectionTitle
import com.sitelog.app.ui.Supporting

private data class Module(
    val title: String,
    @DrawableRes val icon: Int,
    val detail: String,
    val badge: String? = null,
    val ready: Boolean = true,
    val onClick: () -> Unit = {},
)

@Composable
fun DashboardScreen(
    greeting: String,
    platesToday: Int,
    plateWasLastUsed: Boolean,
    databaseError: String?,
    onVehiclePlate: () -> Unit,
    onDatabase: () -> Unit,
    onSettings: () -> Unit,
    onSignOut: () -> Unit,
) {
    var comingSoon by remember { mutableStateOf<String?>(null) }
    fun later(title: String, icon: Int) = Module(
        title, icon, "Not available yet", badge = "Coming soon", ready = false, onClick = { comingSoon = title },
    )

    val modules = listOf(
        Module(
            "Vehicle Plate", R.drawable.ic_plate,
            if (platesToday == 1) "1 entry today" else "$platesToday entries today",
            badge = if (plateWasLastUsed) "Last used" else null, onClick = onVehiclePlate,
        ),
        later("Face Recognition", R.drawable.ic_face),
        later("Object Detection", R.drawable.ic_object),
        later("Material Entry", R.drawable.ic_material),
        later("Visitor Log", R.drawable.ic_visitor),
        Module("Settings", R.drawable.ic_settings, "Configure", onClick = onSettings),
    )

    Page {
        Header(
            greeting,
            menu = listOf(
                MenuItem("Database", onDatabase),
                MenuItem("Settings", onSettings),
                MenuItem("Sign out", onSignOut),
            ),
        )
        Gap()
        if (databaseError != null) {
            Banner("Database problem", databaseError, Palette.Error, Palette.ErrorSoft)
        } else {
            Banner("Saved on this phone", "Entries are kept in an Excel file on this device. No internet is needed.")
        }
        Gap(24.dp)
        SectionTitle("Your modules")
        Gap(12.dp)
        modules.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { ModuleCard(it, Modifier.weight(1f).fillMaxHeight()) }
            }
            Gap(12.dp)
        }
        comingSoon?.let {
            Banner("$it is coming soon", "This project currently covers vehicle number plates only.")
            Gap(12.dp)
        }
        SecondaryButton("Open database", onDatabase)
    }
}

@Composable
private fun ModuleCard(module: Module, modifier: Modifier) {
    AppCard(modifier = modifier, onClick = module.onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                module.icon, size = 40.dp,
                background = if (module.ready) Palette.PrimarySoft else Palette.Neutral,
                tint = if (module.ready) Palette.Primary else Palette.Muted,
            )
            if (module.badge != null && module.ready) {
                Spacer(Modifier.width(8.dp))
                Pill(module.badge)
            }
        }
        Gap(12.dp)
        Text(
            module.title,
            style = MaterialTheme.typography.titleSmall,
            color = if (module.ready) Palette.Text else Palette.Muted,
        )
        Supporting(module.detail)
        if (module.badge != null && !module.ready) {
            Gap(8.dp)
            Pill(module.badge, Palette.Amber, Palette.AmberSoft)
        }
    }
}
