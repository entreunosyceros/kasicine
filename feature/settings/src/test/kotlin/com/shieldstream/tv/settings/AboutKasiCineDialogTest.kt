package com.shieldstream.tv.settings

import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.model.AppLanguage
import com.shieldstream.tv.model.Lang
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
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
class AboutKasiCineDialogTest {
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
    private lateinit var previous: AppLanguage
    @Before fun language() { previous = Lang.current; Lang.current = AppLanguage.EN }
    @After fun restore() { Lang.current = previous }

    @Test fun `dialog opens with logo version and focus at the beginning and can reopen there`() {
        val open = mutableStateOf(true)
        compose.setContent { if (open.value) AboutKasiCineDialog("0.1.6", "7", onClose = { open.value = false }) }
        val header = compose.onNodeWithTag("about-header")
        header.assertIsDisplayed().assertIsFocused()
        compose.onNodeWithContentDescription("KasiCine").assertIsDisplayed()
        compose.onNodeWithText("Version 0.1.6 · Build 7").assertIsDisplayed()
        val description = compose.onNodeWithText("KasiCine is an open-source Android TV media center for organizing, exploring and playing movies and series.")
        description.assertIsDisplayed()
        header.performKeyInput { pressKey(Key.DirectionDown) }
        description.assertIsFocused()
        compose.onNodeWithText("Close").performScrollTo().performClick()
        header.assertDoesNotExist()
        compose.runOnIdle { open.value = true }
        header.assertIsDisplayed().assertIsFocused()
        description.assertIsDisplayed()
    }
}
