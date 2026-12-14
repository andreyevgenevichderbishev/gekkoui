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
        assertEquals(1100.0, hp.lumens(3000.0), 0.0)
        assertEquals(900.0, samsung.lumens(3000.0), 0.0)
        for ((model, expected) in listOf(hp to listOf(1, 36, 120, 350, 1100),
            samsung to listOf(1, 33, 100, 300, 900))) {
            for ((lumens, level) in expected.zip(LevelCurrent.stockLevels)) {
                val current = LevelCurrent.calibration.first { it.first == level }.second.toDouble()
                assertEquals(lumens.toDouble(), model.lumens(current), 1e-9)
            }
            for (n in 1..12) {
                val flux = model.lumens(LevelCurrent.milliamps(n))
                assertEquals(n, model.nearestLevelForLumens(flux))
            }
            assertEquals(12, model.nearestLevelForLumens(1.0))
            val base = model.curve
            val expectedFraction = (base.fraction(500.0) - base.fraction(235.0)) /
                (base.fraction(740.0) - base.fraction(235.0))
            val fittedFraction = (model.lumens(500.0) - model.lumens(235.0)) /
                (model.lumens(740.0) - model.lumens(235.0))
            assertEquals(expectedFraction, fittedFraction, 1e-9)
        }
    }
    @Test fun integerCurrentsAreMonotonicAndFluxSelectsTheNearestLevel() {
        for (model in catalog().models) {
            assertEquals(0.0, model.lumens(0.0), 0.0)
            for (current in 3..3000) {
                assertTrue(model.lumens(current.toDouble()) > model.lumens(current - 1.0))
            }
            for (flux in 1..model.lumensAtMax) {
                val level = model.nearestLevelForLumens(flux.toDouble())
                val distance = kotlin.math.abs(model.lumens(LevelCurrent.milliamps(level)) - flux)
                for (candidate in LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL) {
                    val otherDistance = kotlin.math.abs(model.lumens(LevelCurrent.milliamps(candidate)) - flux)
                    assertTrue(distance <= otherDistance + 1e-7)
                }
            }
        }
    }
    @Test fun syntheticModelWorksWithTheSameInterpolationAndInverse() {
        val curve = LedCurve(listOf(0.0 to 0.0, 1000.0 to 0.5, 3000.0 to 1.0))
        val custom = FlashlightModel("future", "Future", 2000, curve)
        assertEquals(500.0, custom.lumens(500.0), 0.0)
        assertEquals(1500.0, custom.lumens(2000.0), 0.0)
        assertEquals(LevelCurrent.nearestLevel(2000.0), custom.nearestLevelForLumens(1500.0))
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
            try { LedCurve(points); fail("Invalid curve") } catch (_: IllegalArgumentException) { }
        }
        val model = catalog().models.first()
        for (value in listOf(0, -1, 1101)) {
            try { model.nearestLevelForLumens(value.toDouble()); fail("Invalid flux") } catch (_: IllegalArgumentException) { }
        }
    }
}
