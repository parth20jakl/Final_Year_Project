package com.sitelog.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sitelog.app.R

/** Scrolling page on the canvas colour with the design's 16 dp side margin. */
@Composable
fun Page(
    modifier: Modifier = Modifier,
    horizontal: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxSize()
            .background(Palette.Canvas)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontal, vertical = 16.dp),
            content = content,
        )
    }
}

@Composable
fun Gap(height: Dp = 16.dp) = Spacer(Modifier.height(height))

@Composable
fun SquareButton(@DrawableRes icon: Int, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Palette.Card,
        border = BorderStroke(1.dp, Palette.Border),
        modifier = Modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), description, tint = Palette.Text, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
fun IconTile(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    background: Color = Palette.PrimarySoft,
    tint: Color = Palette.Primary,
) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(12.dp)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size / 2))
    }
}

data class MenuItem(val label: String, val onClick: () -> Unit)

/** Header of every inner screen: back (or logo) button, title, optional overflow menu. */
@Composable
fun Header(title: String, onBack: (() -> Unit)? = null, menu: List<MenuItem> = emptyList()) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) SquareButton(R.drawable.ic_back, "Back", onBack) else IconTile(R.drawable.ic_logo)
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = Palette.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        if (menu.isNotEmpty()) {
            Box {
                var open by remember { mutableStateOf(false) }
                SquareButton(R.drawable.ic_more, "More options") { open = true }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    menu.forEach { item ->
                        DropdownMenuItem(text = { Text(item.label) }, onClick = {
                            open = false
                            item.onClick()
                        })
                    }
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.Text)

@Composable
fun Supporting(text: String, modifier: Modifier = Modifier, color: Color = Palette.Muted) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    background: Color = Palette.Card,
    borderColor: Color = Palette.Border,
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = background,
        border = BorderStroke(1.dp, borderColor),
        modifier = if (onClick == null) base else base.clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun Banner(title: String, text: String, color: Color = Palette.Amber, background: Color = Palette.AmberSoft) {
    AppCard(background = background, borderColor = background) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = color)
        Supporting(text)
    }
}

@Composable
fun Pill(text: String, color: Color = Palette.Primary, background: Color = Palette.PrimarySoft) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(background).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** Selectable chip used for filters and choices. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) Palette.Primary else Palette.Neutral,
        modifier = modifier.heightIn(min = 40.dp),
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Palette.Card else Palette.Text,
            )
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Primary, contentColor = Palette.Card),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

enum class Tone { NEUTRAL, AMBER, DANGER }

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.NEUTRAL,
    enabled: Boolean = true,
) {
    val (color, background) = when (tone) {
        Tone.NEUTRAL -> Palette.Primary to Palette.Card
        Tone.AMBER -> Palette.Amber to Palette.AmberSoft
        Tone.DANGER -> Palette.Error to Palette.ErrorSoft
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        border = BorderStroke(1.dp, if (tone == Tone.NEUTRAL) Palette.Border else color),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = background, contentColor = color),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Labelled white input box. */
@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    error: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    var visible by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.Muted)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            isError = error,
            placeholder = if (placeholder.isEmpty()) null else ({ Text(placeholder, color = Palette.Muted) }),
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else keyboard,
                capitalization = capitalization,
                autoCorrectEnabled = false,
            ),
            visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = if (!password) null else ({
                Icon(
                    painterResource(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye),
                    if (visible) "Hide password" else "Show password",
                    tint = Palette.Muted,
                    modifier = Modifier.clickable { visible = !visible }.padding(12.dp).size(22.dp),
                )
            }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Palette.Card,
                unfocusedContainerColor = Palette.Card,
                errorContainerColor = Palette.Card,
                unfocusedBorderColor = Palette.Border,
                focusedBorderColor = Palette.Primary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** List row: icon, two lines of text that wrap instead of being cut off, and a status pill. */
@Composable
fun RecordRow(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    pill: String,
    onClick: (() -> Unit)? = null,
    pillColor: Color = Palette.Primary,
    pillBackground: Color = Palette.PrimarySoft,
    leading: (@Composable () -> Unit)? = null,
) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            leading?.invoke()
            IconTile(icon, size = 40.dp, background = Palette.Neutral, tint = Palette.Text)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.Text)
                Supporting(subtitle)
            }
            Pill(pill, pillColor, pillBackground)
        }
    }
}

@Composable
fun EmptyState(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    AppCard {
        SectionTitle(title)
        Supporting(text)
        if (action != null) {
            Gap(12.dp)
            PrimaryButton(action, onAction)
        }
    }
}

/** Grey placeholder bars shown while data loads. */
@Composable
fun Loading(title: String = "Loading entries") {
    AppCard {
        Text(title, style = MaterialTheme.typography.titleSmall)
        listOf(1f, 0.8f).forEach { fraction ->
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth(fraction).height(16.dp).clip(CircleShape).background(Palette.Neutral))
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Card,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Supporting(text) },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(dismiss, onDismiss, Modifier.weight(1f), Tone.AMBER)
                SecondaryButton(confirm, onConfirm, Modifier.weight(1f), Tone.DANGER)
            }
        },
    )
}

@Composable
fun LabelValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.Muted, modifier = Modifier.width(112.dp))
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge, color = Palette.Text, modifier = Modifier.weight(1f))
    }
}
