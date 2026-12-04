package com.example.flashlight

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import com.google.android.material.appbar.MaterialToolbar
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class ManualActivityTest {
    private fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

    private fun checkManual(language: String, title: String, appHelp: Boolean = false) {
        val intent = android.content.Intent(org.robolectric.RuntimeEnvironment.getApplication(), ManualActivity::class.java)
            .putExtra(ManualActivity.EXTRA_APP_HELP, appHelp)
        val controller = Robolectric.buildActivity(ManualActivity::class.java, intent).setup()
        val asset = if (appHelp) "gekko-app-help.html" else "gekko-manual.html"
        val activity = controller.get()
        val all = views(activity.findViewById(android.R.id.content))
        val web = all.filterIsInstance<WebView>().single()
        assertEquals("file:///android_asset/$asset?lang=$language", web.url)
        assertTrue(web.settings.javaScriptEnabled)
        assertTrue(web.settings.blockNetworkLoads)
        assertFalse(web.settings.allowFileAccess)
        val html = activity.assets.open(asset).bufferedReader().use { it.readText() }
        if (appHelp) {
            assertTrue(html.contains("id=\"help-$language\""))
            assertTrue(html.contains("id=\"help-toc\""))
            assertTrue(html.contains("window.GekkoHelp"))
        } else for (section in listOf("basic", "advanced", "engineering")) {
            assertTrue(html.contains("id=\"content-$language-$section\""))
        }
        val toolbar = all.filterIsInstance<MaterialToolbar>().single()
        assertEquals(title, toolbar.title)
        all.single { it.contentDescription == activity.getString(R.string.return_to_app) }.performClick()
        assertTrue(activity.isFinishing)
        controller.pause().stop().destroy()
    }

    @Test fun engineeringManualListsTheJavaAndCalibratedCurrents() {
        val html = org.robolectric.RuntimeEnvironment.getApplication().assets.open("gekko-manual.html")
            .bufferedReader().use { it.readText() }
        val table = html.substringAfter("const currentLut = [").substringBefore("];")
        val rows = Regex("""\[\d+(?:\.\d+)?,(\d+),(\d+)]""").findAll(table).toList()
        assertEquals(121, rows.size)
        val reference = LegacyCurrentReference()
        rows.forEachIndexed { level, row ->
            assertEquals("Java level $level", reference.ltc(level), row.groupValues[1].toInt())
            val actual = if (level == 0) 0 else LevelCurrent.milliamps(level)
            assertEquals("Calibrated level $level", actual, row.groupValues[2].toInt())
        }
        for (language in listOf("ru", "en")) {
            val engineering = html.substringAfter("id=\"content-$language-engineering\">").substringBefore("</template>")
            assertTrue(engineering.contains("id=\"engineering-current-lut\""))
            val lutSection = engineering.substringAfter("id=\"engineering-current-lut\"").substringBefore("</section>")
            assertTrue(lutSection.contains("data-current-lut"))
            assertFalse(lutSection.contains("Java"))
            assertTrue(lutSection.contains("data-plot=\"current\""))
            assertTrue(lutSection.contains("data-plot=\"flux\""))
        }
    }

    @Test fun manualFluxChartsUseTheBundledModelCurves() {
        val assets = org.robolectric.RuntimeEnvironment.getApplication().assets
        val html = assets.open("gekko-manual.html").bufferedReader().use { it.readText() }
        val chartModels = JSONArray(html.substringAfter("const fluxModels = ").substringBefore(";"))
        val catalog = JSONObject(assets.open("flashlight-models.json").bufferedReader().use { it.readText() })
        val models = catalog.getJSONArray("models")
        val curves = catalog.getJSONArray("curves")
        assertEquals(2, chartModels.length())
        for (index in 0 until chartModels.length()) {
            val chart = chartModels.getJSONObject(index)
            val model = (0 until models.length()).map(models::getJSONObject).single {
                it.getString("id") == chart.getString("id")
            }
            val curve = (0 until curves.length()).map(curves::getJSONObject).single {
                it.getString("id") == model.getString("curveId")
            }
            assertEquals(model.getString("label"), chart.getString("label"))
            assertEquals(model.getInt("lumensAtMax"), chart.getInt("lumensAtMax"))
            assertEquals(model.getJSONArray("presetLumens").toString(), chart.getJSONArray("presetLumens").toString())
            assertEquals(curve.getJSONArray("points").toString(), chart.getJSONArray("points").toString())
        }
    }

    @Test fun russianManualLoadsOfflineAndToolbarReturnsToApp() = checkManual("ru", "Инструкция Gekko")

    @Test fun russianAppHelpLoadsOfflineAndReturns() = checkManual("ru", "Помощь", true)

    @Test @Config(qualifiers = "fr")
    fun otherLanguagesUseEnglishAppHelp() = checkManual("en", "Help", true)

    @Test @Config(qualifiers = "fr")
    fun otherLanguagesUseEnglishManual() = checkManual("en", "Gekko manual")
}
