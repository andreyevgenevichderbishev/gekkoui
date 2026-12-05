package com.example.flashlight

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FlashlightCatalogTest {
    private fun catalog() = FlashlightCatalog.fromJson(RuntimeEnvironment.getApplication().assets
        .open("flashlight-models.json").bufferedReader().use { it.readText() })

    @Test fun shippedModelsMatchTheManualAndUserAnchors() {
        val catalog = catalog()
        assertEquals(listOf("1.1W", "1.0"), catalog.models.map { it.label })
        val hp = catalog.model("gekko_1_1w")
        val samsung = catalog.model("gekko_1_0")
        assertEquals("LatticePower HP50.2", hp.led)
        assertEquals("Samsung LH351D", samsung.led)
        assertEquals(1100.0, hp.lumens(3000), 0.0)
        assertEquals(900.0, samsung.lumens(3000), 0.0)
        for ((model, expected) in listOf(hp to listOf(1, 36, 120, 350, 1100),
            samsung to listOf(1, 33, 100, 300, 900))) {
            for ((lumens, level) in expected.zip(LevelCurrent.stockLevels)) {
                val current = LevelCurrent.milliamps(level)
                assertEquals(level, model.presetLevel(lumens))
                assertEquals(lumens.toDouble(), model.lumens(current), 1e-9)
            }
            val base = model.curve
            val expectedFraction = (base.fraction(500.0) - base.fraction(235.0)) /
                (base.fraction(740.0) - base.fraction(235.0))
            val fittedFraction = (model.lumens(500) - model.lumens(235)) /
                (model.lumens(740) - model.lumens(235))
            assertEquals(expectedFraction, fittedFraction, 1e-9)
        }
        assertEquals(400, hp.curve.minimumDocumentedCurrentMa)
        assertEquals(100, samsung.curve.minimumDocumentedCurrentMa)
    }
    @Test fun integerCurrentsAreMonotonicAndFluxSelectsTheNearestLevel() {
        for (model in catalog().models) {
            assertEquals(0.0, model.lumens(0), 0.0)
            for (current in 3..3000) {
                assertTrue(model.lumens(current) > model.lumens(current - 1))
            }
            for (flux in 1..model.lumensAtMax) {
                val level = model.nearestLevelForLumens(flux)
                val distance = kotlin.math.abs(model.lumens(LevelCurrent.milliamps(level)) - flux)
                for (candidate in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL) {
                    val otherDistance = kotlin.math.abs(model.lumens(LevelCurrent.milliamps(candidate)) - flux)
                    assertTrue(distance <= otherDistance + 1e-7)
                }
            }
        }
    }
    @Test fun syntheticModelWorksWithTheSameInterpolationAndInverse() {
        val curve = LedCurve(100, listOf(0.0 to 0.0, 1000.0 to 0.5, 3000.0 to 1.0))
        val custom = FlashlightModel("future", "Future", "Another LED", 2000, curve)
        assertEquals(500.0, custom.lumens(500), 0.0)
        assertEquals(1500.0, custom.lumens(2000), 0.0)
        assertEquals(LevelCurrent.nearestLevel(2000), custom.nearestLevelForLumens(1500))
        assertEquals("future", FlashlightCatalog(listOf(custom), "future").model("unknown").id)
    }
    @Test fun modelPreferenceSurvivesAndUnknownOrWrongTypesFallBack() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("models", 0)
        val repo = AppRepository(prefs)
        val catalog = catalog()
        assertEquals("gekko_1_1w", catalog.model(repo.modelId()).id)
        repo.saveModelId("gekko_1_0")
        assertEquals("gekko_1_0", catalog.model(AppRepository(prefs).modelId()).id)
        prefs.edit().putString("flashlight_model_id", "removed_model").apply()
        assertEquals("gekko_1_1w", catalog.model(repo.modelId()).id)
        prefs.edit().putInt("flashlight_model_id", 17).apply()
        assertEquals("gekko_1_1w", catalog.model(repo.modelId()).id)
    }
    @Test fun invalidCurvesAndInputsAreRejected() {
        for (points in listOf(listOf(0.0 to 0.0, 3000.0 to 0.9),
            listOf(0.0 to 0.0, 500.0 to 0.5, 1000.0 to 0.4, 3000.0 to 1.0))) {
            try { LedCurve(100, points); fail("Invalid curve") } catch (_: IllegalArgumentException) { }
        }
        val model = catalog().models.first()
        for (value in listOf(0, -1, 1101)) {
            try { model.nearestLevelForLumens(value); fail("Invalid flux") } catch (_: IllegalArgumentException) { }
        }
    }
}
