package com.sitelog.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import com.sitelog.app.data.Decision
import com.sitelog.app.data.Entry
import com.sitelog.app.ui.AppCard
import com.sitelog.app.ui.Choice
import com.sitelog.app.ui.ConfirmDialog
import com.sitelog.app.ui.EmptyState
import com.sitelog.app.ui.Field
import com.sitelog.app.ui.Gap
import com.sitelog.app.ui.Header
import com.sitelog.app.ui.LabelValue
import com.sitelog.app.ui.Loading
import com.sitelog.app.ui.Page
import com.sitelog.app.ui.Palette
import com.sitelog.app.ui.SecondaryButton
import com.sitelog.app.ui.Supporting
import com.sitelog.app.ui.Tone
import java.time.LocalDate

private enum class Period(val label: String, val days: Long?) {
    TODAY("Today", 1), WEEK("Last 7 days", 7), ALL("All dates", null)
}

/** Entries matching the search text and filters; dates are the yyyy-MM-dd text stored in the workbook. */
fun filterEntries(
    entries: List<Entry>,
    query: String,
    since: LocalDate?,
    markedBy: String?,
): List<Entry> {
    fun squash(text: String) = text.filter { it.isLetterOrDigit() }.lowercase()
    val wanted = squash(query)
    return entries.filter { e ->
        (wanted.isEmpty() || listOf(e.plate, e.visitorName, e.visitorId, e.state, e.rtoOffice)
            .any { wanted in squash(it) }) &&
            (since == null || e.date >= since.toString()) &&
            (markedBy == null || e.markedBy == markedBy)
    }
}

@Composable
fun DatabaseScreen(
    entries: List<Entry>?,
    today: LocalDate,
    onBack: () -> Unit,
    onEntry: (Entry) -> Unit,
    onShare: (Set<Int>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var periodName by rememberSaveable { mutableStateOf(Period.ALL.name) }
    var user by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(emptySet<Int>()) }
    val period = Period.valueOf(periodName)
    val shown = filterEntries(entries.orEmpty(), query, period.days?.let { today.minusDays(it - 1) }, user)
    val chosen = shown.map { it.id }.filter { it in selected }.toSet()

    Page {
        Header("Database", onBack)
        Gap()
        Field("Search", query, { query = it }, placeholder = "Plate, name, phone or state")
        Gap(12.dp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dropdown("Vehicle Plate", listOf("Vehicle Plate")) {}
            Dropdown(period.label, Period.entries.map { it.label }) { label ->
                periodName = Period.entries.first { it.label == label }.name
            }
            val users = entries.orEmpty().map { it.markedBy }.filter { it.isNotBlank() }.distinct().sorted()
            Dropdown(user ?: "Anyone", listOf("Anyone") + users) { user = if (it == "Anyone") null else it }
        }
        Gap(12.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (chosen.isEmpty()) "${shown.size} shown" else "${chosen.size} selected",
                style = MaterialTheme.typography.titleSmall, color = Palette.Text, modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { onShare(chosen.ifEmpty { shown.map { it.id }.toSet() }) },
                enabled = shown.isNotEmpty(),
            ) { Text("Share / Export", style = MaterialTheme.typography.labelLarge) }
        }
        Gap(8.dp)
        when {
            entries == null -> Loading()
            entries.isEmpty() -> EmptyState("No entries yet", "Approved and rejected vehicles appear here.")
            shown.isEmpty() -> EmptyState("Nothing matches", "Change the search text or the filters.")
            else -> shown.forEach { entry ->
                EntryRow(entry, { onEntry(entry) }) {
                    Checkbox(
                        checked = entry.id in selected,
                        onCheckedChange = { selected = if (it) selected + entry.id else selected - entry.id },
                    )
                }
                Gap(12.dp)
            }
        }
    }
}

@Composable
private fun Dropdown(current: String, options: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Choice("$current ▾", false, { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = {
                    open = false
                    onPick(option)
                })
            }
        }
    }
}

@Composable
fun EntryScreen(
    entry: Entry?,
    image: ImageBitmap?,
    canDelete: Boolean,
    onBack: () -> Unit,
    onShare: (Set<Int>) -> Unit,
    onDelete: (Int) -> Unit,
) {
    var askDelete by remember { mutableStateOf(false) }
    Page {
        Header("Entry", onBack)
        Gap()
        if (entry == null) {
            EmptyState("Entry not found", "It may have been deleted.")
            return@Page
        }
        Text(entry.plate, style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        Supporting(
            if (entry.decision == Decision.APPROVED) "Approved" else "Rejected",
            color = if (entry.decision == Decision.APPROVED) Palette.Success else Palette.Error,
        )
        Gap()
        if (image != null) {
            androidx.compose.foundation.Image(image, "Captured photo", modifier = Modifier.fillMaxWidth())
            Gap()
        }
        AppCard {
            LabelValue("Date", entry.date)
            LabelValue("Time", entry.time)
            LabelValue("Direction", if (entry.direction == "OUT") "Leaving" else "Entering")
            LabelValue("Location", entry.location)
            LabelValue("State", entry.state)
            LabelValue("RTO office", listOf(entry.rtoCode, entry.rtoOffice).filter { it.isNotBlank() }.joinToString(" · "))
            LabelValue("Series", entry.series)
            LabelValue("Number", entry.number)
            LabelValue("Driver", entry.visitorName)
            LabelValue("Phone or ID", entry.visitorId)
            LabelValue("Marked by", entry.markedBy)
        }
        Gap(20.dp)
        SecondaryButton("Share / Export", { onShare(setOf(entry.id)) })
        if (canDelete) {
            Gap(12.dp)
            SecondaryButton("Delete entry", { askDelete = true }, tone = Tone.DANGER)
        }
    }
    if (askDelete && entry != null) {
        ConfirmDialog(
            "Delete this entry?", "It is removed from the Excel database.", "Delete", "Keep",
            onConfirm = {
                askDelete = false
                onDelete(entry.id)
            },
            onDismiss = { askDelete = false },
        )
    }
}
