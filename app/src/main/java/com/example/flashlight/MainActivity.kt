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
    private lateinit var durationField: EditText
    private lateinit var correctionField: EditText
    private lateinit var preparationField: EditText
    private lateinit var level3: BrightnessFields
    private lateinit var level4: BrightnessFields
    private val catalog by lazy {
        FlashlightCatalog.fromJson(assets.open("flashlight-models.json").bufferedReader().use { it.readText() })
    }
    private lateinit var selectedModel: FlashlightModel
    private lateinit var modelSummary: TextView
    private val tabs = mutableListOf<TextView>()
    private val editor by lazy { PandaEditor(this) }
    private lateinit var moonLevel: BrightnessFields
    private lateinit var activeField: Spinner
    private lateinit var voltage: EditText
    private lateinit var allButton: Button
    private lateinit var activateButton: Button
    private lateinit var calibrationButton: Button
    private val active get() = activeField.selectedItemPosition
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
            tag = "toolbar"
            title = getString(R.string.app_name)
            setTitleTextColor(color(R.color.ui_text))
            setSubtitleTextColor(color(R.color.ui_muted))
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
        for (i in 0..3) drafts[i] = savedInstanceState?.getIntArray("draft$i")?.let { ProfileConfig.parse(i, it) }
        pendingProfileExport = savedInstanceState?.getString("pendingProfileExport")
        selectedProfile = (savedInstanceState?.getInt("profile", 0) ?: 0).coerceIn(0, 3)
        activeField.setSelection(savedInstanceState?.getInt("active") ?: repository.active())
        voltage.setText(savedInstanceState?.getString("voltage").orEmpty())
        showProfile(selectedProfile)
        loadSettingsFields()
        if (savedInstanceState?.getBoolean("settings") == true) {
            durationField.setText(savedInstanceState.getString("duration"))
            correctionField.setText(savedInstanceState.getString("correction"))
            preparationField.setText(savedInstanceState.getString("preparation"))
            showSettings(true)
        }
        savedInstanceState?.let { state ->
            state.getBundle("moon")?.let(moonLevel::restore)
            state.getBundle("brightness3")?.let(level3::restore)
                ?: state.getString("current3_mA")?.let(level3.current::setText)
            state.getBundle("brightness4")?.let(level4::restore)
                ?: state.getString("current4_mA")?.let(level4.current::setText)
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
        val current = field(left, getString(R.string.current_input), getString(R.string.milliamps), decimal = true).apply {
            tag = "${key}_current"; contentDescription = "$label · ${getString(R.string.milliamps)}"
        }
        val flux = field(right, getString(R.string.flux_input), getString(R.string.lumens), decimal = true).apply {
            tag = "${key}_flux"; contentDescription = "$label · ${getString(R.string.lumens)}"
        }
        val fields = BrightnessFields(current, flux, selectedModel, ::hideKeyboard)
        val presetButton = button(getString(R.string.brightness_presets), outlined = true).apply {
            tag = "${key}_presets"
            contentDescription = "$label · $text"
            setOnClickListener {
                val model = selectedModel
                val names = resources.getStringArray(R.array.brightness_preset_names)
                val options = names.mapIndexed { index, name ->
                    val current = LevelCurrent.milliamps(LevelCurrent.stockLevels[index])
                    getString(R.string.brightness_preset_option, name, BrightnessFields.formatFlux(model.lumens(current)), BrightnessFields.format(current))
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
        val selector = button("LUT", true).apply {
            tag = "${key}_lut"
            setOnClickListener {
                hideKeyboard()
                val list = (1..120).map { n ->
                    val ma = LevelCurrent.milliamps(n)
                    "LUT $n   ·   ≈${BrightnessFields.format(ma)} ${getString(R.string.milliamps)}   ·   ≈${BrightnessFields.formatFlux(selectedModel.lumens(ma))} ${getString(R.string.lumens)}"
                }
                helpDialog?.dismiss()
                helpDialog = AlertDialog.Builder(this@MainActivity).setTitle(label)
                    .setSingleChoiceItems(list.toTypedArray(),fields.level(true)-1) { d,i ->
                        fields.showLevel(i+1)
                        d.dismiss()
                    }.setNegativeButton(android.R.string.cancel,null).show()
            }
        }
        fields.onLevel = { selector.text = "LUT $it" }
        val controls = row()
        controls.addView(selector, LinearLayout.LayoutParams(0,-2,2f))
        controls.addView(presetButton, LinearLayout.LayoutParams(0,-2,3f).apply { marginStart = dp(6) })
        parent.addView(controls, LinearLayout.LayoutParams(-1,-2))

        return fields
    }

    private fun updateModelSummary() {
        modelSummary.text = getString(R.string.model_brightness_summary, selectedModel.label, selectedModel.lumensAtMax)
    }

    private fun buildMainPage(): LinearLayout {
        val page = column()
        val tabRow = row().apply { setPadding(dp(16), dp(8), dp(16), 0) }
        for (i in drafts.indices) {
            val tab = text("P$i", 16f).apply {
                tag = "tab$i"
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
        val light = card(content,getString(R.string.brightness_levels))
        modelSummary = text("", 13f, true).apply { setPadding(0, dp(4), 0, dp(8)) }
        light.addView(modelSummary)
        updateModelSummary()
        moonLevel = brightnessFields(light,getString(R.string.moon),"moon")
        val primary = card(content,getString(R.string.primary))
        level4 = brightnessFields(primary,getString(R.string.level_4),"main")
        editor.mode(primary,0)
        val additional = card(content,getString(R.string.level_3))
        level3 = brightnessFields(additional,getString(R.string.level_4),"additional")
        editor.mode(additional,1)
        editor.ladder(card(content,getString(R.string.ladder),getString(R.string.ladder_hint)))
        editor.makeActions(card(content,getString(R.string.button_actions),getString(R.string.button_legend)))
        editor.behavior(card(content,getString(R.string.flashlight_behavior),getString(R.string.feature_hint)))
        content.addView(button(getString(R.string.copy_profile), true).apply {
            tag = "copy_profile"
            setOnClickListener {
                val src = try { captureConfig() } catch (e: IllegalArgumentException) {
                    toast(e.message); return@setOnClickListener
                }
                val targets = drafts.indices.filter { it != selectedProfile }
                helpDialog = AlertDialog.Builder(this@MainActivity).setTitle(R.string.copy_to)
                    .setItems(targets.map { "P$it" }.toTypedArray()) { _, i ->
                        val dst = src.copy(index = targets[i])
                        drafts[dst.index] = dst
                        repository.saveProfile(dst)
                        setStatus(getString(R.string.copied,dst.index))
                    }.setNegativeButton(R.string.cancel,null).show()
            }
        },LinearLayout.LayoutParams(-1,-2))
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
                    repository.saveActive(active)
                    LegacyProtocol.profile(config,active)
                }
            }
        }
        buttons.addView(unlockButton, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        buttons.addView(writeButton, LinearLayout.LayoutParams(0, -2, 1f))
        dock.addView(buttons); page.addView(dock)
        return page
    }

    private fun buildSettingsPage(): LinearLayout {
        val page = column()
        val (_, content) = scroll(page)
        val models = card(content, getString(R.string.flashlight_model), getString(R.string.model_selection_hint))
        val modelSelector = choice(models, getString(R.string.flashlight_model), catalog.models.map { it.label }) { position ->
            selectedModel = catalog.models[position]
            repository.saveModelId(selectedModel.id)
            moonLevel.changeModel(selectedModel); level3.changeModel(selectedModel); level4.changeModel(selectedModel)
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
        val banks = card(content,getString(R.string.banks),getString(R.string.bank_hint))
        activeField = editor.select(banks,getString(R.string.active),(0..3).map { "P$it" },"active")
        activateButton = button(getString(R.string.activate),true).apply {
            tag = "activate"
            setOnClickListener { transmit(this) {
                repository.saveActive(active)
                LegacyProtocol.activate(active)
            } }
        }
        banks.addView(activateButton,LinearLayout.LayoutParams(-1,-2))
        allButton = button(getString(R.string.write_all)).apply {
            tag = "write_all"
            setOnClickListener {
                if (session.isRunning) { session.cancel(); return@setOnClickListener }
                helpDialog = AlertDialog.Builder(this@MainActivity).setTitle(R.string.write_all)
                    .setMessage(getString(R.string.all_warning,active))
                    .setNegativeButton(R.string.cancel,null)
                    .setPositiveButton(R.string.write) { _,_ ->
                        transmit(this) {
                            val profiles = collectProfiles()
                            repository.saveProfiles(profiles,active)
                            LegacyProtocol.all(profiles,active)
                        }
                    }.show()
            }
        }
        banks.addView(allButton,LinearLayout.LayoutParams(-1,-2))
        val profileFiles = card(content, getString(R.string.profile_export_import))
        profileFiles.addView(button(getString(R.string.export_profiles_eep), true).apply {
            tag = "export_profiles_eep"
            setOnClickListener { exportProfiles() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        profileFiles.addView(button(getString(R.string.import_profiles_eep), true).apply {
            tag = "import_profiles_eep"
            setOnClickListener { openProfileImport() }
        }, LinearLayout.LayoutParams(-1, -2))
        val calibration = card(content,getString(R.string.calibration),getString(R.string.calibration_hint))
        voltage = field(calibration,getString(R.string.voltage),getString(R.string.volts),true,help=getString(R.string.calibration_help))
        voltage.tag = "voltage"
        calibrationButton = button(getString(R.string.calibrate),true).apply {
            tag = "calibrate"
            setOnClickListener { transmit(this) {
                try { LegacyProtocol.calibrate(voltage.text.toString()) }
                catch (_: IllegalArgumentException) { throw IllegalArgumentException(getString(R.string.voltage_error)) }
            } }
        }
        calibration.addView(calibrationButton,LinearLayout.LayoutParams(-1,-2))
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
        editor.show(config)
        moonLevel.showLevel(config.moon)
        level3.showLevel(config.extra)
        level4.showLevel(config.main)
        updateTarget()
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

    private fun updateTarget() {
        writeButton.text = getString(R.string.write_one,selectedProfile)
        setStatus(if (selectedProfile == 0) getString(R.string.send_with_active, active)
            else getString(R.string.send_only,selectedProfile,active))
    }

    private fun captureConfig(finalizeBrightness: Boolean = true) = editor.capture(selectedProfile,
        moonLevel.level(finalizeBrightness),level4.level(finalizeBrightness),level3.level(finalizeBrightness))

    private fun collectProfiles(): List<ProfileConfig> {
        drafts[selectedProfile] = captureConfig()
        return drafts.indices.map { drafts[it] ?: repository.profile(it) }
    }

    @Suppress("DEPRECATION")
    private fun exportProfiles() {
        if (session.isRunning || pendingProfileExport != null) return
        val contents = try {
            val profiles = collectProfiles()
            repository.saveProfiles(profiles,active)
            EepromProfileExport.encode(profiles,active)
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
                putExtra(Intent.EXTRA_TITLE, "gekko-ui-p4.eep")
            }, EXPORT_PROFILES)
        } catch (_: ActivityNotFoundException) {
            pendingProfileExport = null
            toast(getString(R.string.profile_file_picker_unavailable))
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
            toast(getString(R.string.profile_file_picker_unavailable))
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
        val file = try {
            val input = contentResolver.openInputStream(uri) ?: throw IOException("Document is unavailable")
            input.bufferedReader().use(EepromProfileImport::read)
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
        val profiles = file.profiles
        repository.saveProfiles(profiles,file.active)
        file.active?.let { activeField.setSelection(it) }
        for (profile in profiles) drafts[profile.index] = profile
        if (profiles.any { it.index == selectedProfile }) {
            currentFocus?.clearFocus()
            showProfile(selectedProfile)
        }
        toast(getString(R.string.import_profiles_loaded, profiles.joinToString(", ") { "P${it.index}" }))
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
        toolbar.subtitle = if (show) getString(R.string.phone_parameters) else null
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
        try { saveSettings(); repository.saveActive(active); hideKeyboard(); currentFocus?.clearFocus(); showSettings(false); updateTarget() }
        catch (e: Exception) { toast(e.message) }
    }
    private fun finishBrightnessEditing() {
        moonLevel.finishEditing()
        level3.finishEditing()
        level4.finishEditing()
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
        val actions = listOf(writeButton to R.string.write, testButton to R.string.test_unlock,
            calibrationButton to R.string.calibrate, allButton to R.string.write_all, activateButton to R.string.activate)
        for ((button, label) in actions) {
            button.isEnabled = !sending || button == cancelButton
            button.text = when (button) {
                cancelButton -> getString(R.string.cancel)
                writeButton -> getString(R.string.write_one,selectedProfile)
                else -> getString(label)
            }
        }
        toolbar.isEnabled = !sending; gear.isEnabled = !sending
        instructions.isEnabled = !sending
        updateBackCallback(sending || inSettings)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        runCatching { captureConfig(false) }.onSuccess { drafts[selectedProfile] = it }
        outState.putInt("active", active)
        outState.putString("voltage", voltage.text.toString())
        outState.putBundle("moon",moonLevel.save())
        for (i in 0..3) drafts[i]?.let { outState.putIntArray("draft$i", it.bytes(active)) }
        outState.putInt("profile", selectedProfile); outState.putBoolean("settings", inSettings)
        outState.putString("duration", durationField.text.toString()); outState.putString("correction", correctionField.text.toString())
        outState.putString("preparation", preparationField.text.toString())
        outState.putString("current3_mA", level3.current.text.toString()); outState.putString("current4_mA", level4.current.text.toString())
        outState.putBundle("brightness3", level3.save()); outState.putBundle("brightness4", level4.save())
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
        runCatching { captureConfig(false) }.onSuccess { drafts[selectedProfile] = it }
        repository.saveProfiles(drafts.filterNotNull(),active)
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
