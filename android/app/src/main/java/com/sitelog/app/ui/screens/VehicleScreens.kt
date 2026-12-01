package com.sitelog.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sitelog.app.R
import com.sitelog.app.data.Decision
import com.sitelog.app.data.Entry
import com.sitelog.app.data.History
import com.sitelog.app.plate.DecodeStatus
import com.sitelog.app.plate.DecodedPlate
import com.sitelog.app.ui.AppCard
import com.sitelog.app.ui.Banner
import com.sitelog.app.ui.Choice
import com.sitelog.app.ui.ConfirmDialog
import com.sitelog.app.ui.EmptyState
import com.sitelog.app.ui.Field
import com.sitelog.app.ui.Gap
import com.sitelog.app.ui.Header
import com.sitelog.app.ui.IconTile
import com.sitelog.app.ui.LabelValue
import com.sitelog.app.ui.MenuItem
import com.sitelog.app.ui.Page
import com.sitelog.app.ui.Palette
import com.sitelog.app.ui.Pill
import com.sitelog.app.ui.PrimaryButton
import com.sitelog.app.ui.RecordRow
import com.sitelog.app.ui.SecondaryButton
import com.sitelog.app.ui.SectionTitle
import com.sitelog.app.ui.Supporting
import com.sitelog.app.ui.Tone

/** Row used for a saved entry in lists. */
@Composable
fun EntryRow(entry: Entry, onClick: () -> Unit, leading: (@Composable () -> Unit)? = null) {
    val rejected = entry.decision == Decision.REJECTED
    RecordRow(
        icon = R.drawable.ic_plate,
        title = entry.plate,
        subtitle = listOf("${entry.date} · ${entry.time.take(5)}", entry.visitorName.ifBlank { entry.state })
            .filter { it.isNotBlank() }.joinToString("\n"),
        pill = if (rejected) "Rejected" else "Approved",
        pillColor = if (rejected) Palette.Error else Palette.Success,
        pillBackground = if (rejected) Palette.ErrorSoft else Palette.PrimarySoft,
        onClick = onClick,
        leading = leading,
    )
}

@Composable
fun VehicleModuleScreen(
    latest: List<Entry>,
    onBack: () -> Unit,
    onCamera: () -> Unit,
    onStorage: () -> Unit,
    onEntry: (Entry) -> Unit,
    onDatabase: () -> Unit,
) {
    Page {
        Header("Vehicle Plate", onBack, listOf(MenuItem("Database", onDatabase)))
        Gap(32.dp)
        Text("Log a vehicle", style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        Gap(4.dp)
        Supporting("Use the camera or select an image from this device.")
        Gap()
        Action(R.drawable.ic_camera, "Open Camera", "Photograph the vehicle's number plate.", onCamera)
        Gap(12.dp)
        Action(R.drawable.ic_storage, "Choose from Storage", "Select a saved photo.", onStorage)
        Gap(32.dp)
        SectionTitle("Latest entries")
        Gap(12.dp)
        if (latest.isEmpty()) {
            EmptyState("No entries yet", "Open Camera to log your first vehicle.", "Open Camera", onCamera)
        } else {
            latest.forEach {
                EntryRow(it, { onEntry(it) })
                Gap(12.dp)
            }
        }
    }
}

@Composable
private fun Action(icon: Int, title: String, text: String, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, size = 40.dp)
            Text(
                title, style = MaterialTheme.typography.titleMedium, color = Palette.Text,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Gap(8.dp)
        Supporting(text)
    }
}

/**
 * Capture screen. Live detection is added when the trained model is exported to the app;
 * until then the photo is taken with the phone's camera and the number is typed in.
 */
@Composable
fun CaptureScreen(
    modelName: String,
    onBack: () -> Unit,
    onTakePhoto: () -> Unit,
    onChoosePhoto: () -> Unit,
    onTypeNumber: () -> Unit,
    onSettings: () -> Unit,
) {
    Page {
        Header("Camera", onBack, listOf(MenuItem("Detector and filters", onSettings)))
        Gap()
        Box(
            Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp)).background(Palette.Text),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.fillMaxWidth(0.78f).aspectRatio(2.6f).border(3.dp, Palette.PrimarySoft, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Keep the number plate inside the frame",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.Card,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp),
                )
            }
            Box(Modifier.align(Alignment.TopStart).padding(12.dp)) {
                Pill("Live detection not connected", Palette.Amber, Palette.AmberSoft)
            }
            Text(
                "Detector: $modelName", style = MaterialTheme.typography.bodySmall, color = Palette.Neutral,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
            )
        }
        Gap()
        PrimaryButton("Take photo", onTakePhoto)
        Gap(12.dp)
        SecondaryButton("Choose from Storage", onChoosePhoto)
        Gap(12.dp)
        SecondaryButton("Type the number without a photo", onTypeNumber)
    }
}

/** What the review screen edits and shows. */
data class ReviewState(
    val plateText: String = "",
    val visitorId: String = "",
    val visitorName: String = "",
    val direction: String = "IN",
    val decoded: DecodedPlate? = null,
    val history: History? = null,
    val image: ImageBitmap? = null,
    val hasImage: Boolean = false,
    val entryTime: String = "",
    val markedBy: String = "",
    val location: String = "",
    val saving: Boolean = false,
    val error: String? = null,
)

@Composable
fun ReviewScreen(
    state: ReviewState,
    onPlate: (String) -> Unit,
    onVisitorId: (String) -> Unit,
    onVisitorName: (String) -> Unit,
    onDirection: (String) -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onDiscard: () -> Unit,
) {
    var preview by rememberSaveable { mutableStateOf(true) }
    var askDiscard by remember { mutableStateOf(false) }
    BackHandler { askDiscard = true }
    Page {
        Header("Vehicle Plate / Review", { askDiscard = true })
        Gap()
        AppCard(onClick = if (state.hasImage) ({ preview = !preview }) else null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(R.drawable.ic_plate, size = 40.dp, background = Palette.Text, tint = Palette.Card)
                androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        if (state.hasImage) "Plate image captured" else "No photo for this entry",
                        style = MaterialTheme.typography.titleSmall, color = Palette.Text,
                    )
                    if (state.hasImage) Supporting(if (preview) "Tap to hide the preview" else "Tap to show the preview")
                }
                if (state.hasImage) {
                    Icon(
                        painterResource(if (preview) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down),
                        null, tint = Palette.Text, modifier = Modifier.size(24.dp),
                    )
                }
            }
            if (state.hasImage && preview) {
                Gap(12.dp)
                if (state.image != null) {
                    Image(
                        state.image, "Captured photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp))
                            .background(Palette.Neutral),
                    )
                } else {
                    Supporting("The photo cannot be shown.")
                }
            }
        }
        Gap(24.dp)
        Text("Review detected entry", style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        Gap(12.dp)
        Field(
            "Plate number", state.plateText, onPlate, placeholder = "MH 12 CP 5156",
            capitalization = KeyboardCapitalization.Characters,
        )
        Gap(4.dp)
        Supporting("Automatic reading is not connected yet: type the number as it appears on the plate.")
        Gap()
        state.decoded?.let {
            DecodedCard(it)
            Gap()
        }
        Field("Driver phone number or ID (optional)", state.visitorId, onVisitorId)
        Gap()
        Field("Driver name (optional)", state.visitorName, onVisitorName, capitalization = KeyboardCapitalization.Words)
        Gap()
        state.history?.let {
            HistoryCard(it)
            Gap()
        }
        Supporting("Direction")
        Gap(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("IN" to "Entering", "OUT" to "Leaving").forEach { (value, label) ->
                Choice(label, state.direction == value, { onDirection(value) })
            }
        }
        Gap()
        AppCard {
            LabelValue("Entry time", state.entryTime)
            LabelValue("Location", state.location.ifBlank { "Set it in Settings" })
            LabelValue("Marked by", state.markedBy)
        }
        if (state.error != null) {
            Gap(12.dp)
            Supporting(state.error, color = Palette.Error)
        }
        Gap(20.dp)
        val ready = state.plateText.isNotBlank() && !state.saving
        PrimaryButton(if (state.saving) "Saving…" else "Approve entry", onApprove, enabled = ready)
        Gap(12.dp)
        SecondaryButton("Reject and record", onReject, tone = Tone.AMBER, enabled = ready)
        Gap(12.dp)
        SecondaryButton("Discard", { askDiscard = true }, tone = Tone.DANGER, enabled = !state.saving)
    }
    if (askDiscard) {
        ConfirmDialog(
            "Discard this entry?", "This captured record will not be saved.", "Discard", "Keep editing",
            onConfirm = {
                askDiscard = false
                onDiscard()
            },
            onDismiss = { askDiscard = false },
        )
    }
}

@Composable
fun DecodedCard(plate: DecodedPlate) {
    val (label, color, background) = when (plate.status) {
        DecodeStatus.VALID -> Triple("Valid", Palette.Success, Palette.PrimarySoft)
        DecodeStatus.OFFICE_UNKNOWN -> Triple("Office not in table", Palette.Amber, Palette.AmberSoft)
        DecodeStatus.CORRECTED -> Triple("Corrected: verify", Palette.Amber, Palette.AmberSoft)
        DecodeStatus.UNRECOGNISED -> Triple("Not recognised", Palette.Error, Palette.ErrorSoft)
    }
    if (plate.status == DecodeStatus.UNRECOGNISED) {
        Banner("Number format not recognised", plate.note, color, background)
        return
    }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                plate.plate, style = MaterialTheme.typography.titleMedium, color = Palette.Text,
                modifier = Modifier.weight(1f),
            )
            Pill(label, color, background)
        }
        Gap(8.dp)
        LabelValue("State", plate.state)
        LabelValue("RTO office", listOf(plate.rtoCode, plate.rtoOffice).filter { it.isNotBlank() }.joinToString(" · "))
        LabelValue("Series", plate.series)
        LabelValue("Number", plate.number)
        if (plate.note.isNotBlank()) {
            Gap(4.dp)
            Supporting(plate.note)
        }
    }
}

/** Shown when the same phone/ID or plate is already in the database. */
@Composable
fun HistoryCard(history: History) {
    val blockedBefore = history.last.decision == Decision.REJECTED
    val color = if (blockedBefore) Palette.Error else Palette.Success
    val background = if (blockedBefore) Palette.ErrorSoft else Palette.PrimarySoft
    val match = when {
        history.matchedById && history.matchedByPlate -> "Same person and plate"
        history.matchedById -> "Same phone or ID"
        else -> "Same plate"
    }
    AppCard(background = background, borderColor = color) {
        Text(
            if (history.knownName.isBlank()) "Seen before" else "Seen before: ${history.knownName}",
            style = MaterialTheme.typography.titleSmall, color = color,
        )
        Supporting("$match · ${history.visits} earlier (${history.approved} approved, ${history.rejected} rejected)")
        Supporting(
            "Last: ${history.last.date} ${history.last.time.take(5)} · ${history.last.plate} · " +
                "${if (blockedBefore) "rejected" else "approved"} by ${history.last.markedBy}",
        )
    }
}
