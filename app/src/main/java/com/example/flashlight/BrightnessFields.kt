package com.example.flashlight

import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import com.google.android.material.textfield.TextInputEditText
import kotlin.math.roundToInt

/** Edits either unit and commits both fields to one hardware brightness level. */
class BrightnessFields(val current: TextInputEditText, private val flux: TextInputEditText,
                       private var model: FlashlightModel, hideKeyboard: () -> Unit) {
    private var updating = false
    private var editing = false
    private var fluxIsSource = false
    private var displayedLevel = LevelCurrent.MIN_LEVEL
    private val source get() = if (fluxIsSource) flux else current
    private val inputRange get() = if (fluxIsSource) 1..model.lumensAtMax
        else LevelCurrent.minMilliamps..LevelCurrent.maxMilliamps

    init {
        val wholeNumbers = InputFilter { text, start, end, dest, dstart, dend ->
            if ((start until end).all { text[it] in '0'..'9' }) null
            else dest.subSequence(dstart, dend)
        }
        for (field in listOf(current, flux)) {
            field.filters = arrayOf(wholeNumbers, *field.filters)
            field.addTextChangedListener(watcher(field == flux))
            field.setOnFocusChangeListener { _, focused ->
                if (!focused && source == field) finishEditing()
            }
            field.setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE) false
                else {
                    val warning = if (editing && inputValue() == null) {
                        val context = field.context
                        if (fluxIsSource) context.getString(R.string.flux_error, model.lumensAtMax)
                        else context.getString(R.string.current_error, inputRange.first, inputRange.last)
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

    private fun inputValue(): Int? = source.text.toString().toIntOrNull()?.takeIf { it in inputRange }

    private fun resolveLevel(value: Int) = if (fluxIsSource) model.nearestLevelForLumens(value)
        else if (value == LevelCurrent.milliamps(displayedLevel)) displayedLevel
        else LevelCurrent.nearestLevel(value)

    private fun updatePartner() {
        val milliamps = inputValue()?.let { LevelCurrent.milliamps(resolveLevel(it)) }
        updating = true
        try {
            current.error = null
            flux.error = null
            if (fluxIsSource) current.setText(milliamps?.toString().orEmpty())
            else flux.setText(milliamps?.let { format(model.lumens(it)) }.orEmpty())
        } finally { updating = false }
    }

    fun finishEditing() {
        if (!editing) {
            current.error = null
            flux.error = null
            return
        }
        val raw = source.text.toString()
        val next = if (raw.isEmpty()) displayedLevel else {
            val range = inputRange
            val digits = raw.trimStart('0').ifEmpty { "0" }
            val bounded = (digits.toIntOrNull() ?: range.last).coerceIn(range)
            resolveLevel(bounded)
        }
        showLevel(next)
    }

    fun showLevel(level: Int) {
        displayedLevel = level
        editing = false
        fluxIsSource = false
        updating = true
        try {
            val milliamps = LevelCurrent.milliamps(level)
            current.error = null
            flux.error = null
            current.setText(milliamps.toString())
            flux.setText(format(model.lumens(milliamps)))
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
            val raw = state.getString("raw").orEmpty()
            val oldFraction = if (fluxIsSource && ('.' in raw || ',' in raw))
                raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() } else null
            source.setText(oldFraction?.let(::format) ?: raw)
        } finally { updating = false }
        updatePartner()
    }

    companion object {
        fun format(value: Double): String = value.roundToInt().toString()
    }
}
