package com.sitelog.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.sitelog.app.data.Decision
import com.sitelog.app.data.ExcelStore
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The real activity from first start to saved entries, a returning driver, and a new sign-in. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xhdpi")
class AppFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) =
        rule.waitUntil(timeoutMillis = 30_000) {
            rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }

    private fun type(field: Int, value: String) {
        val node = rule.onAllNodes(hasSetTextAction())[field]
        node.performScrollTo()
        node.performTextClearance()
        node.performTextInput(value)
    }

    private fun press(text: String) =
        rule.onNode(hasText(text, substring = false) and hasClickAction()).performScrollTo().performClick()

    private fun startTypedEntry() {
        rule.onAllNodesWithText("Open Camera")[0].performScrollTo().performClick()
        waitFor("Type the number without a photo")
        press("Type the number without a photo")
        waitFor("Review detected entry")
    }

    @Test
    fun setUpLogEntriesAndSignInAgain() {
        waitFor("Set up this phone")
        type(0, "Ravi Kumar")
        type(1, "ravi.kumar")
        type(2, "9876543210")
        type(3, "secret-1")
        type(4, "secret-1")
        press("Create account")

        waitFor("Your modules")
        press("Face Recognition")
        waitFor("Face Recognition is coming soon")
        press("Vehicle Plate")
        waitFor("No entries yet")

        startTypedEntry()
        type(0, "mh12cp5156")
        waitFor("Maharashtra")
        type(1, "98111")
        type(2, "A. Sharma")
        press("Approve entry")
        waitFor("Latest entries")
        waitFor("MH 12 CP 5156")

        // The same driver returns: the history appears and the name is filled in.
        startTypedEntry()
        type(1, "98111")
        waitFor("Seen before: A. Sharma")
        type(0, "GJ01RN6852")
        waitFor("Gujarat")
        press("Reject and record")
        waitFor("Latest entries") // back on the module screen once the entry is saved
        waitFor("GJ 01 RN 6852")

        rule.onNodeWithContentDescription("Back").performClick()
        waitFor("2 entries today")
        press("Open database")
        waitFor("2 shown")
        rule.onNodeWithContentDescription("Back").performClick()

        waitFor("Your modules")
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Sign out").performClick()
        waitFor("Use your site credentials")
        type(0, "9876543210")
        type(1, "wrong-password")
        press("Sign in")
        waitFor("Incorrect user ID")
        type(1, "secret-1")
        press("Sign in")
        waitFor("2 entries today")

        val saved = ExcelStore(File(rule.activity.filesDir, "sitelog.xlsx")).entries()
        assertEquals(listOf("GJ 01 RN 6852", "MH 12 CP 5156"), saved.map { it.plate })
        assertEquals(listOf(Decision.REJECTED, Decision.APPROVED), saved.map { it.decision })
        assertEquals("A. Sharma", saved[0].visitorName)
        assertEquals("ravi.kumar", saved[0].markedBy)
    }
}
