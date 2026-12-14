package com.example.flashlight

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.*

/** View binding for the 12 gestures, the two flag bytes and the shared ladder. */
internal class PandaEditor(private val ctx: Context) {
    private val strings get() = ctx.resources
    private fun dp(value: Int) = (value * strings.displayMetrics.density).toInt()
    private val names = strings.getStringArray(R.array.slot1)
    private val gestures = listOf("H","1C","1C + H","2C","2C + H","3C","3C + H","4C","4C + H","5C","5C + H","6C")
    private val lut = (1..120).map { "LUT $it  ·  ≈${BrightnessFields.format(LevelCurrent.milliamps(it))} ${ctx.getString(R.string.milliamps)}" }
    private val actionCodes = gestures.map { name -> names.indices.filter { it != 18 || name.endsWith("H") } }
    private val actions = mutableListOf<Spinner>()
    private val hidden = mutableListOf<CheckBox>()
    private val options = arrayOfNulls<Switch>(8)
    private lateinit var beacon: Switch
    private lateinit var backlight: Switch
    private lateinit var pa3Dark: Switch
    private lateinit var locked: Switch
    private lateinit var turbo: Spinner
    private lateinit var ticks: Spinner
    private lateinit var boundary: Spinner
    private lateinit var ladderType: Spinner
    private lateinit var count: Spinner
    private lateinit var low: Spinner
    private lateinit var high: Spinner
    private lateinit var step: Spinner
    private val points = mutableListOf<Spinner>()
    private lateinit var table: LinearLayout
    private lateinit var numeric: LinearLayout
    private var unusedLevels = emptyList<Int>()

    private fun row(parent: LinearLayout) = LinearLayout(ctx).also {
        it.gravity = Gravity.CENTER_VERTICAL
        parent.addView(it, LinearLayout.LayoutParams(-1,-2))
    }
    private fun caption(parent: LinearLayout, label: String, width: Int = -1) {
        parent.addView(TextView(ctx).apply {
            text = label
            textSize = 14f
            setTextColor(ctx.getColor(R.color.ui_muted))
            setPadding(0,dp(6),0,dp(4))
        },LinearLayout.LayoutParams(width,-2))
    }
    fun select(parent: LinearLayout, label: String, entries: List<String>, id: String,
               inline: Boolean = false, update: (() -> Unit)? = null): Spinner {
        if (!inline) caption(parent,label)
        return Spinner(ctx, Spinner.MODE_DIALOG).apply {
            tag = id
            prompt = label
            contentDescription = label
            minimumHeight = dp(48)
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, entries).also {
                it.setDropDownViewResource(android.R.layout.simple_list_item_single_choice)
            }
            if (update != null) onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = update()
            }
            parent.addView(this, if (inline) LinearLayout.LayoutParams(0,-2,1f) else LinearLayout.LayoutParams(-1,-2))
        }
    }
    private fun toggle(parent: LinearLayout, label: Int, id: String) = Switch(ctx).apply {
        tag = id
        setText(label)
        textSize = 16f
        minHeight = dp(48)
        switchPadding = dp(10)
        parent.addView(this, LinearLayout.LayoutParams(-1,-2))
    }
    fun makeActions(parent: LinearLayout) {
        for ((i,name) in gestures.withIndex()) {
            val line = row(parent)
            caption(line,name,dp(55))
            actions += select(line,name,actionCodes[i].map { names[it] },"gesture$i",true)
            hidden += CheckBox(ctx).apply {
                tag = "hidden$i"
                contentDescription = ctx.getString(R.string.hidden_action,name)
                line.addView(this, LinearLayout.LayoutParams(dp(44),dp(48)))
            }
        }
    }
    fun mode(parent: LinearLayout, index: Int) {
        val labels = listOf(R.string.flag_memory,R.string.flag_discrete,R.string.allow_adjust,R.string.fast_ramp)
        labels.forEachIndexed { i,label ->
            val bit = i*2+index
            options[bit] = toggle(parent,label,"option$bit")
        }
        options[index+2]!!.setOnCheckedChangeListener { _,_ -> refresh() }
        options[index+4]!!.setOnCheckedChangeListener { _,_ -> refresh() }
    }
    fun behavior(parent: LinearLayout) {
        turbo = select(parent,"Turbo",listOf("3 A","5 A"),"turbo")
        ticks = select(parent,ctx.getString(R.string.click_timeout),(20..50).map {
            "${it*10} ${ctx.getString(R.string.milliseconds)}"
        },"ticks")
        beacon = toggle(parent,R.string.flag_beacon,"beacon")
        backlight = toggle(parent,R.string.flag_backlight,"backlight")
        pa3Dark = toggle(parent,R.string.pa3_dark,"pa3Dark")
        locked = toggle(parent,R.string.locked,"locked")
    }
    fun ladder(parent: LinearLayout) {
        boundary = select(parent,ctx.getString(R.string.edge),strings.getStringArray(R.array.edges).toList(),"edge")
        ladderType = select(parent,ctx.getString(R.string.ladder_type),strings.getStringArray(R.array.ladder_types).toList(),"ladder_type",update=::refresh)
        fun column() = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            parent.addView(this,LinearLayout.LayoutParams(-1,-2))
        }
        numeric = column()
        low = select(numeric,ctx.getString(R.string.low),lut,"low")
        high = select(numeric,ctx.getString(R.string.high),lut,"high")
        step = select(numeric,ctx.getString(R.string.step),(1..120).map { it.toString() },"step")
        table = column()
        count = select(table,ctx.getString(R.string.count),(1..8).map { it.toString() },"count",update=::refresh)
        repeat(8) { i ->
            val line = row(table)
            caption(line,(i+1).toString(),dp(32))
            points += select(line,ctx.getString(R.string.point,i+1),lut,"point$i",true)
        }
    }
    private fun refresh() {
        if (!::count.isInitialized || points.size != 8) return
        table.visibility = if (ladderType.selectedItemPosition == 0) View.VISIBLE else View.GONE
        numeric.visibility = if (table.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        points.forEachIndexed { i,v ->
            (v.parent as View).visibility = if (i<=count.selectedItemPosition) View.VISIBLE else View.GONE
        }
        for (i in 0..1) options[i+6]?.visibility =
            if (options[i+2]?.isChecked == true || options[i+4]?.isChecked == false) View.GONE else View.VISIBLE
    }
    fun show(p: ProfileConfig) {
        p.actions.forEachIndexed { i,a ->
            actions[i].setSelection(actionCodes[i].indexOf(a and 127))
            hidden[i].isChecked = a and 128 != 0
        }
        options.forEachIndexed { i,v -> v!!.isChecked = p.options and (1 shl i) != 0 }
        beacon.isChecked = p.system and 1 != 0
        backlight.isChecked = p.system and 2 != 0
        pa3Dark.isChecked = p.system and 64 != 0
        locked.isChecked = p.system and 32 != 0
        turbo.setSelection((p.system shr 2) and 1)
        boundary.setSelection(((p.system shr 3) and 3).coerceAtMost(2))
        ticks.setSelection(p.ticks-20)
        low.setSelection(p.low-1)
        high.setSelection(p.high-1)
        step.setSelection(if (p.step == 0) 18 else p.step-1)
        ladderType.setSelection(if (p.step == 0) 0 else 1)
        unusedLevels = if (p.step == 0) emptyList() else p.levels
        val levels = p.levels.ifEmpty {
            ((p.low..p.high step p.step.coerceAtLeast(1)).take(7) + p.high).distinct()
        }
        count.setSelection(levels.size-1)
        points.forEachIndexed { i,v -> v.setSelection((levels.getOrNull(i) ?: (levels.last()+i-levels.size+1).coerceAtMost(120))-1) }
        refresh()
    }
    fun capture(index: Int, moon: Int, main: Int, extra: Int): ProfileConfig {
        val explicit = ladderType.selectedItemPosition == 0
        val levels = if (explicit) points.take(count.selectedItemPosition+1).map { it.selectedItemPosition+1 } else unusedLevels
        require(!explicit || levels.zipWithNext().all { (a,b) -> a < b }) { ctx.getString(R.string.order_error) }
        val min = if (explicit) levels.first() else low.selectedItemPosition+1
        val max = if (explicit) levels.last() else high.selectedItemPosition+1
        require(min <= max) { ctx.getString(R.string.range_error) }
        val flags = options.indices.sumOf { if (options[it]!!.isChecked) 1 shl it else 0 }
        val system = (if (beacon.isChecked) 1 else 0) or (if (backlight.isChecked) 2 else 0) or
            (turbo.selectedItemPosition shl 2) or (boundary.selectedItemPosition shl 3) or (if (locked.isChecked) 32 else 0) or
            (if (pa3Dark.isChecked) 64 else 0)
        val codes = actions.mapIndexed { i,field ->
            actionCodes[i][field.selectedItemPosition] or (if (hidden[i].isChecked) 128 else 0)
        }
        return ProfileConfig(index,codes,moon,main,extra,flags,system,ticks.selectedItemPosition+20,
            min,max,if (explicit) 0 else step.selectedItemPosition+1,levels)
    }
}
