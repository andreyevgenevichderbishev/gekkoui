package com.example.flashlight

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.google.android.material.appbar.MaterialToolbar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class MainActivityUiTest {
    @Test fun instructionsMenuOpensBundledManualAndHelpWithoutChangingDraft() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val input = views(root).filterIsInstance<com.google.android.material.textfield.TextInputEditText>().first()
        input.setText("77")
        val toolbar = views(root).filterIsInstance<MaterialToolbar>().single()
        val instructions = toolbar.menu.getItem(1)
        assertEquals("Инструкции", instructions.title)
        assertNotNull(instructions.icon)
        val menu = instructions.subMenu!!
        assertEquals("Инструкция Gekko", menu.getItem(0).title)
        assertEquals("Помощь", menu.getItem(1).title)
        menu.performIdentifierAction(menu.getItem(0).itemId, 0)
        val intent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(ManualActivity::class.java.name, intent.component!!.className)
        menu.performIdentifierAction(menu.getItem(1).itemId, 0)
        val helpIntent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(ManualActivity::class.java.name, helpIntent.component!!.className)
        assertTrue(helpIntent.getBooleanExtra(ManualActivity.EXTRA_APP_HELP, false))
        assertEquals("77", input.text.toString())
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertFalse(instructions.isVisible)
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(instructions.isVisible)
        controller.pause().stop().destroy()
    }

    @Test fun milliampInputsMapToOriginalMainAndAdditionalProtocolPositions() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val inputs = views(root).filterIsInstance<com.google.android.material.textfield.TextInputEditText>().filter { it.tag?.toString()?.endsWith("_current") == true }
        assertEquals("3000", inputs[0].text.toString())
        assertEquals("693", inputs[1].text.toString())
        val originalState = android.os.Bundle()
        controller.saveInstanceState(originalState)
        assertEquals(120, originalState.getIntArray("draft0")!![15])
        assertEquals(100, originalState.getIntArray("draft0")!![14])
        assertTrue(views(root).filterIsInstance<TextView>().any { it.text.toString() == "1.1W — до 1100 лм при 3 А" })
        inputs[0].setText("77")
        inputs[1].setText("780")
        assertFalse(views(root).filterIsInstance<TextView>().any { it.text.toString().startsWith("Выбранный уровень:") })
        val state = android.os.Bundle()
        controller.saveInstanceState(state)
        val config = state.getIntArray("draft0")!!
        assertEquals(63, config[15]) // Main remains protocol field 15.
        assertEquals(102, config[14]) // Additional remains field 14.
        assertEquals("77", state.getString("current4_mA"))
        controller.pause().stop().destroy()
    }

    @Test fun leavingProfileClampsAnInvalidCurrentBeforeSavingTheDraft() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val input = views(root).filterIsInstance<com.google.android.material.textfield.TextInputEditText>().first()
        val nextTab = views(root).filterIsInstance<TextView>().single { it.text.toString() == "UI 1" }
        input.setText("1")
        nextTab.performClick()
        assertTrue(nextTab.isSelected)
        val state = android.os.Bundle()
        controller.saveInstanceState(state)
        assertEquals(1, state.getIntArray("draft0")!![15])
        controller.pause().stop().destroy()
    }
    @Test fun corruptedStoredDataAndSavedStateDoNotCrashStartup() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        app.getSharedPreferences("UIs", android.content.Context.MODE_PRIVATE).edit()
            .putInt("UI3", 99).putString("T_ns", "invalid")
            .putLong("duration_ns", Long.MAX_VALUE).apply()
        val state = android.os.Bundle().apply {
            putInt("profile", 999)
            putIntArray("draft3", intArrayOf(999))
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).create(state).start().resume().visible()
        val activity = controller.get()
        assertFalse(activity.isFinishing)
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        assertTrue(views(root).filterIsInstance<TextView>().single { it.text.toString() == "UI 3" }.isSelected)
        controller.pause().stop().destroy()
    }
    private fun views(root: View): List<View> = listOf(root) + if (root is ViewGroup)
        (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()

    @Test fun settingsGearAndSystemBackReturnToMainWithoutFinishing() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val toolbar = views(root).filterIsInstance<MaterialToolbar>().single()
        assertNotNull(toolbar.menu.getItem(0).icon)
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertEquals("Настройки передачи", toolbar.title)
        assertNotNull(toolbar.navigationIcon)
        activity.onBackPressedDispatcher.onBackPressed()
        assertEquals("Gekko UI", toolbar.title)
        assertFalse(activity.isFinishing)
        assertNull(toolbar.navigationIcon)
        controller.pause().stop().destroy()
    }

    @Test fun switchingFolderTabsRetainsUnsavedLevels() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val all = views(root)
        val edits = all.filterIsInstance<EditText>().filter { it is com.google.android.material.textfield.TextInputEditText }
        edits[0].setText("77")
        all.filterIsInstance<TextView>().single { it.text.toString() == "UI 1" }.performClick()
        all.filterIsInstance<TextView>().single { it.text.toString() == "UI 0" }.performClick()
        assertEquals("77", edits[0].text.toString())
        controller.pause().stop().destroy()
    }

    @Test fun legacyFlashStateRestoresTheSelectedEepromProfile() {
        val state = android.os.Bundle().apply {
            putInt("profile", 2)
            putBoolean("flash", true)
            putString("current4_mA", "77")
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).create(state).start().resume().visible()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val all = views(root)
        fun textView(label: String) = all.filterIsInstance<TextView>().single { it.text.toString() == label }
        val selectedTab = textView("UI 2")
        val tabRow = selectedTab.parent as ViewGroup
        val tabs = (0 until tabRow.childCount).map { (tabRow.getChildAt(it) as TextView).text.toString() }
        assertEquals(listOf("UI 0", "UI 1", "UI 2", "UI 3"), tabs)
        assertTrue(selectedTab.isSelected)
        val input = all.filterIsInstance<EditText>().single { it.tag == "main_current" }
        assertTrue(input.isShown)
        assertEquals("77", input.text.toString())
        assertTrue(textView("Разблокировать").isShown)
        assertTrue(textView("Записать").isShown)
        controller.pause().stop().destroy()
    }

    @Test fun smallerKeyboardViewportDoesNotCompressFields() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val toolbar = views(root).filterIsInstance<MaterialToolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        fun measure(height: Int) {
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1080, height)
        }
        measure(1920)
        val inputs = views(root).filterIsInstance<com.google.android.material.textfield.TextInputEditText>().filter { it.isShown }
        assertEquals(3, inputs.size)
        val heights = inputs.map { it.measuredHeight }
        assertTrue(heights.all { it > 0 })
        measure(1000)
        assertEquals(heights, inputs.map { it.measuredHeight })
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "ru-night")
    fun nightThemeShowsGearAndToolbarBackSavesSettings() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val toolbar = views(root).filterIsInstance<MaterialToolbar>().single()
        assertNotNull(toolbar.menu.getItem(0).icon)
        assertNull(toolbar.subtitle)
        val texts = views(root).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
        assertTrue("Ток и поток режимов" in texts)
        assertTrue("Опции" in texts)
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertEquals("Параметры телефона", toolbar.subtitle)
        val inputs = views(root).filterIsInstance<com.google.android.material.textfield.TextInputEditText>().filter { it.isShown }
        assertEquals(3, inputs.size)
        inputs[0].setText("9.5")
        inputs[1].setText("1")
        inputs[2].setText("2.5")
        views(root).single { it.contentDescription?.toString() == "Вернуться к профилю" }.performClick()
        assertEquals("Gekko UI", toolbar.title)
        assertNull(toolbar.subtitle)
        assertFalse(activity.isFinishing)
        val prefs = activity.getSharedPreferences("UIs", android.content.Context.MODE_PRIVATE)
        assertEquals(9_500_000L, prefs.getLong("duration_ns", 0))
        assertEquals(2_500_000_000L, prefs.getLong("preparation_ns", 0))
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "en")
    fun englishSystemUsesEnglishUi() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val toolbar = views(root).filterIsInstance<MaterialToolbar>().single()
        assertNull(toolbar.subtitle)
        assertEquals("Battery check", activity.resources.getStringArray(R.array.slot1)[4])
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertEquals("Transmission settings", toolbar.title)
        assertEquals("Phone parameters", toolbar.subtitle)
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "fr")
    fun otherSystemLanguagesFallBackToEnglishIncludingCorrectionHelp() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val toolbar = views(root).filterIsInstance<MaterialToolbar>().single()
        assertNull(toolbar.subtitle)
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        views(root).filterIsInstance<TextView>().filter { it.text.toString() == "?" }[1].performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val message = dialog.findViewById<TextView>(android.R.id.message).text.toString()
        assertTrue(message.contains("Start at 0"))
        assertTrue(message.contains("light pulses"))
        assertFalse(message.contains("Flash 10"))
        dialog.dismiss()
        controller.pause().stop().destroy()
    }
}
