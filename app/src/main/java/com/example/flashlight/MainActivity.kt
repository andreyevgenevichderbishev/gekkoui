package com.example.flashlight

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraAccessException
import android.os.Handler
import android.os.Bundle
import android.os.Looper
import android.text.InputType
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.os.ConfigurationCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.math.BigDecimal
import java.util.Locale
import android.text.InputFilter

class MainActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) {
        val systemLanguage = ConfigurationCompat.getLocales(newBase.resources.configuration)[0]?.language
        val locale = Locale.forLanguageTag(if (systemLanguage == "ru") "ru" else "en")
        val configuration = Configuration(newBase.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }
    private lateinit var session: TransmissionSession
    private var helpDialog: AlertDialog? = null
    private var pendingResult: TransmissionSession.Result? = null
    private var inSettings = false
    private var selectedProfile = 0
    private lateinit var toolbar: MaterialToolbar
    private lateinit var gear: MenuItem
    private lateinit var instructions: MenuItem
    private lateinit var mainPage: LinearLayout
    private lateinit var settingsPage: LinearLayout
    private lateinit var mainScroll: ScrollView
    private lateinit var status: TextView
    private lateinit var settingsStatus: TextView
    private lateinit var writeButton: MaterialButton
    private lateinit var testButton: MaterialButton
    private lateinit var durationField: TextInputEditText
    private lateinit var correctionField: TextInputEditText
    private lateinit var preparationField: TextInputEditText
    private lateinit var level3: BrightnessFields
    private lateinit var level4: BrightnessFields
    private val catalog by lazy {
        FlashlightCatalog.fromJson(assets.open("flashlight-models.json").bufferedReader().use { it.readText() })
    }
    private lateinit var selectedModel: FlashlightModel
    private lateinit var modelSelector: MaterialAutoCompleteTextView
    private lateinit var modelSummary: TextView
    private val tabs = mutableListOf<TextView>()
    private val modeFields = mutableListOf<MaterialAutoCompleteTextView>()
    private val modeValues = IntArray(9)
    private lateinit var beacon: SwitchMaterial
    private lateinit var backlight: SwitchMaterial
    private lateinit var discrete: SwitchMaterial
    private lateinit var memory: SwitchMaterial
    private val drafts = arrayOfNulls<ProfileConfig>(4)
    private lateinit var backCallback: OnBackPressedCallback
    private val repository by lazy { AppRepository(getSharedPreferences("UIs", Context.MODE_PRIVATE)) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun color(id: Int) = ContextCompat.getColor(this, id)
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
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = column().apply { setBackgroundColor(color(R.color.ui_background)) }
        toolbar = MaterialToolbar(this).apply {
            title = "Gekko UI"
            setTitleTextColor(color(R.color.ui_text))
            setSubtitleTextColor(color(R.color.ui_muted))
            setBackgroundColor(color(R.color.ui_background))
            setNavigationOnClickListener { closeSettings() }
        }
        gear = toolbar.menu.add(getString(R.string.transmission_settings)).apply {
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
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (keyboardWasVisible && !keyboardVisible) finishBrightnessEditing()
            keyboardWasVisible = keyboardVisible
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            val focused = currentFocus
            if (keyboard.bottom > 0 && focused is EditText) focused.post { focused.requestRectangleOnScreen(
                android.graphics.Rect(0, 0, focused.width, focused.height + dp(20)), false) }
            insets
        }
        ViewCompat.requestApplyInsets(root)
        backCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (session.isRunning) session.cancel()
                else closeSettings()
            }
        }
        onBackPressedDispatcher.addCallback(this, backCallback)
        for (i in 0..3) drafts[i] = savedInstanceState?.getIntArray("draft$i")?.let { ProfileConfig.restore(i, it) }
        selectedProfile = (savedInstanceState?.getInt("profile", 0) ?: 0).coerceIn(0, 3)
        showProfile(selectedProfile)
        loadSettingsFields()
        if (savedInstanceState?.getBoolean("settings") == true) {
            durationField.setText(savedInstanceState.getString("duration"))
            correctionField.setText(savedInstanceState.getString("correction"))
            preparationField.setText(savedInstanceState.getString("preparation"))
            showSettings(true)
        }
        savedInstanceState?.let { state ->
            state.getBundle("brightness3")?.let(level3::restore)
                ?: state.getString("current3_mA")?.let(level3.current::setText)
            state.getBundle("brightness4")?.let(level4::restore)
                ?: state.getString("current4_mA")?.let(level4.current::setText)
        }
    }

    private fun card(parent: LinearLayout, heading: String, subtitle: String? = null): LinearLayout {
        val card = MaterialCardView(this).apply {
            radius = dp(20).toFloat(); cardElevation = 0f
            setCardBackgroundColor(color(R.color.ui_surface))
            strokeColor = color(R.color.ui_border); strokeWidth = dp(1)
        }
        val inside = column().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        inside.addView(text(heading, 18f).apply { setTypeface(typeface, Typeface.BOLD) })
        if (subtitle != null) inside.addView(text(subtitle, 13f, true).apply { setPadding(0, dp(4), 0, dp(8)) })
        card.addView(inside)
        parent.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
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

    private fun button(label: String, outlined: Boolean = false) = MaterialButton(this, null,
        if (outlined) com.google.android.material.R.attr.materialButtonOutlinedStyle
        else com.google.android.material.R.attr.materialButtonStyle).apply {
        text = label; isAllCaps = false; cornerRadius = dp(14)
        insetTop = 0; insetBottom = 0; minHeight = dp(52)
    }

    private fun field(parent: LinearLayout, label: String, suffix: String? = null,
                      decimal: Boolean = false, signed: Boolean = false, help: String? = null): TextInputEditText {
        if (help != null) {
            val header = row()
            header.addView(text(label, 15f), LinearLayout.LayoutParams(0, -2, 1f))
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
        }
        val box = TextInputLayout(this).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            setBoxCornerRadii(dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat())
            hint = label; suffixText = suffix
        }
        val edit = TextInputEditText(box.context).apply {
            filters = arrayOf(InputFilter.LengthFilter(32))
            setSingleLine(true); textSize = 17f
            inputType = InputType.TYPE_CLASS_NUMBER or (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0) or
                (if (signed) InputType.TYPE_NUMBER_FLAG_SIGNED else 0)
            if (decimal) keyListener = android.text.method.DigitsKeyListener.getInstance(
                if (signed) "0123456789.,-+" else "0123456789.,")
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, action, _ ->
                if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { hideKeyboard(); clearFocus(); true } else false
            }
        }
        box.addView(edit, LinearLayout.LayoutParams(-1, -2))
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) })
        return edit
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
        val actions = card(content, getString(R.string.button_actions), getString(R.string.button_legend))
        val labels = arrayOf("2C", "2C + H", "3C", "3C + H", "4C", "4C + H", "5C", "5C + H", "6C")
        val options = resources.getStringArray(R.array.slot1)
        for (i in labels.indices) {
            val box = TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedExposedDropdownMenuStyle).apply {
                hint = labels[i]
                setBoxCornerRadii(dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat())
            }
            val menu = MaterialAutoCompleteTextView(box.context).apply {
                inputType = InputType.TYPE_NULL
                setAdapter(ArrayAdapter(this@MainActivity, android.R.layout.simple_dropdown_item_1line, options))
                setOnItemClickListener { _, _, position, _ -> modeValues[i] = position }
                setOnClickListener { hideKeyboard(); showDropDown() }
            }
            box.addView(menu, LinearLayout.LayoutParams(-1, -2))
            actions.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            modeFields += menu
        }
        val levels = card(content, getString(R.string.brightness_levels))
        modelSummary = text("", 13f, true).apply { setPadding(0, dp(4), 0, dp(8)) }
        levels.addView(modelSummary)
        updateModelSummary()
        level4 = brightnessFields(levels, getString(R.string.level_4), "main")
        level3 = brightnessFields(levels, getString(R.string.level_3), "additional")
        val features = card(content, getString(R.string.flashlight_behavior))
        fun addToggle(label: Int) = SwitchMaterial(this).apply {
            setText(label)
            textSize = 16f
            minHeight = dp(52)
            features.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        beacon = addToggle(R.string.flag_beacon)
        backlight = addToggle(R.string.flag_backlight)
        discrete = addToggle(R.string.flag_discrete)
        memory = addToggle(R.string.flag_memory)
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

    private fun buildSettingsPage(): LinearLayout {
        val page = column()
        val (_, content) = scroll(page)
        val models = card(content, getString(R.string.flashlight_model), getString(R.string.model_selection_hint))
        val modelBox = TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedExposedDropdownMenuStyle).apply {
            hint = getString(R.string.flashlight_model)
            setBoxCornerRadii(dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat())
        }
        modelSelector = MaterialAutoCompleteTextView(modelBox.context).apply {
            tag = "flashlight_model"; inputType = InputType.TYPE_NULL
            setAdapter(ArrayAdapter(this@MainActivity, android.R.layout.simple_dropdown_item_1line,
                catalog.models.map { it.label }))
            setText(selectedModel.label, false)
            setOnClickListener { hideKeyboard(); showDropDown() }
            setOnItemClickListener { _, _, position, _ ->
                selectedModel = catalog.models[position]
                repository.saveModelId(selectedModel.id)
                level3.changeModel(selectedModel); level4.changeModel(selectedModel)
                updateModelSummary()
            }
        }
        modelBox.addView(modelSelector, LinearLayout.LayoutParams(-1, -2))
        models.addView(modelBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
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
        val options = resources.getStringArray(R.array.slot1)
        config.buttonActions.forEachIndexed { index, action ->
            modeValues[index] = action
            modeFields[index].setText(options[action], false)
        }
        beacon.isChecked = config.beaconEnabled
        backlight.isChecked = config.backlightEnabled
        discrete.isChecked = config.discreteAdjustment
        memory.isChecked = config.memoryEnabled
        level3.showLevel(config.additionalLevel)
        level4.showLevel(config.startupLevel)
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
    )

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
        toolbar.title = if (show) getString(R.string.transmission_settings) else "Gekko UI"
        toolbar.subtitle = if (show) getString(R.string.phone_parameters) else null
        toolbar.navigationIcon = if (show) ContextCompat.getDrawable(this, R.drawable.ic_back) else null
        toolbar.navigationContentDescription = getString(R.string.return_profile)
        gear.isVisible = !show
        instructions.isVisible = !show
        backCallback.isEnabled = show || session.isRunning
    }
    private fun closeSettings() {
        if (!inSettings || session.isRunning) return
        try { saveSettings(); hideKeyboard(); currentFocus?.clearFocus(); showSettings(false) }
        catch (e: Exception) { toast(e.message) }
    }
    private fun finishBrightnessEditing() {
        level3.finishEditing()
        level4.finishEditing()
    }

    private fun hideKeyboard() {
        finishBrightnessEditing()
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }
    private fun toast(message: String?) {
        if (!isDestroyed && !isFinishing) Toast.makeText(this,
            message ?: getString(R.string.check_settings), Toast.LENGTH_LONG).show()
    }
    private fun setStatus(message: String) {
        status.text = message
        settingsStatus.text = message
    }

    private fun transmit(cancelButton: MaterialButton, message: () -> String) {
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
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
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
    private fun setSending(cancelButton: MaterialButton?) {
        val sending = cancelButton != null
        fun update(view: View) {
            view.isEnabled = !sending
            if (view is ViewGroup) for (i in 0 until view.childCount) update(view.getChildAt(i))
        }
        update(mainPage); update(settingsPage)
        val actions = listOf(writeButton to R.string.write, testButton to R.string.test_unlock)
        for ((button, label) in actions) {
            button.isEnabled = !sending || button == cancelButton
            button.setText(if (button == cancelButton) R.string.cancel else label)
        }
        toolbar.isEnabled = !sending; gear.isEnabled = !sending
        instructions.isEnabled = !sending
        backCallback.isEnabled = sending || inSettings
    }
    override fun onSaveInstanceState(outState: Bundle) {
        drafts[selectedProfile] = captureConfig(false)
        for (i in 0..3) drafts[i]?.let { outState.putIntArray("draft$i", it.toLegacyValues()) }
        outState.putInt("profile", selectedProfile); outState.putBoolean("settings", inSettings)
        outState.putString("duration", durationField.text.toString()); outState.putString("correction", correctionField.text.toString())
        outState.putString("preparation", preparationField.text.toString())
        outState.putString("current3_mA", level3.current.text.toString()); outState.putString("current4_mA", level4.current.text.toString())
        outState.putBundle("brightness3", level3.save()); outState.putBundle("brightness4", level4.save())
        outState.putString("modelId", selectedModel.id)
        super.onSaveInstanceState(outState)
    }
    override fun onStart() {
        super.onStart()
        pendingResult?.let { pendingResult = null; handleResult(it) }
    }
    override fun onStop() {
        session.cancel()
        helpDialog?.dismiss()
        helpDialog = null
        super.onStop()
    }
    override fun onDestroy() { session.detach(); pendingResult = null; super.onDestroy() }
}
