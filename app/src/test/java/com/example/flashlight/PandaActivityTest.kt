package com.example.flashlight

import android.view.ViewGroup
import android.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class PandaActivityTest {
    @Test fun uiRoundTripAndSelectors() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        val root = a.findViewById<ViewGroup>(android.R.id.content)
        fun spinner(id:String) = root.findViewWithTag<Spinner>(id)
        fun button(id:String) = root.findViewWithTag<Button>(id)
        fun tab(index:Int) = root.findViewWithTag<TextView>("tab$index").performClick()
        fun showSettings() {
            val t = root.findViewWithTag<Toolbar>("toolbar")
            t.menu.performIdentifierAction(t.menu.getItem(0).itemId,0)
        }
        fun export(): ProfileFile {
            val shadow = Shadows.shadowOf(a)
            button("export_profiles_eep").performClick()
            val req = shadow.nextStartedActivityForResult.intent
            val file=java.io.File.createTempFile("p4test",".eep",a.cacheDir)
            shadow.receiveResult(req,android.app.Activity.RESULT_OK,android.content.Intent().setData(android.net.Uri.fromFile(file)))
            return file.reader().use(EepromProfileImport::read)
        }
        for(i in 0..11) assertEquals(if(i%2==0) 28 else 27,spinner("gesture$i").count)
        assertEquals("LUT 27",button("moon_lut").text.toString())
        assertEquals("LUT 63",button("main_lut").text.toString())
        for (i in listOf(1,2,3,0)) tab(i)
        showSettings()
        assertEquals(ProfileFile((0..3).map(ProfileConfig::default),0),export())
        spinner("active").setSelection(2)
        a.onBackPressed()
        spinner("gesture0").setSelection(15)
        root.findViewWithTag<CheckBox>("hidden0").isChecked=true
        spinner("turbo").setSelection(1)
        spinner("gesture9").setSelection(26) // Click list skips action 18
        root.findViewWithTag<Switch>("pa3Dark").isChecked=true
        spinner("point1").setSelection(76)
        tab(1)
        showSettings()
        val saved=export()
        assertEquals(2,saved.active)
        val first=saved.profiles.first()
        assertEquals(143,first.actions.first())
        assertEquals(68,first.system)
        assertEquals(27,first.actions[9])
        assertEquals(0,saved.profiles[1].system and 64)
        val ledProfile=first.copy(moon=1,system=64)
        java.io.File("build/p4-interop").apply { mkdirs() }.resolve("led.txt")
            .writeText(LegacyProtocol.profile(ledProfile,0))
        assertEquals(listOf(63,77,101),first.levels)
        val shadow = Shadows.shadowOf(a)
        button("import_profiles_eep").performClick()
        val req=shadow.nextStartedActivityForResult.intent
        val file=java.io.File.createTempFile("imported",".eep",a.cacheDir)
        file.writeText(java.io.File("../panda-ui.eep").readText())
        shadow.receiveResult(req,android.app.Activity.RESULT_OK,android.content.Intent().setData(android.net.Uri.fromFile(file)))
        assertEquals(ProfileFile((0..3).map(ProfileConfig::default),0),export())
        controller.pause().stop().destroy()
    }

    @Test fun pa3CurrentAndFluxEditsReachAllProfilesAndEeprom() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = c.get()
        val root = a.findViewById<ViewGroup>(android.R.id.content)
        fun edit(tag: String) = root.findViewWithTag<EditText>(tag)
        fun tab(n: Int) = root.findViewWithTag<TextView>("tab$n").performClick()
        fun button(tag: String) = root.findViewWithTag<Button>(tag)
        val keys = listOf("moon","main","additional")
        val values = listOf("0,187","0.244","0,319","0.412","0,525","0.694",
            "0,900","1.162","1,499","1.949","2,530","3.28")
        val currents = root.findViewWithTag<Spinner>("low").adapter
        for ((i, value) in values.withIndex()) {
            if (i % 3 == 0) tab(i/3)
            val key = keys[i%3]
            val current = edit(key+"_current")
            current.setText(value)
            current.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
            assertEquals("LUT ${i+1}", button(key+"_lut").text.toString())
            assertEquals(value.replace(',', '.').toDouble(),current.text.toString().replace(',', '.').toDouble(),0.0)
            assertTrue(currents.getItem(i).toString().contains(current.text.toString()))
            val flux = edit(key+"_flux")
            val output = flux.text.toString()
            assertTrue(output.replace(',', '.').toDouble()>0)
            current.setText("77")
            current.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
            flux.setText(output)
            flux.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
            assertEquals("LUT ${i+1}", button(key+"_lut").text.toString())
        }
        val toolbar=root.findViewWithTag<Toolbar>("toolbar")
        toolbar.menu.performIdentifierAction(toolbar.menu.getItem(0).itemId,0)
        button("export_profiles_eep").performClick()
        val shadow=Shadows.shadowOf(a)
        val request=shadow.nextStartedActivityForResult.intent
        val file=java.io.File.createTempFile("pa3",".eep",a.cacheDir)
        shadow.receiveResult(request,android.app.Activity.RESULT_OK,android.content.Intent().setData(android.net.Uri.fromFile(file)))
        val profiles=file.reader().use(EepromProfileImport::read).profiles
        assertEquals((1..12).toList(),profiles.flatMap { listOf(it.moon,it.main,it.extra) })
        java.io.File("build/p4-interop").apply { mkdirs() }.resolve("pa3.txt").writeText(LegacyProtocol.all(profiles,0))
        c.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "en")
    fun englishAndState() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val root = c.get().findViewById<ViewGroup>(android.R.id.content)
        root.findViewWithTag<Spinner>("ticks").setSelection(27)
        c.recreate()
        val restored=c.get().findViewById<ViewGroup>(android.R.id.content)
        assertEquals(27,restored.findViewWithTag<Spinner>("ticks").selectedItemPosition)
        assertEquals("Main mode",c.get().getString(R.string.primary))
        c.pause().stop().destroy()
    }
}
