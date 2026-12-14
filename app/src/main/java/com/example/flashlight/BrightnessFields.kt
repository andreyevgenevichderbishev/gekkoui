package com.example.flashlight

import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** Edits either unit and commits both fields to one hardware brightness level. */
class BrightnessFields(val current: EditText, private val flux: EditText,
                       private var model: FlashlightModel, hideKeyboard: () -> Unit) {
    var onLevel: (Int) -> Unit = {}
    private var updating = false
    private var editing = false
    private var fluxIsSource = false
    private var displayedLevel = LevelCurrent.MIN_LEVEL
    private val source get() = if (fluxIsSource) flux else current
    private val minValue get() = if (fluxIsSource) roundedFlux(model.lumens(LevelCurrent.minMilliamps))
        else LevelCurrent.minMilliamps
    private val maxValue get() = if (fluxIsSource) model.lumensAtMax else LevelCurrent.maxMilliamps

    init {
        val decimal = InputFilter { text, start, end, dest, dstart, dend ->
            val next = dest.replaceRange(dstart, dend, text.subSequence(start,end))
            if (next.count { it == '.' || it == ',' } <= 1) null else dest.subSequence(dstart, dend)
        }
        for (field in listOf(current, flux)) {
            field.filters = arrayOf(decimal, *field.filters)
            field.addTextChangedListener(watcher(field == flux))
            field.setOnFocusChangeListener { _, focused ->
                if (!focused && source == field) finishEditing()
            }
            field.setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE) false
                else {
                    val warning = if (editing && inputValue() == null) {
                        val context = field.context
                        context.getString(if (fluxIsSource) R.string.flux_error else R.string.current_error,
                            format(minValue), maxValue)
                    } else null
                    finishEditing()
                    if (warning != null) field.error = warning
                    else {
                        hideKeyboard()
                        field.clearFocus()
                    }
                    true
                }
            }
        }
    }

    private fun watcher(fromFlux: Boolean) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) { }
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { }
        override fun afterTextChanged(s: Editable?) {
            if (updating) return
            fluxIsSource = fromFlux
            editing = true
            updatePartner()
        }
    }

    private fun rawValue() = source.text.toString().replace(',', '.').toDoubleOrNull()
    private fun inputValue() = rawValue()?.takeIf { it >= minValue && it <= maxValue }

    private fun resolveLevel(value: Double): Int {
        val currentMa = LevelCurrent.milliamps(displayedLevel)
        // Preserve exact LUT selections when several regular levels share a rounded label.
        if (fluxIsSource) {
            if (value == roundedFlux(model.lumens(currentMa))) return displayedLevel
            return model.nearestLevelForLumens(value)
        }
        return if (value == currentMa) displayedLevel else LevelCurrent.nearestLevel(value)
    }

    private fun updatePartner() {
        val milliamps = inputValue()?.let {
            val level = resolveLevel(it)
            onLevel(level)
            LevelCurrent.milliamps(level)
        }
        updating = true
        try {
            current.error = null
            flux.error = null
            if (fluxIsSource) current.setText(milliamps?.let(::format).orEmpty())
            else flux.setText(milliamps?.let { formatFlux(model.lumens(it)) }.orEmpty())
        } finally { updating = false }
    }

    fun finishEditing() {
        if (!editing) {
            current.error = null
            flux.error = null
            return
        }
        val next = rawValue()?.coerceIn(minValue, maxValue.toDouble())?.let(::resolveLevel) ?: displayedLevel
        showLevel(next)
    }

    fun showLevel(level: Int) {
        displayedLevel = level
        onLevel(level)
        editing = false
        fluxIsSource = false
        updating = true
        try {
            val milliamps = LevelCurrent.milliamps(level)
            current.error = null
            flux.error = null
            current.setText(format(milliamps))
            flux.setText(formatFlux(model.lumens(milliamps)))
        } finally { updating = false }
    }

    fun changeModel(value: FlashlightModel) {
        finishEditing()
        model = value
        showLevel(displayedLevel)
    }

    fun level(finalize: Boolean): Int {
        if (finalize) finishEditing()
        return if (editing) inputValue()?.let(::resolveLevel) ?: displayedLevel else displayedLevel
    }

    fun save(): Bundle = Bundle().apply {
        putBoolean("editing", editing)
        putInt("displayedLevel", displayedLevel)
        putBoolean("fluxSource", fluxIsSource)
        putString("raw", source.text.toString())
    }

    fun restore(state: Bundle) {
        if (!state.getBoolean("editing", true)) return
        displayedLevel = state.getInt("displayedLevel", displayedLevel)
            .coerceIn(LevelCurrent.MIN_LEVEL, LevelCurrent.MAX_LEVEL)
        fluxIsSource = state.getBoolean("fluxSource")
        editing = true
        updating = true
        try {
            source.setText(state.getString("raw").orEmpty())
        } finally { updating = false }
        updatePartner()
    }

    companion object {
        fun format(value: Double): String {
            val number = BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString()
            return if (Locale.getDefault().language == "ru") number.replace('.', ',') else number
        }

        private fun roundedFlux(value: Double) = BigDecimal.valueOf(value)
            .setScale(if (value < 2.0) 3 else 0, RoundingMode.HALF_UP).toDouble()

        fun formatFlux(value: Double) = format(roundedFlux(value))
    }
}
