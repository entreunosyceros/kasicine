package com.shieldstream.tv.settings.update

import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.domain.AppUpdate
import com.shieldstream.tv.domain.UpdateState
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land")
class UpdateDialogTest {
    private val compose = createComposeRule()
    private val activity = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val context = ApplicationProvider.getApplicationContext<Context>()
                shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
                base.evaluate()
            }
        }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(activity).around(compose)

    @Test fun `notes begin at header and every paragraph can receive D-pad focus`() {
        val lines = (1..15).map { "Release note $it" }
        val update = AppUpdate("0.1.7", 8, lines.joinToString("\n"), "", 100, "")
        compose.setContent { UpdateDialog(UpdateState.Available("0.1.6", update), {}, {}, {}, {}, {}, {}) }
        val header = compose.onNodeWithTag("update-header")
        header.assertIsFocused()
        header.performKeyInput { pressKey(Key.DirectionDown) }
        lines.forEachIndexed { index, text ->
            val node = compose.onNodeWithText(text)
            node.assertIsFocused()
            if (index < lines.lastIndex) node.performKeyInput { pressKey(Key.DirectionDown) }
        }
        for (text in lines.asReversed().dropLast(1)) {
            compose.onNodeWithText(text).performKeyInput { pressKey(Key.DirectionUp) }
        }
        compose.onNodeWithText(lines.first()).performKeyInput { pressKey(Key.DirectionUp) }
        header.assertIsFocused()
    }

    @Test fun `long notes preserve all words and blank lines`() {
        val paragraph = (1..80).joinToString(" ") { "word$it" }
        assertEquals(paragraph, noteBlocks(paragraph).joinToString(" "))
        assertEquals(listOf("# Header", "", "- Item"), noteBlocks("# Header\n\n- Item"))
        assertEquals(listOf(""), noteBlocks(""))
    }
}
