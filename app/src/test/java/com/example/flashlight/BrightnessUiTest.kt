package com.example.flashlight

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.graphics.Insets
import android.view.WindowInsets
import android.widget.TextView
import android.widget.Toolbar
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.ListPopupWindow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class BrightnessUiTest {
    private fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
    private fun all(a: MainActivity) = views(a.findViewById(android.R.id.content))
    private fun edit(a: MainActivity, tag: String) = all(a).single { it.tag == tag } as EditText
    private fun model(a: MainActivity) = FlashlightCatalog.fromJson(a.assets.open("flashlight-models.json")
        .bufferedReader().use { it.readText() }).model("gekko_1_1w")
    private fun selectModel(a: MainActivity, index: Int) {
        val selector = all(a).single { it.tag == "flashlight_model" } as AutoCompleteTextView
        val expected = selector.adapter.getItem(index).toString()
        assertTrue(selector.performClick())
        assertTrue(selector.isPopupShowing)
        val popup = ReflectionHelpers.getField<ListPopupWindow>(selector, "mPopup")
        val list = requireNotNull(popup.listView)
        val row = list.adapter.getView(index, null, list)
        assertTrue(list.performItemClick(row, index, list.adapter.getItemId(index)))
        assertEquals(expected, selector.text.toString())
    }
    @Test fun eitherInputUpdatesPartnerAndEncodesTheCorrectProtocolFields() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        assertEquals("3000", edit(a,"main_current").text.toString())
        assertEquals("1100", edit(a,"main_flux").text.toString())
        edit(a,"main_current").setText("1000")
        assertEquals(BrightnessFields.format(model(a).lumens(1006)), edit(a,"main_flux").text.toString())
        edit(a,"additional_flux").setText("351")
        assertEquals("740", edit(a,"additional_current").text.toString())
        assertEquals("351", edit(a,"additional_flux").text.toString())
        assertEquals("1000", edit(a,"main_current").text.toString())
        val state = Bundle(); controller.saveInstanceState(state)
        assertEquals(101, state.getIntArray("draft0")!![14])
        assertEquals(106, state.getIntArray("draft0")!![15])
        controller.pause().stop().destroy()
    }
    @Test fun presetsUseTheSelectedModelAndOnlyUpdateTheChosenMode() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        fun choosePreset(field: String, position: Int, expectedOption: String) {
            assertTrue(all(activity).single { it.tag == "${field}_presets" }.performClick())
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog
            val list = requireNotNull(dialog.listView)
            assertEquals(5, list.adapter.count)
            assertTrue(list.adapter.getItem(position).toString().contains(expectedOption))
            list.performItemClick(null, position, list.adapter.getItemId(position))
        }

        choosePreset("main", 3, "350 лм")
        assertEquals("350", edit(activity, "main_flux").text.toString())
        val mainCurrent = edit(activity, "main_current").text.toString()
        assertEquals("740", mainCurrent)

        val toolbar = all(activity).filterIsInstance<Toolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        selectModel(activity, 1)
        activity.onBackPressed()

        choosePreset("additional", 3, "300 лм")
        assertEquals("300", edit(activity, "additional_flux").text.toString())
        assertEquals(mainCurrent, edit(activity, "main_current").text.toString())
        val additionalCurrent = edit(activity, "additional_current").text.toString().toInt()
        val state = Bundle()
        controller.saveInstanceState(state)
        assertEquals(740, additionalCurrent)
        assertEquals(101, state.getIntArray("draft0")!![14])
        choosePreset("additional", 0, "1 лм")
        controller.saveInstanceState(state)
        assertEquals(1, state.getIntArray("draft0")!![14])
        edit(activity, "additional_flux").setText("45")
        assertEquals("45", edit(activity, "additional_flux").text.toString())
        assertNotEquals(additionalCurrent.toString(), edit(activity, "additional_current").text.toString())
        controller.pause().stop().destroy()
    }

    @Test fun modelSelectionPreservesBothCurrentsAndPersistsAcrossLaunches() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        edit(a,"additional_current").setText("1000")
        val toolbar = all(a).filterIsInstance<Toolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId,0)
        selectModel(a,1)
        assertEquals("3000",edit(a,"main_current").text.toString())
        assertEquals("900",edit(a,"main_flux").text.toString())
        assertTrue(all(a).filterIsInstance<TextView>().any { it.text.toString() == "1.0 — до 900 лм при 3 А" })
        assertEquals("1006",edit(a,"additional_current").text.toString())
        assertEquals("gekko_1_0",a.getSharedPreferences("UIs",0).getString("flashlight_model_id",null))
        a.onBackPressed()
        controller.pause().stop().destroy()
        val reopened = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals("900",edit(reopened.get(),"main_flux").text.toString())
        reopened.pause().stop().destroy()
    }
    @Test fun rawLumenInputAndInvalidInputSurviveRecreation() {
        for (raw in listOf("351", "", "1200")) {
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            edit(controller.get(),"main_flux").setText(raw)
            val state = Bundle(); controller.saveInstanceState(state)
            controller.pause().stop().destroy()
            val restored = Robolectric.buildActivity(MainActivity::class.java).create(state).start().resume().visible()
            val a = restored.get()
            assertEquals(raw,edit(a,"main_flux").text.toString())
            if (raw != "351") {
                assertNull(edit(a,"main_flux").error)
                assertEquals("",edit(a,"main_current").text.toString())
            }
            restored.pause().stop().destroy()
        }
    }
    @Test fun doneWarnsAndDismissingTheKeyboardClampsCurrentAndFlux() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        val flux = edit(a, "main_flux")
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        fun keyboard(visible: Boolean) {
            val ime = WindowInsets.Type.ime()
            root.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(ime, if (visible) Insets.of(0, 0, 300, 300) else Insets.NONE)
                .setVisible(ime, visible).build())
        }
        fun outOfRange(field: EditText, raw: String, limit: String, warning: String) {
            field.requestFocus()
            keyboard(true)
            field.setText(raw)
            assertNull(field.error)
            field.onEditorAction(EditorInfo.IME_ACTION_DONE)
            assertEquals(warning, field.error.toString())
            assertEquals(limit, field.text.toString())
            assertTrue(field.hasFocus())
            keyboard(false)
            assertEquals(limit, field.text.toString())
            assertNull(field.error)
        }
        outOfRange(flux, "0", "1", "Введите целое число от 1 до 1100 лм")
        assertEquals("3", edit(a, "main_current").text.toString())
        outOfRange(flux, "1200", "1100", "Введите целое число от 1 до 1100 лм")
        val toolbar = all(a).filterIsInstance<Toolbar>().single()
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId, 0)
        selectModel(a, 1)
        a.onBackPressed()
        outOfRange(flux, "1100", "900", "Введите целое число от 1 до 900 лм")
        val current = edit(a, "main_current")
        val currentWarning = "Введите целое число от 3 до 3000 мА"
        outOfRange(current, "2", "3", currentWarning)
        outOfRange(current, "3001", "3000", currentWarning)
        assertEquals("900", flux.text.toString())
        assertEquals("3000", edit(a, "main_current").text.toString())

        current.requestFocus()
        keyboard(true)
        current.setText("750")
        assertEquals("750", current.text.toString())
        assertEquals("300", flux.text.toString())
        current.onEditorAction(EditorInfo.IME_ACTION_DONE)
        assertEquals("740", current.text.toString())
        assertEquals("300", flux.text.toString())

        flux.requestFocus()
        keyboard(true)
        flux.setText("102")
        assertEquals("102", flux.text.toString())
        assertEquals("235", current.text.toString())
        keyboard(false)
        assertEquals("100", flux.text.toString())
        assertEquals("235", current.text.toString())
        controller.pause().stop().destroy()
    }

    @Test fun pastedFractionsAreRejectedInBothBrightnessFields() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        for ((tag, fraction) in listOf("main_flux" to "33,5", "main_current" to "77.5")) {
            val field = edit(a, tag)
            val value = field.text.toString()
            field.text!!.replace(0, field.text!!.length, fraction)
            assertEquals(value, field.text.toString())
        }
        controller.pause().stop().destroy()
    }
    @Test fun pairedFieldsHaveEqualWidthsOnANarrowScreen() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY))
        root.layout(0,0,320,640)
        val left=edit(a,"main_current"); val right=edit(a,"main_flux")
        assertTrue(left.measuredWidth>0)
        assertEquals(left.measuredWidth,right.measuredWidth)
        assertEquals(left.measuredHeight,right.measuredHeight)
        controller.pause().stop().destroy()
    }
}
