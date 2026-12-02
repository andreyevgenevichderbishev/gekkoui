package com.example.flashlight

import org.json.JSONObject
import kotlin.math.abs

/** A monotonic piecewise-linear curve. Fractions are normalized to the last point. */
class LedCurve(val minimumDocumentedCurrentMa: Int, points: List<Pair<Double, Double>>) {
    private val points = points.toList()
    init {
        require(points.size >= 2 && points.first() == (0.0 to 0.0))
        require(points.last().first == LevelCurrent.maxMilliamps.toDouble() && points.last().second == 1.0)
        require(minimumDocumentedCurrentMa in 0..LevelCurrent.maxMilliamps)
        require(points.all { it.first.isFinite() && it.second.isFinite() })
        require(points.zipWithNext().all { (a, b) -> b.first > a.first && b.second > a.second })
    }


    fun calibrated(anchors: List<Pair<Double, Double>>): LedCurve {
        val currents = (points.map { it.first } + anchors.map { it.first }).distinct().sorted()
        var upper = 1
        return LedCurve(minimumDocumentedCurrentMa, currents.map { current ->
            while (current > anchors[upper].first) upper++
            val (lowerMa, lowerFlux) = anchors[upper - 1]
            val (upperMa, upperFlux) = anchors[upper]
            val corrected = when (current) {
                lowerMa -> lowerFlux
                upperMa -> upperFlux
                else -> {
                    val lower = fraction(lowerMa)
                    val position = (fraction(current) - lower) / (fraction(upperMa) - lower)
                    lowerFlux + position * (upperFlux - lowerFlux)
                }
            }
            current to corrected
        })
    }
    fun fraction(currentMa: Double): Double {
        require(currentMa.isFinite() && currentMa in points.first().first..points.last().first)
        val upper = points.indexOfFirst { it.first >= currentMa }
        if (upper == 0) return points[0].second
        val (x0, y0) = points[upper - 1]
        val (x1, y1) = points[upper]
        return y0 + (currentMa - x0) * (y1 - y0) / (x1 - x0)
    }
}

data class FlashlightModel(val id: String, val label: String, val led: String,
                           val lumensAtMax: Int, val curve: LedCurve,
                           val presetLumens: List<Int> = emptyList()) {
    init {
        require(id.isNotBlank() && label.isNotBlank() && lumensAtMax > 0)
        require(presetLumens.isEmpty() || (presetLumens.size == LevelCurrent.stockLevels.size &&
            presetLumens.first() == 1 && presetLumens.last() == lumensAtMax &&
            presetLumens.zipWithNext().all { (lower, upper) -> lower < upper }))
    }
    private val presets = presetLumens.zip(LevelCurrent.stockLevels).toMap()
    private val calibratedCurve = if (presets.isEmpty()) curve else curve.calibrated(
        listOf(0.0 to 0.0) + presets.map { (lumens, level) ->
            LevelCurrent.milliamps(level).toDouble() to lumens.toDouble() / lumensAtMax
        }
    )
    fun presetLevel(lumens: Int): Int? = presets[lumens]

    fun nearestLevelForLumens(lumens: Int): Int {
        require(lumens in 1..lumensAtMax)
        return presetLevel(lumens) ?: (LevelCurrent.MIN_LEVEL..LevelCurrent.MAX_LEVEL).minBy {
            abs(this.lumens(LevelCurrent.milliamps(it)) - lumens)
        }
    }
    fun lumens(currentMa: Int): Double = calibratedCurve.fraction(currentMa.toDouble()) * lumensAtMax

}

/** Add LEDs and models in assets/flashlight-models.json; UI and interpolation stay unchanged. */
class FlashlightCatalog(val models: List<FlashlightModel>, val defaultModelId: String) {
    init {
        require(models.isNotEmpty() && models.map { it.id }.distinct().size == models.size)
        require(models.any { it.id == defaultModelId })
    }
    fun model(id: String?): FlashlightModel = models.firstOrNull { it.id == id }
        ?: models.first { it.id == defaultModelId }
    companion object {
        fun fromJson(text: String): FlashlightCatalog {
            val root = JSONObject(text)
            val curves = root.getJSONArray("curves")
            val byId = (0 until curves.length()).associate { index ->
                val item = curves.getJSONObject(index)
                val points = item.getJSONArray("points")
                item.getString("id") to LedCurve(item.getInt("minimumDocumentedCurrentMa"),
                    (0 until points.length()).map {
                        points.getJSONArray(it).let { p -> p.getDouble(0) to p.getDouble(1) }
                    })
            }
            val models = root.getJSONArray("models")
            return FlashlightCatalog((0 until models.length()).map { index ->
                val item = models.getJSONObject(index)
                val presets = item.optJSONArray("presetLumens")
                val presetLumens = if (presets == null) emptyList()
                    else List(presets.length()) { presets.getInt(it) }
                FlashlightModel(item.getString("id"), item.getString("label"), item.getString("led"),
                    item.getInt("lumensAtMax"), byId.getValue(item.getString("curveId")), presetLumens)
            }, root.getString("defaultModelId"))
        }
    }
}
