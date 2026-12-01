package com.sitelog.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sitelog.app.R
import com.sitelog.app.security.Passwords
import com.sitelog.app.ui.Field
import com.sitelog.app.ui.Gap
import com.sitelog.app.ui.IconTile
import com.sitelog.app.ui.Page
import com.sitelog.app.ui.Palette
import com.sitelog.app.ui.PrimaryButton
import com.sitelog.app.ui.Supporting

@Composable
private fun Brand() {
    IconTile(R.drawable.ic_logo, size = 40.dp, background = Palette.Primary, tint = Palette.Card)
    Gap(12.dp)
    Text("SiteLog", style = MaterialTheme.typography.displaySmall, color = Palette.Text)
    Supporting("Field entry for site teams")
}

@Composable
fun LoginScreen(
    error: String?,
    busy: Boolean,
    onSignIn: (login: String, password: String) -> Unit,
    initialLogin: String = "",
) {
    var login by rememberSaveable { mutableStateOf(initialLogin) }
    var password by rememberSaveable { mutableStateOf("") }
    Page(horizontal = 24.dp) {
        Gap(48.dp)
        Brand()
        Gap(40.dp)
        Text("Sign in", style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        Gap(4.dp)
        Supporting("Use your site credentials to continue.")
        Gap()
        Field("User ID or phone number", login, { login = it }, error = error != null)
        Gap()
        Field("Password", password, { password = it }, password = true, error = error != null)
        if (error != null) {
            Gap(12.dp)
            Supporting(error, color = Palette.Error)
        }
        Gap(20.dp)
        PrimaryButton(
            if (busy) "Signing in…" else "Sign in",
            { onSignIn(login, password) },
            enabled = !busy && login.isNotBlank() && password.isNotEmpty(),
        )
        Gap(24.dp)
        Supporting("Need access? Contact your site supervisor.")
    }
}

/** First start: there are no accounts yet, so the person setting up the phone becomes the supervisor. */
@Composable
fun SetupScreen(
    error: String?,
    busy: Boolean,
    onCreate: (userId: String, phone: String, name: String, password: String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var userId by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    val mismatch = repeat.isNotEmpty() && repeat != password
    Page(horizontal = 24.dp) {
        Gap(24.dp)
        Brand()
        Gap(32.dp)
        Text("Set up this phone", style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        Gap(4.dp)
        Supporting("Create the supervisor account. It is saved in the Excel database on this phone.")
        Gap()
        Field("Your name", name, { name = it })
        Gap()
        Field("User ID", userId, { userId = it }, placeholder = "for example ravi.kumar")
        Gap()
        Field("Phone number (optional)", phone, { phone = it }, keyboard = KeyboardType.Phone)
        Gap()
        Field("Password (at least ${Passwords.MIN_LENGTH} characters)", password, { password = it }, password = true)
        Gap()
        Field("Repeat password", repeat, { repeat = it }, password = true, error = mismatch)
        val message = if (mismatch) "The passwords do not match." else error
        if (message != null) {
            Gap(12.dp)
            Supporting(message, color = Palette.Error)
        }
        Gap(20.dp)
        PrimaryButton(
            if (busy) "Creating…" else "Create account",
            { onCreate(userId, phone, name, password) },
            enabled = !busy && name.isNotBlank() && userId.isNotBlank() &&
                password.length >= Passwords.MIN_LENGTH && repeat == password,
        )
    }
}
