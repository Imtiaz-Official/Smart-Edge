package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt

private fun View.dp(value: Float): Int =
    (value * resources.displayMetrics.density).roundToInt()

private fun View.resolveAttrColor(attr: Int, fallback: Int = 0): Int =
    MaterialColors.getColor(this, attr, fallback)

private fun Context.selectableItemBackgroundRes(): Int {
    val tv = TypedValue()
    theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
    return tv.resourceId
}

/**
 * Reusable M3 Action Row with optional leading icon, title, summary, trailing value, and chevron.
 */
class SettingsActionRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    val iconView: ImageView
    val titleView: TextView
    val summaryView: TextView
    val trailingView: TextView
    val chevronView: ImageView

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        setBackgroundResource(context.selectableItemBackgroundRes())
        minimumHeight = dp(58f)
        setPaddingRelative(dp(16f), dp(12f), dp(16f), dp(12f))

        iconView = ImageView(context).apply {
            layoutParams = LayoutParams(dp(24f), dp(24f)).apply {
                marginEnd = dp(16f)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            isVisible = false
        }
        addView(iconView)

        val textContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurface))
        }
        textContainer.addView(titleView)

        summaryView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            setPadding(0, dp(2f), 0, 0)
            isVisible = false
        }
        textContainer.addView(summaryView)
        addView(textContainer)

        trailingView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorPrimary))
            gravity = Gravity.END
            maxWidth = dp(132f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(12f)
                marginEnd = dp(4f)
            }
            isVisible = false
        }
        addView(trailingView)

        chevronView = ImageView(context).apply {
            layoutParams = LayoutParams(dp(20f), dp(20f)).apply {
                marginStart = dp(4f)
            }
            setImageResource(R.drawable.ic_chevron_right)
            imageTintList = ColorStateList.valueOf(
                resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
            )
            alpha = 0.7f
        }
        addView(chevronView)

        if (attrs != null) {
            val ta = context.obtainStyledAttributes(attrs, R.styleable.SettingsRow)
            try {
                titleView.text = ta.getText(R.styleable.SettingsRow_rowTitle) ?: ""
                val sum = ta.getText(R.styleable.SettingsRow_rowSummary)
                summaryView.text = sum
                summaryView.isVisible = !sum.isNullOrBlank()
                val trail = ta.getText(R.styleable.SettingsRow_rowTrailingText)
                trailingView.text = trail
                trailingView.isVisible = !trail.isNullOrBlank()
                val iconRes = ta.getResourceId(R.styleable.SettingsRow_rowIcon, 0)
                if (iconRes != 0) setIcon(iconRes)
                if (ta.hasValue(R.styleable.SettingsRow_rowIconTint)) {
                    iconView.imageTintList = ta.getColorStateList(R.styleable.SettingsRow_rowIconTint)
                } else {
                    iconView.imageTintList = ColorStateList.valueOf(
                        resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
                    )
                }
                chevronView.isVisible = ta.getBoolean(R.styleable.SettingsRow_showChevron, true)
            } finally {
                ta.recycle()
            }
        }
    }

    var title: CharSequence?
        get() = titleView.text
        set(value) {
            titleView.text = value ?: ""
        }

    var summary: CharSequence?
        get() = summaryView.text
        set(value) {
            summaryView.text = value
            summaryView.isVisible = !value.isNullOrBlank()
        }

    var trailingText: CharSequence?
        get() = trailingView.text
        set(value) {
            trailingView.text = value
            trailingView.isVisible = !value.isNullOrBlank()
        }

    fun setIcon(@DrawableRes resId: Int) {
        if (resId != 0) {
            iconView.setImageResource(resId)
            iconView.isVisible = true
        } else {
            iconView.isVisible = false
        }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.45f
    }
}

/**
 * Reusable M3 Switch Row with uniform leading icon, title, summary, and MaterialSwitch.
 */
class SettingsSwitchRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    val iconView: ImageView
    val titleView: TextView
    val summaryView: TextView
    val switchControl: MaterialSwitch

    private var suppressListener = false
    private var changeListener: ((Boolean) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        setBackgroundResource(context.selectableItemBackgroundRes())
        minimumHeight = dp(58f)
        setPaddingRelative(dp(16f), dp(12f), dp(16f), dp(12f))

        iconView = ImageView(context).apply {
            layoutParams = LayoutParams(dp(24f), dp(24f)).apply {
                marginEnd = dp(16f)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            isVisible = false
        }
        addView(iconView)

        val textContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12f)
            }
        }

        titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurface))
        }
        textContainer.addView(titleView)

        summaryView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            setPadding(0, dp(2f), 0, 0)
            isVisible = false
        }
        textContainer.addView(summaryView)
        addView(textContainer)

        switchControl = MaterialSwitch(context).apply {
            id = View.generateViewId()
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            isSaveEnabled = false
        }
        addView(switchControl)

        if (attrs != null) {
            val ta = context.obtainStyledAttributes(attrs, R.styleable.SettingsRow)
            try {
                titleView.text = ta.getText(R.styleable.SettingsRow_rowTitle) ?: ""
                val sum = ta.getText(R.styleable.SettingsRow_rowSummary)
                summaryView.text = sum
                summaryView.isVisible = !sum.isNullOrBlank()
                val iconRes = ta.getResourceId(R.styleable.SettingsRow_rowIcon, 0)
                if (iconRes != 0) setIcon(iconRes)
                if (ta.hasValue(R.styleable.SettingsRow_rowIconTint)) {
                    iconView.imageTintList = ta.getColorStateList(R.styleable.SettingsRow_rowIconTint)
                } else {
                    iconView.imageTintList = ColorStateList.valueOf(
                        resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
                    )
                }
                if (ta.hasValue(R.styleable.SettingsRow_rowChecked)) {
                    switchControl.isChecked = ta.getBoolean(R.styleable.SettingsRow_rowChecked, false)
                }
            } finally {
                ta.recycle()
            }
        }

        setOnClickListener {
            if (isEnabled && switchControl.isEnabled) {
                switchControl.toggle()
            }
        }

        switchControl.setOnCheckedChangeListener { _, isChecked ->
            if (!suppressListener) {
                changeListener?.invoke(isChecked)
            }
        }
    }

    var title: CharSequence?
        get() = titleView.text
        set(value) {
            titleView.text = value ?: ""
        }

    var summary: CharSequence?
        get() = summaryView.text
        set(value) {
            summaryView.text = value
            summaryView.isVisible = !value.isNullOrBlank()
        }

    var isChecked: Boolean
        get() = switchControl.isChecked
        set(value) {
            switchControl.isChecked = value
        }

    fun setCheckedSilently(checked: Boolean) {
        suppressListener = true
        switchControl.isChecked = checked
        suppressListener = false
    }

    fun setOnCheckedChangeListener(listener: ((Boolean) -> Unit)?) {
        changeListener = listener
    }

    fun setIcon(@DrawableRes resId: Int) {
        if (resId != 0) {
            iconView.setImageResource(resId)
            iconView.isVisible = true
        } else {
            iconView.isVisible = false
        }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        switchControl.isEnabled = enabled
        alpha = if (enabled) 1f else 0.45f
    }
}

/**
 * Reusable M3 Slider Row with optional leading icon, title, summary, inline live value badge,
 * and Material Slider (DefaultMarkerSlider).
 */
class SettingsSliderRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    val iconView: ImageView
    val titleView: TextView
    val summaryView: TextView
    val valueView: TextView
    val resetButton: ImageView
    val slider: DefaultMarkerSlider

    var valueSuffix: String = ""
    var valueFormatter: ((Float) -> String)? = null

    private var suppressListener = false
    private var changeListener: ((Float, Boolean) -> Unit)? = null

    init {
        orientation = VERTICAL
        setPaddingRelative(dp(16f), dp(12f), dp(16f), dp(8f))

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        iconView = ImageView(context).apply {
            layoutParams = LayoutParams(dp(24f), dp(24f)).apply {
                marginEnd = dp(16f)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            isVisible = false
        }
        header.addView(iconView)

        val textContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12f)
            }
        }

        titleView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurface))
        }
        textContainer.addView(titleView)

        summaryView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            setPadding(0, dp(2f), 0, 0)
            isVisible = false
        }
        textContainer.addView(summaryView)
        header.addView(textContainer)

        valueView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorPrimary))
            gravity = Gravity.END
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        }
        header.addView(valueView)

        val borderlessBgTv = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, borderlessBgTv, true)
        resetButton = ImageView(context).apply {
            layoutParams = LayoutParams(dp(28f), dp(28f)).apply {
                marginStart = dp(6f)
            }
            setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
            setImageResource(R.drawable.ic_restore)
            imageTintList = ColorStateList.valueOf(
                resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
            )
            if (borderlessBgTv.resourceId != 0) setBackgroundResource(borderlessBgTv.resourceId)
            isClickable = true
            isFocusable = true
            contentDescription = "Reset"
            isVisible = false
        }
        header.addView(resetButton)
        addView(header)

        slider = DefaultMarkerSlider(context).apply {
            id = View.generateViewId()
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4f)
            }
            labelBehavior = LabelFormatter.LABEL_GONE
            isSaveEnabled = false
        }
        addView(slider)

        if (attrs != null) {
            val ta = context.obtainStyledAttributes(attrs, R.styleable.SettingsRow)
            try {
                titleView.text = ta.getText(R.styleable.SettingsRow_rowTitle) ?: ""
                val sum = ta.getText(R.styleable.SettingsRow_rowSummary)
                summaryView.text = sum
                summaryView.isVisible = !sum.isNullOrBlank()
                valueSuffix = ta.getString(R.styleable.SettingsRow_valueSuffix) ?: ""
                val iconRes = ta.getResourceId(R.styleable.SettingsRow_rowIcon, 0)
                if (iconRes != 0) setIcon(iconRes)
                if (ta.hasValue(R.styleable.SettingsRow_rowIconTint)) {
                    iconView.imageTintList = ta.getColorStateList(R.styleable.SettingsRow_rowIconTint)
                } else {
                    iconView.imageTintList = ColorStateList.valueOf(
                        resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
                    )
                }
                val from = ta.getFloat(R.styleable.SettingsRow_sliderValueFrom, 0f)
                val to = ta.getFloat(R.styleable.SettingsRow_sliderValueTo, 100f)
                val step = ta.getFloat(R.styleable.SettingsRow_sliderStepSize, 0f)
                val initial = ta.getFloat(R.styleable.SettingsRow_sliderValue, from)
                slider.valueFrom = from
                slider.valueTo = to
                slider.stepSize = 0f
                slider.sectionStep = step
                slider.value = initial.coerceIn(from, to)
            } finally {
                ta.recycle()
            }
        }

        updateValueLabel(slider.value)

        slider.addOnChangeListener(Slider.OnChangeListener { _, value, fromUser ->
            updateValueLabel(value)
            if (!suppressListener) {
                changeListener?.invoke(value, fromUser)
            }
        })
    }

    var title: CharSequence?
        get() = titleView.text
        set(value) {
            titleView.text = value ?: ""
        }

    var summary: CharSequence?
        get() = summaryView.text
        set(value) {
            summaryView.text = value
            summaryView.isVisible = !value.isNullOrBlank()
        }

    var value: Float
        get() = slider.value
        set(v) {
            val clamped = v.coerceIn(slider.valueFrom, slider.valueTo)
            slider.value = clamped
            updateValueLabel(clamped)
        }

    fun setValueSilently(v: Float) {
        suppressListener = true
        val clamped = v.coerceIn(slider.valueFrom, slider.valueTo)
        val step = slider.stepSize
        val snapped = if (step > 0f) {
            val steps = ((clamped - slider.valueFrom) / step).roundToInt()
            (slider.valueFrom + steps * step).coerceIn(slider.valueFrom, slider.valueTo)
        } else {
            clamped
        }
        slider.value = snapped
        updateValueLabel(snapped)
        suppressListener = false
    }

    fun setOnSliderChangeListener(listener: ((value: Float, fromUser: Boolean) -> Unit)?) {
        changeListener = listener
    }

    fun setOnResetClickListener(listener: (() -> Unit)?) {
        resetButton.isVisible = listener != null
        resetButton.setOnClickListener { listener?.invoke() }
    }

    fun setOnStopTrackingTouchListener(listener: () -> Unit) {
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                listener()
            }
        })
    }

    fun refreshLabel() {
        updateValueLabel(slider.value)
    }

    private fun updateValueLabel(v: Float) {
        val formatter = valueFormatter
        valueView.text = if (formatter != null) {
            formatter(v)
        } else {
            "${v.roundToInt()}$valueSuffix"
        }
    }

    fun setIcon(@DrawableRes resId: Int) {
        if (resId != 0) {
            iconView.setImageResource(resId)
            iconView.isVisible = true
        } else {
            iconView.isVisible = false
        }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        slider.isEnabled = enabled
        alpha = if (enabled) 1f else 0.45f
    }
}
