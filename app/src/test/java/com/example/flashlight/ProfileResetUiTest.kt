package com.example.flashlight

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class ProfileResetUiTest {
    // Original application presets: independent fixtures prevent all UIs being reset to UI0.
    private val factory = arrayOf(
        intArrayOf(0,2,0,0,0,4,0,0,0,0,0,0,1,1,100,120),
        intArrayOf(1,1,0,0,0,4,0,0,13,0,0,1,0,1,100,120),
        intArrayOf(2,2,0,3,5,4,6,10,14,11,0,1,0,1,100,120),
        intArrayOf(3,2,0,3,0,4,8,10,12,0,0,0,1,0,100,120))
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("UIs",Context.MODE_PRIVATE)
    private fun custom(profile: Int) = factory[profile].copyOf().apply {
        for (i in 1..9) this[i] = (this[i]+1)%15
        for (i in 10..13) this[i] = 1-this[i]
        this[14]=37;this[15]=84
    }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup)
        (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun all(a: MainActivity) = views(a.findViewById(android.R.id.content))
    private fun dialog(a: MainActivity): AlertDialog {
        assertTrue(all(a).single { it.tag=="reset_profile" }.performClick())
        return ShadowDialog.getLatestDialog() as AlertDialog
    }
    @Test fun confirmedResetRestoresEachOriginalPresetAndLeavesOtherSettingsAlone() {
        val repo=AppRepository(prefs)
        for (i in 0..3) repo.saveProfile(ProfileConfig.restore(i, custom(i)))
        repo.saveModelId("gekko_1_0")
        val timing=TransmissionSettings.parse("45","1.5","2")
        repo.saveSettings(timing)
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=controller.get()
        for (profile in 0..3) {
            all(a).filterIsInstance<TextView>().single { it.text.toString()=="UI $profile" }.performClick()
            val confirm=dialog(a)
            assertEquals("Сбросить этот UI к заводскому состоянию?", confirm.findViewById<TextView>(android.R.id.message)!!.text.toString())
            assertArrayEquals(custom(profile),repo.profile(profile).toLegacyValues()) // Opening the dialog does not reset anything.
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); shadowOf(android.os.Looper.getMainLooper()).idle()
            assertArrayEquals(factory[profile],repo.profile(profile).toLegacyValues())
            val state=Bundle();controller.saveInstanceState(state)
            assertArrayEquals(factory[profile],state.getIntArray("draft$profile"))
            for (other in 0..3) assertArrayEquals(if (other<=profile) factory[other] else custom(other),repo.profile(other).toLegacyValues())
            assertEquals(timing,repo.settings())
            assertEquals("gekko_1_0",repo.modelId())
            assertEquals("3000",(all(a).single { it.tag=="main_current" } as TextInputEditText).text.toString())
            assertEquals("900",(all(a).single { it.tag=="main_flux" } as TextInputEditText).text.toString())
            assertNull(shadowOf(a).nextStartedActivity)
        }
        controller.pause().stop().destroy()
        val reopened=Robolectric.buildActivity(MainActivity::class.java).setup()
        val state=Bundle();reopened.saveInstanceState(state)
        assertArrayEquals(factory[0],state.getIntArray("draft0"))
        reopened.pause().stop().destroy()
    }
    @Test fun cancelKeepsClampedDraftAndConfirmationRestoresFactorySettings() {
        val repo=AppRepository(prefs);repo.saveProfile(ProfileConfig.restore(0, custom(0)))
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=controller.get()
        val flux=all(a).single { it.tag=="main_flux" } as TextInputEditText
        flux.setText("9999")
        dialog(a).getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("1100",flux.text.toString())
        assertArrayEquals(custom(0),repo.profile(0).toLegacyValues())
        dialog(a).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("1100",flux.text.toString())
        assertArrayEquals(factory[0],repo.profile(0).toLegacyValues())
        val state=Bundle();controller.saveInstanceState(state)
        assertArrayEquals(factory[0],state.getIntArray("draft0"))
        controller.pause().stop().destroy()
    }
    @Test fun resettingSelectedProfileKeepsOtherUnsavedDrafts() {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=controller.get()
        val current=all(a).single { it.tag=="main_current" } as TextInputEditText
        current.setText("77")
        all(a).filterIsInstance<TextView>().single { it.text.toString()=="UI 2" }.performClick()
        current.setText("780")
        dialog(a).getButton(AlertDialog.BUTTON_POSITIVE).performClick(); shadowOf(android.os.Looper.getMainLooper()).idle()
        all(a).filterIsInstance<TextView>().single { it.text.toString()=="UI 0" }.performClick()
        assertEquals("77",current.text.toString())
        val state=Bundle();controller.saveInstanceState(state)
        assertEquals(63,state.getIntArray("draft0")!![15])
        assertArrayEquals(factory[2],state.getIntArray("draft2"))
        controller.pause().stop().destroy()
    }
}
