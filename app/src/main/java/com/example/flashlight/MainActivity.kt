package com.example.flashlight

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraAccessException
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.*
import java.io.IOException
import java.math.BigDecimal

private const val EXPORT_PROFILES = 310
private const val IMPORT_PROFILES = 311

class MainActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localizedContext())
    }
    private lateinit var session: TransmissionSession
    private var helpDialog: AlertDialog? = null
    private var pendingResult: TransmissionSession.Result? = null
    private var inSettings = false
    private var started = false
    private var pendingProfileExport: String? = null
    private var selectedProfile = 0
    private lateinit var toolbar: Toolbar
    private lateinit var gear: MenuItem
    private lateinit var instructions: MenuItem
    private lateinit var mainPage: LinearLayout
    private lateinit var settingsPage: LinearLayout
    private lateinit var mainScroll: ScrollView
    private lateinit var status: TextView
    private lateinit var settingsStatus: TextView
    private lateinit var writeButton: Button
    private lateinit var testButton: Button
    private lateinit var voltageWriteButton: Button
    private lateinit var voltageField: EditText
    private lateinit var durationField: EditText
    private lateinit var correctionField: EditText
    private lateinit var preparationField: EditText
    private lateinit var level3: BrightnessFields
    private lateinit var level4: BrightnessFields
    private lateinit var truniteMed: BrightnessFields
    private lateinit var truniteHi: BrightnessFields
    private lateinit var regularLevels: LinearLayout
    private lateinit var truniteLevels: LinearLayout
    private lateinit var truniteEnabled: CheckBox
    private lateinit var startupMode: AutoCompleteTextView
    private lateinit var doubleClickSlot: LinearLayout
    private lateinit var fixedTurbo: TextView
    private var truniteStartup = TruniteStartup.LOW
    private val catalog by lazy {
        FlashlightCatalog.fromJson(assets.open("flashlight-models.json").bufferedReader().use { it.readText() })
    }
    private lateinit var selectedModel: FlashlightModel
    private lateinit var modelSummary: TextView
    private val tabs = mutableListOf<TextView>()
    private val modeFields = mutableListOf<AutoCompleteTextView>()
    private val modeValues = IntArray(9)
    private val actionLabels by lazy { resources.getStringArray(R.array.slot1).toList() }
    private val regularActions = (0..VOLTMETER_ACTION).toList()
    private val truniteActions = regularActions.filterNot { it in TRUNITE_HIDDEN_ACTIONS }
    private val startupLabels by lazy { resources.getStringArray(R.array.trunite_startup_levels).toList() }
    private lateinit var beacon: Switch
    private lateinit var backlight: Switch
    private lateinit var discrete: Switch
    private lateinit var memory: Switch
    private lateinit var turbo5a: Switch
    private lateinit var moonlight3ma: Switch
    private val drafts = arrayOfNulls<ProfileConfig>(4)
    private var backCallback: OnBackInvokedCallback? = null
    private val repository by lazy { AppRepository(getSharedPreferences("UIs", Context.MODE_PRIVATE)) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = getColor(id)
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
    private fun text(value: String, size: Float = 14f, muted: Boolean = false) = TextView(this).apply {
        text = value; textSize = size
        setTextColor(color(if (muted) R.color.ui_muted else R.color.ui_text))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val hardware = TorchHardware(applicationContext)
        val handler = Handler(Looper.getMainLooper())
        session = TransmissionSession(hardware::transmit, { action -> handler.post(action) }, ::handleResult)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = column().apply {
            setBackgroundColor(color(R.color.ui_background))
            isFocusableInTouchMode = true
        }
        toolbar = Toolbar(this).apply {
            title = getString(R.string.app_name)
            setTitleTextColor(color(R.color.ui_text))
            setBackgroundColor(color(R.color.ui_background))
            setNavigationOnClickListener { closeSettings() }
        }
        gear = toolbar.menu.add(0, View.generateViewId(), 0, R.string.transmission_settings).apply {
            setIcon(R.drawable.ic_settings)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            setOnMenuItemClickListener { openSettings(); true }
        }
        instructions = toolbar.menu.addSubMenu(0, View.generateViewId(), 1, R.string.instructions).apply {
            item.setIcon(R.drawable.ic_help)
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            add(0, View.generateViewId(), 0, R.string.gekko_manual).setOnMenuItemClickListener {
                hideKeyboard()
                startActivity(Intent(this@MainActivity, ManualActivity::class.java))
                true
            }
            add(0, View.generateViewId(), 1, R.string.app_help).setOnMenuItemClickListener {
                hideKeyboard()
                startActivity(Intent(this@MainActivity, ManualActivity::class.java)
                    .putExtra(ManualActivity.EXTRA_APP_HELP, true))
                true
            }
        }.item
        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(64)))
        val pages = FrameLayout(this)
        root.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        selectedModel = catalog.model(savedInstanceState?.getString("modelId") ?: repository.modelId())
        mainPage = buildMainPage()
        settingsPage = buildSettingsPage().apply { visibility = View.GONE }
        pages.addView(mainPage, FrameLayout.LayoutParams(-1, -1))
        pages.addView(settingsPage, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        // Only the scroll viewport shrinks. Fields/cards have natural or fixed heights.
        var keyboardWasVisible = false
        val onKeyboardVisibility: (Boolean) -> Unit = { keyboardVisible ->
            if (keyboardWasVisible && !keyboardVisible) finishBrightnessEditing()
            keyboardWasVisible = keyboardVisible
            val focused = currentFocus
            if (keyboardVisible && focused is EditText) focused.post {
                focused.requestRectangleOnScreen(Rect(0, 0, focused.width, focused.height + dp(20)), false)
            }
        }
        window.fitContent(root, onKeyboardVisibility)
        for (i in 0..3) drafts[i] = savedInstanceState?.getIntArray("draft$i")?.let { ProfileConfig.restore(i, it) }
        pendingProfileExport = savedInstanceState?.getString("pendingProfileExport")
        selectedProfile = (savedInstanceState?.getInt("profile", 0) ?: 0).coerceIn(0, 3)
        showProfile(selectedProfile)
        loadSettingsFields()
        if (savedInstanceState?.getBoolean("settings") == true) {
            durationField.setText(savedInstanceState.getString("duration"))
            correctionField.setText(savedInstanceState.getString("correction"))
            preparationField.setText(savedInstanceState.getString("preparation"))
            voltageField.setText(savedInstanceState.getString("calibrationVoltage"))
            showSettings(true)
        }
        savedInstanceState?.let { state ->
            state.getBundle("brightness3")?.let(level3::restore)
                ?: state.getString("current3_mA")?.let(level3.current::setText)
            state.getBundle("brightness4")?.let(level4::restore)
                ?: state.getString("current4_mA")?.let(level4.current::setText)
            state.getBundle("truniteMed")?.let(truniteMed::restore)
            state.getBundle("truniteHi")?.let(truniteHi::restore)
        }
    }

    private fun card(parent: LinearLayout, heading: String, subtitle: String? = null): LinearLayout {
        val inside = column().apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(color(R.color.ui_surface))
                setStroke(dp(1), color(R.color.ui_border))
            }
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        inside.addView(text(heading, 18f).apply { setTypeface(typeface, Typeface.BOLD) })
        if (subtitle != null) inside.addView(text(subtitle, 13f, true).apply { setPadding(0, dp(4), 0, dp(8)) })
        parent.addView(inside, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
        return inside
    }

    private fun scroll(parent: LinearLayout): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this).apply {
            isFillViewport = false; clipToPadding = false
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        val content = column()
        scroll.addView(content, FrameLayout.LayoutParams(-1, -2))
        parent.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return scroll to content
    }

    private fun button(label: String, outlined: Boolean = false) = Button(this).apply {
        text = label
        isAllCaps = false
        minHeight = dp(52)
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
        backgroundTintList = ColorStateList(states, intArrayOf(color(R.color.ui_tint),
            color(if (outlined) R.color.ui_tint else R.color.ui_accent)))
        setTextColor(ColorStateList(states, intArrayOf(color(R.color.ui_muted),
            color(if (outlined) R.color.ui_text else R.color.ui_background))))
    }

    private fun field(parent: LinearLayout, label: String, suffix: String? = null,
                      decimal: Boolean = false, signed: Boolean = false, help: String? = null): EditText {
        val edit = EditText(this).apply {
            id = View.generateViewId()
            filters = arrayOf(InputFilter.LengthFilter(32))
            setSingleLine(true)
            textSize = 17f
            val numericType = InputType.TYPE_CLASS_NUMBER or (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0) or
                (if (signed) InputType.TYPE_NUMBER_FLAG_SIGNED else 0)
            inputType = numericType
            if (decimal) {
                keyListener = android.text.method.DigitsKeyListener.getInstance(
                    if (signed) "0123456789.,-+" else "0123456789.,")
                setRawInputType(numericType)
            }
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ ->
                if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { hideKeyboard(); clearFocus(); true } else false
            }
        }
        val heading = text(label, 15f).apply { labelFor = edit.id }
        if (help != null) {
            val header = row()
            header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
            header.addView(button("?", true).apply {
                minWidth = 0; setPadding(0, 0, 0, 0)
                contentDescription = getString(R.string.help_for, label)
                setOnClickListener {
                    if (!isFinishing && !isDestroyed) {
                        helpDialog?.dismiss()
                        helpDialog = AlertDialog.Builder(this@MainActivity).setTitle(label)
                            .setMessage(help).setPositiveButton(getString(R.string.understood), null).show()
                    }
                }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            parent.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        } else {
            parent.addView(heading, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        val input = row()
        input.addView(edit, LinearLayout.LayoutParams(0, -2, 1f))
        if (suffix != null) {
            val unit = text(suffix, 14f, true).apply {
                gravity = android.view.Gravity.END
                setSingleLine(true)
            }
            input.addView(unit, LinearLayout.LayoutParams(dp(34), -2))
        }
        parent.addView(input, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        return edit
    }

    private fun choice(parent: LinearLayout, label: String, options: List<String>, onChoice: (Int) -> Unit): AutoCompleteTextView {
        val menu = AutoCompleteTextView(this).apply {
            id = View.generateViewId()
            setSingleLine(true)
            inputType = InputType.TYPE_NULL
            keyListener = null
            isFocusable = true
            isCursorVisible = false
            showSoftInputOnFocus = false
            minHeight = dp(48)
            val arrow = getDrawable(android.R.drawable.arrow_down_float)?.mutate()?.apply {
                setTint(color(R.color.ui_muted))
            }
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, arrow, null)
            setAdapter(ArrayAdapter(this@MainActivity, android.R.layout.simple_dropdown_item_1line, options))
            setOnClickListener { hideKeyboard(); showDropDown() }
            setOnItemClickListener { _, _, position, _ ->
                if (position in options.indices) onChoice(position)
            }
        }
        parent.addView(text(label, 14f, true).apply { labelFor = menu.id },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        parent.addView(menu, LinearLayout.LayoutParams(-1, -2))
        return menu
    }

    private fun brightnessFields(parent: LinearLayout, label: String, key: String): BrightnessFields {
        parent.addView(text(label, 15f).apply { setPadding(0, dp(8), 0, 0) })
        val inputs = row().apply { gravity = android.view.Gravity.TOP }
        val left = column(); val right = column()
        inputs.addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        inputs.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) })
        parent.addView(inputs, LinearLayout.LayoutParams(-1, -2))
        val current = field(left, getString(R.string.current_input), getString(R.string.milliamps)).apply {
            tag = "${key}_current"; contentDescription = "$label · ${getString(R.string.milliamps)}"
        }
        val flux = field(right, getString(R.string.flux_input), getString(R.string.lumens)).apply {
            tag = "${key}_flux"; contentDescription = "$label · ${getString(R.string.lumens)}"
        }
        val fields = BrightnessFields(current, flux, selectedModel, ::hideKeyboard)
        val presetButton = button(getString(R.string.brightness_presets), outlined = true).apply {
            tag = "${key}_presets"
            contentDescription = "$label · $text"
            setOnClickListener {
                val model = selectedModel
                val names = resources.getStringArray(R.array.brightness_preset_names)
                val options = names.zip(model.presetLumens).mapIndexed { index, (name, lumens) ->
                    val current = LevelCurrent.milliamps(LevelCurrent.stockLevels[index])
                    getString(R.string.brightness_preset_option, name, lumens, current)
                }.toTypedArray()
                hideKeyboard()
                helpDialog?.dismiss()
                helpDialog = AlertDialog.Builder(this@MainActivity)
                    .setTitle(getString(R.string.brightness_preset_title, label, model.label))
                    .setItems(options) { _, position ->
                        fields.showLevel(LevelCurrent.stockLevels[position])
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
        parent.addView(presetButton, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        return fields
    }

    private fun updateModelSummary() {
        modelSummary.text = getString(R.string.model_brightness_summary, selectedModel.label, selectedModel.lumensAtMax)
    }

    private fun buildMainPage(): LinearLayout {
        val page = column()
        val tabRow = row().apply { setPadding(dp(16), dp(8), dp(16), 0) }
        for (i in drafts.indices) {
            val tab = text("UI $i", 16f).apply {
                gravity = android.view.Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                contentDescription = getString(R.string.profile_description, i)
                isClickable = true; isFocusable = true
                setOnClickListener { selectMainTab(i) }
            }
            tabs += tab
            tabRow.addView(tab, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = if (i == drafts.lastIndex) 0 else dp(5)
            })
        }
        page.addView(tabRow)
        page.addView(buildProfilePage(), LinearLayout.LayoutParams(-1, 0, 1f))
        return page
    }

    private fun selectMainTab(index: Int) {
        if (tabs[index].isSelected) return
        try {
            drafts[selectedProfile] = captureConfig()
            hideKeyboard()
            showProfile(index)
            mainScroll.smoothScrollTo(0, 0)
        } catch (e: IllegalArgumentException) { toast(e.message) }
    }

    private fun buildProfilePage(): LinearLayout {
        val page = column()
        val (scroller, content) = scroll(page)
        mainScroll = scroller
        truniteEnabled = CheckBox(this).apply {
            setText(R.string.trunite_ui)
            tag = "trunite_ui"
            textSize = 16f
            minHeight = dp(48)
        }
        content.addView(truniteEnabled, LinearLayout.LayoutParams(-1, -2))
        val actions = card(content, getString(R.string.button_actions), getString(R.string.button_legend))
        fixedTurbo = text(getString(R.string.trunite_fixed_turbo), 13f, true).apply {
            setPadding(0, dp(8), 0, 0)
        }
        actions.addView(fixedTurbo)
        val labels = arrayOf("2C", "2C + H", "3C", "3C + H", "4C", "4C + H", "5C", "5C + H", "6C")
        for (i in labels.indices) {
            val slot = column().also { actions.addView(it) }
            if (i == 0) doubleClickSlot = slot
            modeFields += choice(slot, labels[i], actionLabels) { position ->
                visibleActions().getOrNull(position)?.let { modeValues[i] = it }
            }.apply { tag = "button_slot_$i" }
        }
        val levels = card(content, getString(R.string.brightness_levels))
        modelSummary = text("", 13f, true).apply { setPadding(0, dp(4), 0, dp(8)) }
        levels.addView(modelSummary)
        updateModelSummary()
        regularLevels = column().also { levels.addView(it) }
        level4 = brightnessFields(regularLevels, getString(R.string.level_4), "main")
        level3 = brightnessFields(regularLevels, getString(R.string.level_3), "additional")
        truniteLevels = column().also { levels.addView(it) }
        truniteLevels.addView(text(getString(R.string.trunite_low_fixed), 15f).apply { setPadding(0, dp(8), 0, 0) })
        truniteMed = brightnessFields(truniteLevels, getString(R.string.trunite_med), "trunite_med")
        truniteHi = brightnessFields(truniteLevels, getString(R.string.trunite_hi), "trunite_hi")
        startupMode = choice(truniteLevels, getString(R.string.trunite_startup), startupLabels) { position ->
            truniteStartup = TruniteStartup.entries[position]
        }.apply { tag = "trunite_startup" }
        val features = card(content, getString(R.string.flashlight_behavior))
        fun addToggle(label: Int) = Switch(this).apply {
            setText(label)
            textSize = 16f
            minHeight = dp(52)
            features.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        beacon = addToggle(R.string.flag_beacon)
        backlight = addToggle(R.string.flag_backlight)
        discrete = addToggle(R.string.flag_discrete).apply { tag = "discrete_adjustment" }
        memory = addToggle(R.string.flag_memory)
        turbo5a = addToggle(R.string.trunite_turbo_5a).apply { tag = "trunite_turbo_5a" }
        moonlight3ma = addToggle(R.string.trunite_moonlight_3ma).apply { tag = "trunite_moonlight_3ma" }
        truniteEnabled.setOnCheckedChangeListener { _, _ -> renderProfileMode() }
        content.addView(button(getString(R.string.reset_profile), true).apply {
            tag = "reset_profile"
            setOnClickListener { confirmProfileReset() }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(12) })
        val dock = column().apply { setPadding(dp(16), dp(8), dp(16), dp(12)); setBackgroundColor(color(R.color.ui_surface)) }
        status = text(getString(R.string.ready), 12f, true).apply { setPadding(0, 0, 0, dp(8)) }
        dock.addView(status)
        val buttons = row()
        val unlockButton = button(getString(R.string.unlock), true).apply {
            setOnClickListener { transmit(writeButton) { getString(R.string.key) } }
        }
        writeButton = button(getString(R.string.write)).apply {
            setOnClickListener {
                transmit(this) {
                    val config = captureConfig()
                    require(!config.truniteEnabled || config.hasValidTruniteLevels) {
                        getString(R.string.trunite_level_error)
                    }
                    drafts[selectedProfile] = config
                    repository.saveProfile(config)
                    LegacyProtocol.getConfigBin(config)
                }
            }
        }
        buttons.addView(unlockButton, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) })
        buttons.addView(writeButton, LinearLayout.LayoutParams(0, dp(52), 1f))
        dock.addView(buttons); page.addView(dock)
        return page
    }

    private fun visibleActions() = if (truniteEnabled.isChecked) truniteActions else regularActions

    private fun renderProfileMode() {
        val enabled = truniteEnabled.isChecked
        val regularVisibility = if (enabled) View.GONE else View.VISIBLE
        val truniteVisibility = if (enabled) View.VISIBLE else View.GONE
        doubleClickSlot.visibility = regularVisibility
        regularLevels.visibility = regularVisibility
        discrete.visibility = regularVisibility
        fixedTurbo.visibility = truniteVisibility
        truniteLevels.visibility = truniteVisibility
        turbo5a.visibility = truniteVisibility
        moonlight3ma.visibility = truniteVisibility

        val available = visibleActions()
        val labels = available.map { actionLabels[it] }
        modeFields.forEachIndexed { index, menu ->
            menu.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, labels))
            val action = modeValues[index].takeIf { it in available } ?: 0
            menu.setText(actionLabels[action], false)
        }
        startupMode.setText(startupLabels[truniteStartup.flagValue], false)
    }

    private fun buildSettingsPage(): LinearLayout {
        val page = column()
        val (_, content) = scroll(page)
        val models = card(content, getString(R.string.flashlight_model), getString(R.string.model_selection_hint))
        val modelSelector = choice(models, getString(R.string.flashlight_model), catalog.models.map { it.label }) { position ->
            selectedModel = catalog.models[position]
            repository.saveModelId(selectedModel.id)
            level3.changeModel(selectedModel); level4.changeModel(selectedModel)
            truniteMed.changeModel(selectedModel); truniteHi.changeModel(selectedModel)
            updateModelSummary()
        }
        modelSelector.tag = "flashlight_model"
        modelSelector.setText(selectedModel.label, false)
        val timing = card(content, getString(R.string.fine_tuning), getString(R.string.phone_tuning))
        timing.addView(text(getString(R.string.phone_tuning_speed_hint), 13f, true))
        durationField = field(timing, getString(R.string.bit_duration), getString(R.string.milliseconds), true, help =
            getString(R.string.duration_help))
        correctionField = field(timing, getString(R.string.correction), getString(R.string.milliseconds), true, true, help =
            getString(R.string.correction_help))
        preparationField = field(timing, getString(R.string.preparation), getString(R.string.seconds), true, help =
            getString(R.string.preparation_help))
        val test = card(content, getString(R.string.connection_test), getString(R.string.test_instructions))
        testButton = button(getString(R.string.test_unlock), true).apply {
            setOnClickListener { transmit(this) { getString(R.string.key) } }
        }
        test.addView(testButton, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(12) })
        test.addView(text(getString(R.string.test_description), 13f, true).apply { setPadding(0, dp(12), 0, 0) })
        val profileFiles = card(content, getString(R.string.profile_export_import))
        profileFiles.addView(button(getString(R.string.export_profiles_eep), true).apply {
            tag = "export_profiles_eep"
            setOnClickListener { exportProfiles() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        profileFiles.addView(button(getString(R.string.import_profiles_eep), true).apply {
            tag = "import_profiles_eep"
            setOnClickListener { openProfileImport() }
        }, LinearLayout.LayoutParams(-1, -2))
        val calibration = card(content, getString(R.string.voltmeter_calibration))
        voltageField = field(calibration, getString(R.string.calibration_voltage), getString(R.string.volts),
            decimal = true, help = getString(R.string.calibration_voltage_help))
        voltageWriteButton = button(getString(R.string.write_calibration_voltage))
        voltageWriteButton.setOnClickListener {
            transmit(voltageWriteButton) {
                val word = IndigoCalibration.voltageRequest(voltageField.text.toString())
                val error = getString(R.string.error_calibration_voltage)
                voltageField.error = if (word == null) error else null
                if (word == null) voltageField.requestFocus()
                LegacyProtocol.writeEepromWord(IndigoCalibration.VOLTAGE_ADDRESS, requireNotNull(word) { error })
            }
        }
        calibration.addView(voltageWriteButton, LinearLayout.LayoutParams(-1, -2))
        val dock = column().apply { setPadding(dp(16), dp(8), dp(16), dp(12)); setBackgroundColor(color(R.color.ui_surface)) }
        settingsStatus = text(getString(R.string.settings_saved_hint), 12f, true).apply { setPadding(0, 0, 0, dp(8)) }
        dock.addView(settingsStatus)
        val saveButton = button(getString(R.string.save_return)).apply { setOnClickListener { closeSettings() } }
        dock.addView(saveButton, LinearLayout.LayoutParams(-1, dp(52)))
        page.addView(dock)
        return page
    }

    private fun confirmProfileReset() {
        if (session.isRunning) return
        hideKeyboard()
        val profile = selectedProfile
        helpDialog?.dismiss()
        helpDialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.reset_profile_title, profile))
            .setMessage(R.string.reset_profile_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.reset_profile_confirm) { _, _ ->
                if (!session.isRunning && !isFinishing && !isDestroyed) {
                    val defaults = ProfileConfig.default(profile)
                    drafts[profile] = defaults
                    repository.saveProfile(defaults)
                    showProfile(profile)
                    currentFocus?.clearFocus()
                    setStatus(getString(R.string.reset_profile_done, profile))
                }
            }.show()
    }

    private fun showProfile(profile: Int) {
        selectedProfile = profile.coerceIn(0, 3)
        val config = drafts[selectedProfile] ?: repository.profile(selectedProfile)
        config.buttonActions.forEachIndexed { index, action -> modeValues[index] = action }
        beacon.isChecked = config.beaconEnabled
        backlight.isChecked = config.backlightEnabled
        discrete.isChecked = config.discreteAdjustment
        memory.isChecked = config.memoryEnabled
        level3.showLevel(config.additionalLevel)
        level4.showLevel(config.startupLevel)
        truniteMed.showLevel(config.truniteMed)
        truniteHi.showLevel(config.truniteHi)
        turbo5a.isChecked = config.truniteTurbo5a
        moonlight3ma.isChecked = config.truniteMoonlight3ma
        truniteStartup = config.truniteStartup
        truniteEnabled.isChecked = config.truniteEnabled
        renderProfileMode()
        tabs.forEachIndexed { index, tab ->
            tab.isSelected = index == selectedProfile
            tab.setTextColor(color(if (tab.isSelected) R.color.ui_accent else R.color.ui_muted))
            tab.background = GradientDrawable().apply {
                setColor(color(if (tab.isSelected) R.color.ui_surface else R.color.ui_tint))
                cornerRadii = floatArrayOf(dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat(), dp(14).toFloat(), 0f, 0f, 0f, 0f)
                setStroke(dp(1), color(R.color.ui_border))
            }
        }
    }

    private fun captureConfig(finalizeBrightness: Boolean = true) = ProfileConfig(
        index = selectedProfile,
        buttonActions = modeValues.toList(),
        beaconEnabled = beacon.isChecked,
        backlightEnabled = backlight.isChecked,
        discreteAdjustment = discrete.isChecked,
        memoryEnabled = memory.isChecked,
        additionalLevel = level3.level(finalizeBrightness),
        startupLevel = level4.level(finalizeBrightness),
        truniteEnabled = truniteEnabled.isChecked,
        truniteStartup = truniteStartup,
        truniteMed = truniteMed.level(finalizeBrightness),
        truniteHi = truniteHi.level(finalizeBrightness),
        truniteTurbo5a = turbo5a.isChecked,
        truniteMoonlight3ma = moonlight3ma.isChecked,
    )

    private fun profileSnapshots(current: ProfileConfig): List<ProfileConfig> = drafts.indices.map { index ->
        if (index == selectedProfile) current else drafts[index] ?: repository.profile(index)
    }

    @Suppress("DEPRECATION")
    private fun exportProfiles() {
        if (session.isRunning || pendingProfileExport != null) return
        val contents = try {
            val profiles = profileSnapshots(captureConfig())
            val invalid = profiles.firstOrNull { it.truniteEnabled && !it.hasValidTruniteLevels }
            if (invalid != null) throw IllegalArgumentException(getString(R.string.export_profile_invalid, invalid.index))
            EepromProfileExport.encode(profiles)
        } catch (error: IllegalArgumentException) {
            toast(error.message)
            return
        }
        hideKeyboard()
        pendingProfileExport = contents
        try {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_TITLE, "gekko-ui-profiles.eep")
            }, EXPORT_PROFILES)
        } catch (_: ActivityNotFoundException) {
            pendingProfileExport = null
            toast(getString(R.string.export_picker_unavailable))
        }
    }

    @Suppress("DEPRECATION")
    private fun openProfileImport() {
        if (session.isRunning) return
        hideKeyboard()
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }, IMPORT_PROFILES)
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.export_picker_unavailable))
        }
    }

    @Deprecated("Receives the system document picker result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == IMPORT_PROFILES) {
            if (resultCode == RESULT_OK) data?.data?.let(::importProfiles)
            return
        }
        if (requestCode != EXPORT_PROFILES) return
        val contents = pendingProfileExport
        pendingProfileExport = null
        val uri = data?.data
        if (contents == null || resultCode != RESULT_OK || uri == null) return
        try {
            val output = contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("Document provider returned no output stream")
            output.use { it.write(contents.toByteArray(Charsets.US_ASCII)) }
            toast(getString(R.string.export_profiles_saved))
        } catch (error: IOException) {
            reportProfileExportFailure(error)
        } catch (error: SecurityException) {
            reportProfileExportFailure(error)
        }
    }

    private fun importProfiles(uri: Uri) {
        val profiles = try {
            val current = profileSnapshots(captureConfig(finalizeBrightness = false))
            val input = contentResolver.openInputStream(uri) ?: throw IOException("Document is unavailable")
            input.bufferedReader().use { EepromProfileImport.read(it, current) }
        } catch (_: IllegalArgumentException) {
            toast(getString(R.string.import_profiles_invalid))
            return
        } catch (_: IOException) {
            toast(getString(R.string.import_profiles_error))
            return
        } catch (_: SecurityException) {
            toast(getString(R.string.import_profiles_error))
            return
        }
        repository.saveProfiles(profiles)
        for (profile in profiles) drafts[profile.index] = profile
        if (profiles.any { it.index == selectedProfile }) {
            currentFocus?.clearFocus()
            showProfile(selectedProfile)
        }
        toast(getString(R.string.import_profiles_loaded, profiles.joinToString(", ") { "UI${it.index}" }))
    }

    private fun reportProfileExportFailure(error: Exception) {
        android.util.Log.w("GekkoUI", "Could not save profile export", error)
        toast(getString(R.string.export_profiles_error))
    }

    private fun loadSettings(): TransmissionSettings = repository.settings()
    private fun loadSettingsFields() {
        val s = loadSettings()
        durationField.setText(TimingValue.format(s.duration)); correctionField.setText(TimingValue.format(s.correction))
        preparationField.setText(BigDecimal.valueOf(s.preparation, 9).stripTrailingZeros().toPlainString())
    }
    private fun saveSettings(): TransmissionSettings {
        val s = try {
            TransmissionSettings.parse(durationField.text.toString(), correctionField.text.toString(), preparationField.text.toString())
        } catch (e: TransmissionSettings.ValidationError) {
            val message = when (e.problem) {
                TransmissionSettings.Problem.CORRECTION -> getString(R.string.error_correction)
                TransmissionSettings.Problem.WAIT -> getString(R.string.error_wait)
                TransmissionSettings.Problem.DECIMAL -> getString(R.string.error_decimal, e.scale)
                TransmissionSettings.Problem.DURATION -> getString(R.string.error_duration)
                TransmissionSettings.Problem.LARGE_CORRECTION -> getString(R.string.error_large_correction)
            }
            throw IllegalArgumentException(message)
        }
        repository.saveSettings(s)
        return s
    }
    private fun openSettings() { hideKeyboard(); loadSettingsFields(); showSettings(true) }
    private fun showSettings(show: Boolean) {
        inSettings = show
        mainPage.visibility = if (show) View.GONE else View.VISIBLE
        settingsPage.visibility = if (show) View.VISIBLE else View.GONE
        toolbar.title = if (show) getString(R.string.transmission_settings) else getString(R.string.app_name)
        toolbar.navigationIcon = if (show) getDrawable(R.drawable.ic_back) else null
        toolbar.navigationContentDescription = getString(R.string.return_profile)
        gear.isVisible = !show
        instructions.isVisible = !show
        updateBackCallback(show || session.isRunning)
    }

    private fun updateBackCallback(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < 33 || enabled == (backCallback != null)) return
        if (enabled) {
            val callback = OnBackInvokedCallback { handleBackAction() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            backCallback = callback
        } else {
            backCallback?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
            backCallback = null
        }
    }

    @SuppressLint("GestureBackNavigation") // API 33+ uses the platform OnBackInvokedDispatcher.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (!handleBackAction()) super.onBackPressed()
    }

    private fun handleBackAction(): Boolean {
        if (session.isRunning) {
            session.cancel()
            return true
        }
        if (!inSettings) return false
        closeSettings()
        return true
    }
    private fun closeSettings() {
        if (!inSettings || session.isRunning) return
        try { saveSettings(); hideKeyboard(); currentFocus?.clearFocus(); showSettings(false) }
        catch (e: Exception) { toast(e.message) }
    }
    private fun finishBrightnessEditing() {
        level3.finishEditing()
        level4.finishEditing()
        truniteMed.finishEditing()
        truniteHi.finishEditing()
    }

    private fun hideKeyboard() {
        finishBrightnessEditing()
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.hide(WindowInsets.Type.ime())
        } else {
            getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        }
    }
    private fun toast(message: String?) {
        if (!isDestroyed && !isFinishing) Toast.makeText(this,
            message ?: getString(R.string.check_settings), Toast.LENGTH_LONG).show()
    }
    private fun setStatus(message: String) {
        status.text = message
        settingsStatus.text = message
    }

    private fun transmit(cancelButton: Button, message: () -> String) {
        val pressedAt = System.nanoTime()
        if (session.isRunning) { session.cancel(); setStatus(getString(R.string.cancelling)); return }
        try {
            val settings = if (inSettings) saveSettings() else loadSettings()
            val pulses = AbsoluteTransmitter.prepareNanos(message(), settings.offNanos, settings.onNanos)
            val startAt = pressedAt + settings.preparation
            hideKeyboard(); currentFocus?.clearFocus(); setSending(cancelButton)
            setStatus(getString(R.string.waiting, BigDecimal.valueOf(settings.preparation, 9).stripTrailingZeros().toPlainString()))
            if (!session.start(pulses, startAt)) {
                setSending(null)
                setStatus(getString(R.string.transmission_busy))
            }
        } catch (e: Exception) {
            setSending(null)
            val message = e.message ?: getString(R.string.check_settings)
            setStatus(message)
            toast(message)
        }
    }

    private fun handleResult(result: TransmissionSession.Result) {
        if (isDestroyed) return
        if (!started) {
            pendingResult = result
            return
        }
        setSending(null)
        val message = when (result) {
            TransmissionSession.Result.Sent -> getString(R.string.sent)
            TransmissionSession.Result.Cancelled -> getString(R.string.cancelled)
            is TransmissionSession.Result.Failed -> when (val error = result.error) {
                is TorchHardware.Unavailable -> getString(R.string.no_flash)
                is SecurityException -> getString(R.string.camera_denied)
                is CameraAccessException -> getString(R.string.torch_unavailable, error.message.orEmpty().take(160))
                else -> getString(R.string.transmission_error, error.message.orEmpty().take(160))
            }
        }
        setStatus(message)
        if (result is TransmissionSession.Result.Failed) {
            android.util.Log.w("GekkoUI", "Transmission failed", result.error)
            if (!isFinishing) toast(message)
        }
    }
    private fun setSending(cancelButton: Button?) {
        val sending = cancelButton != null
        fun update(view: View) {
            view.isEnabled = !sending
            if (view is ViewGroup) for (i in 0 until view.childCount) update(view.getChildAt(i))
        }
        update(mainPage); update(settingsPage)
        val actions = listOf(
            writeButton to R.string.write,
            testButton to R.string.test_unlock,
            voltageWriteButton to R.string.write_calibration_voltage,
        )
        for ((button, label) in actions) {
            button.isEnabled = !sending || button == cancelButton
            button.setText(if (button == cancelButton) R.string.cancel else label)
        }
        toolbar.isEnabled = !sending; gear.isEnabled = !sending
        instructions.isEnabled = !sending
        updateBackCallback(sending || inSettings)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        drafts[selectedProfile] = captureConfig(false)
        for (i in 0..3) drafts[i]?.let { outState.putIntArray("draft$i", it.toStoredValues()) }
        outState.putInt("profile", selectedProfile); outState.putBoolean("settings", inSettings)
        outState.putString("duration", durationField.text.toString()); outState.putString("correction", correctionField.text.toString())
        outState.putString("preparation", preparationField.text.toString())
        outState.putString("calibrationVoltage", voltageField.text.toString())
        outState.putString("current3_mA", level3.current.text.toString()); outState.putString("current4_mA", level4.current.text.toString())
        outState.putBundle("brightness3", level3.save()); outState.putBundle("brightness4", level4.save())
        outState.putBundle("truniteMed", truniteMed.save()); outState.putBundle("truniteHi", truniteHi.save())
        outState.putString("modelId", selectedModel.id)
        outState.putString("pendingProfileExport", pendingProfileExport)
        super.onSaveInstanceState(outState)
    }
    override fun onStart() {
        super.onStart()
        started = true
        pendingResult?.let { pendingResult = null; handleResult(it) }
    }
    override fun onStop() {
        started = false
        session.cancel()
        helpDialog?.dismiss()
        helpDialog = null
        super.onStop()
    }
    override fun onDestroy() {
        updateBackCallback(false)
        session.detach()
        pendingResult = null
        super.onDestroy()
    }
}
