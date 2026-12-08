package com.example.flashlight

import android.view.View
import android.view.ViewGroup
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toolbar
import android.window.OnBackInvokedCallback
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class MainActivityUiTest {
    @Test fun eepromExportIncludesUnsavedEditsFromMultipleUiTabs() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val main = root.findViewWithTag<EditText>("main_current")
        main.setText("77")
        views(root).filterIsInstance<TextView>().single { it.text.toString() == "UI 2" }.performClick()
        main.setText("235")
        val save = root.findViewWithTag<Button>("export_profiles_eep")
        assertFalse(save.isShown)
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertTrue(save.isShown)
        save.performClick()
        val shadow = org.robolectric.Shadows.shadowOf(activity)
        val request = shadow.nextStartedActivityForResult
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
        assertEquals("gekko-ui-profiles.eep", request.intent.getStringExtra(android.content.Intent.EXTRA_TITLE))
        val output = java.io.File.createTempFile("profiles", ".eep", activity.cacheDir)
        shadow.receiveResult(request.intent, android.app.Activity.RESULT_OK,
            android.content.Intent().setData(android.net.Uri.fromFile(output)))
        val records = output.readLines()
        assertEquals(listOf(":0C000000", ":0C001000", ":0C002000", ":0C003000"),
            records.take(4).map { it.take(9) })
        assertEquals("3F", records[0].dropLast(2).takeLast(2))
        assertEquals("52", records[2].dropLast(2).takeLast(2))
        assertEquals(":00000001FF", records.last())
        assertEquals("Сохранить UI (.eep)", save.text)
        controller.pause().stop().destroy()
    }

    @Test fun eepromImportUpdatesSelectedProfileAndPersistsIt() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val prefs = activity.getSharedPreferences("UIs", android.content.Context.MODE_PRIVATE)
        val repository = AppRepository(prefs)
        val untouched = repository.profile(2)
        val profiles = (0..3).map(ProfileConfig::default).toMutableList()
        profiles[0] = profiles[0].copy(
            truniteEnabled = true, truniteStartup = TruniteStartup.HI,
            truniteMed = 82, truniteHi = 101, truniteTurbo5a = true,
            truniteMoonlight3ma = true,
        )
        val contents = EepromProfileExport.encode(profiles)
        val source = java.io.File.createTempFile("profiles", ".eep", activity.cacheDir)
        source.writeText(contents.lineSequence().first() + "\n:00000001FF\n")
        val load = root.findViewWithTag<Button>("import_profiles_eep")
        assertEquals("Загрузить UI (.eep)", load.text)
        assertFalse(load.isShown)
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertTrue(load.isShown)
        load.performClick()
        val shadow = org.robolectric.Shadows.shadowOf(activity)
        val request = shadow.nextStartedActivityForResult
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, request.intent.action)
        shadow.receiveResult(request.intent, android.app.Activity.RESULT_OK,
            android.content.Intent().setData(android.net.Uri.fromFile(source)))
        assertTrue(root.findViewWithTag<CheckBox>("trunite_ui").isChecked)
        assertTrue(root.findViewWithTag<Switch>("trunite_turbo_5a").isChecked)
        assertEquals("Hi", root.findViewWithTag<AutoCompleteTextView>("trunite_startup").text.toString())
        assertEquals(profiles[0], repository.profile(0))
        assertEquals(untouched, repository.profile(2))
        controller.pause().stop().destroy()
    }

    @Test fun calibrationFollowsUnlockTestAndKeepsInvalidVoltageFromSending() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val allViews = views(root)
        val toolbar = allViews.filterIsInstance<Toolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        val labels = allViews.filterIsInstance<TextView>()
        val buttons = allViews.filterIsInstance<Button>()
        val voltageLabel = labels.single { it.text.toString() == "Напряжение аккумулятора" }
        assertTrue(labels.any { it.text.toString() == "Калибровка вольтметра" })
        assertFalse(labels.any { it.text.toString() == "Порог термоконтроля" })
        val unlock = buttons.single { it.text.toString() == "Тест — разблокировка" }
        val exportImport = labels.single { it.text.toString() == "Экспорт-импорт" }
        assertTrue(allViews.indexOf(unlock) < allViews.indexOf(exportImport))
        assertTrue(allViews.indexOf(exportImport) < allViews.indexOf(voltageLabel))
        assertSame(exportImport.parent, root.findViewWithTag<Button>("export_profiles_eep").parent)
        assertSame(exportImport.parent, root.findViewWithTag<Button>("import_profiles_eep").parent)
        buttons.single { it.contentDescription == "Пояснение: Напряжение аккумулятора" }.performClick()
        val help = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        val helpText = help.findViewById<TextView>(android.R.id.message).text.toString()
        assertTrue(helpText.contains("При первом запуске после выхода из загрузчика"))
        assertFalse(helpText.contains("15"))
        help.dismiss()
        val voltage = root.findViewById<EditText>(voltageLabel.labelFor)
        voltage.setText("4,9")
        buttons.single { it.text.toString() == "Записать напряжение" }.performClick()
        assertNotNull(voltage.error)
        val state = android.os.Bundle()
        controller.saveInstanceState(state)
        assertEquals("4,9", state.getString("calibrationVoltage"))
        controller.pause().stop().destroy()
    }

    @Test fun instructionsMenuOpensBundledManualAndHelpWithoutChangingDraft() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val input = numericInputs(root).first()
        input.setText("77")
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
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
        activity.onBackPressed()
        assertTrue(instructions.isVisible)
        controller.pause().stop().destroy()
    }

    @Test fun milliampInputsMapToOriginalMainAndAdditionalProtocolPositions() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val inputs = numericInputs(root).filter { it.tag?.toString()?.endsWith("_current") == true }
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
        val input = numericInputs(root).first()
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
    private fun numericInputs(root: View) = views(root).filterIsInstance<EditText>()
        .filterNot { it is AutoCompleteTextView }

    private fun views(root: View): List<View> = listOf(root) + if (root is ViewGroup)
        (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()

    @Test fun settingsGearAndSystemBackReturnToMainWithoutFinishing() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
        assertNotNull(toolbar.menu.getItem(0).icon)
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertEquals("Настройки", toolbar.title)
        assertNull(toolbar.subtitle)
        assertNotNull(toolbar.navigationIcon)
        val callback = ReflectionHelpers.getField<OnBackInvokedCallback?>(activity, "backCallback")
        requireNotNull(callback).onBackInvoked()
        assertEquals("Gekko UI Patched", toolbar.title)
        assertFalse(activity.isFinishing)
        assertNull(toolbar.navigationIcon)
        assertNull(ReflectionHelpers.getField<OnBackInvokedCallback?>(activity, "backCallback"))
        controller.pause().stop().destroy()
    }

    @Test fun switchingFolderTabsRetainsUnsavedLevels() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val all = views(root)
        val edits = numericInputs(root)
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

    @Test fun truniteChangesVisibleOptionsAndKeepsIndependentProfileDrafts() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val all = views(root)
        fun tagged(tag: String) = all.single { it.tag == tag }
        fun tab(profile: Int) = all.filterIsInstance<TextView>().single { it.text.toString() == "UI $profile" }
        val check = tagged("trunite_ui") as CheckBox
        val startup = tagged("trunite_startup") as AutoCompleteTextView
        val second = tagged("button_slot_1") as AutoCompleteTextView
        val legacyMain = tagged("main_current") as EditText
        val turbo5a = tagged("trunite_turbo_5a") as Switch
        val moonlight3ma = tagged("trunite_moonlight_3ma") as Switch
        assertFalse(check.isChecked)
        assertTrue(legacyMain.isShown)
        assertEquals("Max", second.adapter.getItem(2))
        assertEquals("Вольтметр", second.adapter.getItem(15))
        assertEquals(16, second.adapter.count)
        assertTrue(tagged("discrete_adjustment").isShown)
        assertFalse(turbo5a.isShown)
        assertFalse(moonlight3ma.isShown)
        legacyMain.setText("77")

        check.performClick()
        assertFalse(tagged("button_slot_0").isShown)
        assertFalse(legacyMain.isShown)
        val actions = (0 until second.adapter.count).map { second.adapter.getItem(it).toString() }
        assertFalse(actions.any { it in setOf("Max", "Доп. режим", "Дискрет/рампинг") })
        assertFalse(tagged("discrete_adjustment").isShown)
        assertTrue(turbo5a.isShown)
        assertTrue(moonlight3ma.isShown)
        turbo5a.performClick()
        moonlight3ma.performClick()
        val voltmeter = actions.indexOf("Вольтметр")
        assertTrue(voltmeter >= 0)
        second.onItemClickListener.onItemClick(null, null, voltmeter, voltmeter.toLong())
        assertEquals(13, actions.size)
        assertFalse(actions.any { it.startsWith("Переключить уровень") })
        startup.onItemClickListener.onItemClick(null, null, 2, 2L)
        assertTrue(tagged("trunite_med_current").isShown)
        assertTrue(tagged("trunite_hi_current").isShown)
        (tagged("trunite_med_current") as EditText).setText(LevelCurrent.milliamps(87).toString())
        (tagged("trunite_hi_current") as EditText).setText(LevelCurrent.milliamps(112).toString())
        assertTrue(all.filterIsInstance<TextView>().single { it.text.contains("LUT 63") }.isShown)

        tab(1).performClick()
        assertFalse(check.isChecked)
        check.performClick()
        assertFalse(turbo5a.isChecked)
        assertFalse(moonlight3ma.isChecked)
        startup.onItemClickListener.onItemClick(null, null, 1, 1L)
        tab(0).performClick()
        assertTrue(check.isChecked)
        assertEquals("Hi", startup.text.toString())
        assertEquals("Вольтметр", second.text.toString())
        assertTrue(turbo5a.isChecked)
        assertTrue(moonlight3ma.isChecked)

        val state = android.os.Bundle()
        controller.saveInstanceState(state)
        val ui0 = ProfileConfig.restore(0, state.getIntArray("draft0"))
        val ui1 = ProfileConfig.restore(1, state.getIntArray("draft1"))
        assertEquals(15, ui0.buttonActions[1])
        assertEquals(0, ui0.buttonActions[2])
        assertEquals(0, ui0.buttonActions[3])
        assertTrue(ui0.truniteTurbo5a)
        assertTrue(ui0.truniteMoonlight3ma)
        assertEquals(TruniteStartup.HI, ui0.truniteStartup)
        assertEquals(87, ui0.truniteMed)
        assertEquals(112, ui0.truniteHi)
        assertEquals(TruniteStartup.MED, ui1.truniteStartup)
        assertEquals(63, ui0.startupLevel)
        check.performClick()
        assertTrue(tagged("button_slot_0").isShown)
        assertEquals(16, second.adapter.count)
        assertEquals("77", legacyMain.text.toString())
        controller.pause().stop().destroy()
    }

    @Test fun smallerKeyboardViewportDoesNotCompressFields() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        fun measure(height: Int) {
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1080, height)
        }
        measure(1920)
        val inputs = numericInputs(root).filter { it.isShown }
        assertEquals(4, inputs.size)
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
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
        assertNotNull(toolbar.menu.getItem(0).icon)
        assertNull(toolbar.subtitle)
        val texts = views(root).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
        assertTrue("Ток и поток режимов" in texts)
        assertTrue("Опции" in texts)
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertEquals("Настройки", toolbar.title)
        assertNull(toolbar.subtitle)
        val inputs = numericInputs(root).filter { it.isShown }
        assertEquals(4, inputs.size)
        inputs[0].setText("9.5")
        inputs[1].setText("1")
        inputs[2].setText("2.5")
        views(root).single { it.contentDescription?.toString() == "Вернуться к профилю" }.performClick()
        assertEquals("Gekko UI Patched", toolbar.title)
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
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
        assertNull(toolbar.subtitle)
        assertEquals("Battery check", activity.resources.getStringArray(R.array.slot1)[4])
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        assertEquals("Settings", toolbar.title)
        assertNull(toolbar.subtitle)
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "fr")
    fun otherSystemLanguagesFallBackToEnglishIncludingCorrectionHelp() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val toolbar = views(root).filterIsInstance<Toolbar>().single()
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
