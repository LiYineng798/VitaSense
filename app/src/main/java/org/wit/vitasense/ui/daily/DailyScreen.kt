package org.wit.vitasense.ui.daily

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import org.wit.vitasense.R
import org.wit.vitasense.VitaSenseApplication
import org.wit.vitasense.databinding.FragmentHealthFeatureBinding
import org.wit.vitasense.ui.theme.ThemeAttrColorResolver
import java.time.*

internal fun Context.dp(value: Int) = (resources.displayMetrics.density * value).toInt()
internal fun Context.tint(attr: Int) = ThemeAttrColorResolver.color(this, attr)
internal val surface = com.google.android.material.R.attr.colorSurface
internal val accent = R.attr.vsColorPrimaryStrong
internal val soft = R.attr.vsColorPrimarySoft
internal val ink = android.R.attr.textColorPrimary
internal val muted = android.R.attr.textColorSecondary

internal fun View.round(color: Int, radius: Int = 20) {
    background = GradientDrawable().apply {
        cornerRadius = context.dp(radius).toFloat()
        setColor(context.tint(color))
    }
}

internal fun LinearLayout.box(color: Int = surface, inset: Int = 16) = LinearLayout(context).also {
    it.orientation = LinearLayout.VERTICAL
    it.round(color)
    val p = context.dp(inset)
    it.setPadding(p,p,p,p)
    addView(it, LinearLayout.LayoutParams(-1,-2).apply { topMargin = context.dp(14) })
}

internal fun LinearLayout.line() = LinearLayout(context).also {
    it.gravity = Gravity.CENTER_VERTICAL
    addView(it, -1, -2)
}

internal fun LinearLayout.label(value: String, size: Int = 15, color: Int = ink, bold: Boolean = false): TextView =
    TextView(context).also {
        it.text = value
        it.textSize = size.toFloat()
        it.setTextColor(context.tint(color))
        if (bold) it.setTypeface(it.typeface, Typeface.BOLD)
        it.setPadding(0,context.dp(4),0,context.dp(4))
        it.setLineSpacing(context.dp(2).toFloat(),1f)
        if (orientation == LinearLayout.HORIZONTAL) addView(it, LinearLayout.LayoutParams(0,-2,1f))
        else addView(it,-1,-2)
    }

internal fun LinearLayout.row(title: String, value: String = "›", click: (() -> Unit)? = null) = line().apply {
    minimumHeight = context.dp(48)
    label(title,16)
    label(value, if (value == "›") 22 else 15, if (click == null) muted else accent).apply {
        gravity = Gravity.END
        layoutParams = LinearLayout.LayoutParams(-2,-2)
    }
    if (click != null) {
        isFocusable = true
        setOnClickListener { click() }
        val attrs = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        foreground = attrs.getDrawable(0)
        attrs.recycle()
    }
}

internal fun LinearLayout.button(title: String, click: () -> Unit) = MaterialButton(context).also {
    it.text = title
    it.isAllCaps = false
    it.minimumHeight = context.dp(52)
    it.setOnClickListener { click() }
    addView(it, LinearLayout.LayoutParams(-1,-2).apply { topMargin = context.dp(12) })
}

internal fun LinearLayout.input(placeholder: String, value: String = "", lines: Int = 1) = EditText(context).also {
    it.hint = placeholder
    it.setText(value)
    it.textSize = 16f
    it.minLines = lines
    it.isSingleLine = lines == 1
    it.gravity = Gravity.TOP
    it.minimumHeight = context.dp(48)
    addView(it,-1,-2)
}

internal fun LinearLayout.options(values: List<String>, selected: List<String>, single: Boolean = true): () -> List<String> {
    val group = ChipGroup(context)
    group.isSingleSelection = single
    group.isSelectionRequired = single
    group.chipSpacingVertical = 0
    addView(group,-1,-2)
    val chips = values.map { name ->
        Chip(context).apply {
            id = View.generateViewId()
            text = name
            isCheckable = true
            isCheckedIconVisible = false
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            chipBackgroundColor = android.content.res.ColorStateList(states, intArrayOf(
                context.tint(androidx.appcompat.R.attr.colorPrimary), context.tint(surface)))
            setTextColor(android.content.res.ColorStateList(states, intArrayOf(
                context.tint(com.google.android.material.R.attr.colorOnPrimary), context.tint(ink))))
            setEnsureMinTouchTargetSize(true)
            group.addView(this)
            isChecked = name in selected
        }
    }
    return { chips.filter { it.isChecked }.map { it.text.toString() } }
}

internal fun LinearLayout.scale(title: String, initial: Int = 5, limit: Int = 10): SeekBar {
    val text = label("$title   $initial / $limit", 15, ink, true)
    return SeekBar(context).also {
        it.min = 1
        it.max = limit
        it.progress = initial
        it.contentDescription = title
        it.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, n: Int, user: Boolean) { text.text = "$title   $n / $limit" }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
        addView(it, -1, context.dp(48))
    }
}

internal fun Context.column() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(22),dp(10),dp(22),dp(12))
}

internal fun LinearLayout.time(title: String, initial: LocalTime): () -> LocalTime {
    var time = initial.withSecond(0).withNano(0)
    lateinit var value: TextView
    val line = row(title, time.toString()) {
        TimePickerDialog(context, { _, h, m ->
            time = LocalTime.of(h, m)
            value.text = time.toString()
        }, time.hour, time.minute, true).show()
    }
    value = line.getChildAt(1) as TextView
    return { time }
}

internal fun Context.pick(initial: LocalDate, onDate: (LocalDate) -> Unit) {
    DatePickerDialog(this, { _, y,m,d -> onDate(LocalDate.of(y,m+1,d)) },
        initial.year, initial.monthValue-1, initial.dayOfMonth).apply {
        datePicker.maxDate = System.currentTimeMillis()
    }.show()
}

abstract class DailyScreen(private val title: String) : Fragment(R.layout.fragment_health_feature) {
    protected val app get() = (requireActivity().application as VitaSenseApplication).appContainer
    protected val repo get() = app.daily
    protected val ctx get() = requireContext()
    protected val content get() = FragmentHealthFeatureBinding.bind(requireView()).content
    private var loading: Job? = null
    private var saving = false
    private var dialog: androidx.appcompat.app.AlertDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentHealthFeatureBinding.bind(view)
        b.titleText.text = title
        b.statusText.isVisible = false
        b.backButton.setOnClickListener { findNavController().navigateUp() }
        refresh()
    }

    protected abstract suspend fun render(root: LinearLayout)

    protected fun refresh() {
        loading?.cancel()
        loading = viewLifecycleOwner.lifecycleScope.launch {
            val container = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            try {
                render(container)
                ensureActive()
                content.removeAllViews()
                content.addView(container, -1, -2)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                android.util.Log.e("Daily", "Screen unavailable", e)
                message("Could not load $title")
            }
        }
    }

    protected fun save(block: suspend () -> Unit) {
        if (saving) return
        saving = true
        viewLifecycleOwner.lifecycleScope.launch {
            try { block(); if (view != null) refresh() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message("Could not save. Check the entry and try again.") }
            finally { saving = false }
        }
    }

    protected fun go(id: Int) = findNavController().navigate(id)
    protected fun message(text: String) { Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show() }

    protected fun closeForm() { dialog?.dismiss() }

    protected fun form(title: String, fields: LinearLayout, action: String = "Save", submit: () -> Boolean) {
        dialog = MaterialAlertDialogBuilder(ctx).setTitle(title)
            .setView(ScrollView(ctx).apply { addView(fields) })
            .setNegativeButton("Cancel",null).setPositiveButton(action,null).show().also { d ->
                d.getButton(-1).setOnClickListener { if (submit()) d.dismiss() }
            }
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        super.onDestroyView()
    }
}
