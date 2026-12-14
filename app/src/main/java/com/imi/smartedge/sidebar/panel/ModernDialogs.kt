package com.imi.smartedge.sidebar.panel

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDialog
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * Option model rendered inside [showSelectionSheet].
 */
data class SelectionOption<T>(
    val value: T,
    val title: CharSequence,
    val subtitle: CharSequence? = null,
    @DrawableRes val iconRes: Int = 0
)

internal class SheetScaffold(
    val dialog: Dialog,
    val root: LinearLayout,
    val bodyHost: LinearLayout
)

internal fun Context.resolveM3Color(attr: Int, fallback: Int = Color.GRAY): Int =
    MaterialColors.getColor(this, attr, fallback)

internal data class ModalPalette(
    val isDark: Boolean,
    val cardBg: Int,
    val cardBorder: Int,
    val handleColor: Int,
    val dividerColor: Int,
    val closeBtnBg: Int,
    val defaultBadgeBg: Int,
    val defaultBadgeFg: Int,
    val optionBg: Int,
    val optionStroke: Int,
    val selectedBg: Int,
    val selectedStroke: Int,
    val wellBg: Int
)

internal fun Context.resolveModalPalette(): ModalPalette {
    val colorSurface = resolveM3Color(com.google.android.material.R.attr.colorSurface)
    val colorSurfaceContainer = resolveM3Color(com.google.android.material.R.attr.colorSurfaceContainer)
    val colorSurfaceHigh = resolveM3Color(com.google.android.material.R.attr.colorSurfaceContainerHigh)
    val colorOnSurface = resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
    val colorOutlineVariant = resolveM3Color(com.google.android.material.R.attr.colorOutlineVariant)
    val colorPrimary = resolveM3Color(com.google.android.material.R.attr.colorPrimary)

    val isDark = ColorUtils.calculateLuminance(colorSurface) < 0.35

    val opaqueBase = if (isDark) {
        ColorUtils.compositeColors(
            ColorUtils.setAlphaComponent(colorSurfaceHigh, 190),
            colorSurfaceContainer
        )
    } else {
        Color.WHITE
    }

    val cardBg = opaqueBase
    val cardBorder = if (isDark) 0x30FFFFFF else 0x20000000
    val handleColor = ColorUtils.setAlphaComponent(colorOnSurface, if (isDark) 58 else 42)
    val dividerColor = ColorUtils.setAlphaComponent(colorOnSurface, if (isDark) 20 else 18)

    val closeBtnBg = ColorUtils.setAlphaComponent(colorOnSurface, if (isDark) 22 else 14)
    val defaultBadgeBg = ColorUtils.setAlphaComponent(colorOnSurface, if (isDark) 20 else 14)
    val optionBg = ColorUtils.setAlphaComponent(colorOnSurface, if (isDark) 13 else 10)
    val optionStroke = if (isDark) 0x1AFFFFFF else colorOutlineVariant

    val selectedBg = if (isDark) {
        val focusBase = ColorUtils.blendARGB(colorSurfaceContainer, Color.BLACK, 0.45f)
        ColorUtils.compositeColors(ColorUtils.setAlphaComponent(colorPrimary, 72), focusBase)
    } else {
        ColorUtils.setAlphaComponent(colorPrimary, 40)
    }
    val selectedStroke = ColorUtils.setAlphaComponent(colorPrimary, if (isDark) 200 else 170)
    val wellBg = if (isDark) {
        ColorUtils.setAlphaComponent(Color.BLACK, 68)
    } else {
        ColorUtils.setAlphaComponent(colorSurfaceContainer, 195)
    }

    return ModalPalette(
        isDark = isDark,
        cardBg = cardBg,
        cardBorder = cardBorder,
        handleColor = handleColor,
        dividerColor = dividerColor,
        closeBtnBg = closeBtnBg,
        defaultBadgeBg = defaultBadgeBg,
        defaultBadgeFg = colorPrimary,
        optionBg = optionBg,
        optionStroke = optionStroke,
        selectedBg = selectedBg,
        selectedStroke = selectedStroke,
        wellBg = wellBg
    )
}

private fun Context.dpInt(dp: Float): Int = (dp * resources.displayMetrics.density).toInt()

/**
 * Builds a centered, floating Material 3 rounded card container used by both extension
 * dialogs and Fragment-based modals.
 */
internal fun Context.createCenteredModalCard(
    title: CharSequence,
    subtitle: CharSequence? = null,
    @DrawableRes headerIconRes: Int = 0,
    iconBgColor: Int? = null,
    iconTintColor: Int? = null,
    onClose: () -> Unit
): Triple<FrameLayout, LinearLayout, LinearLayout> {
    val maxCardWidth = min(
        resources.displayMetrics.widthPixels - dpInt(32f),
        dpInt(420f)
    )

    val basePadH = dpInt(16f)
    val basePadV = dpInt(24f)

    val overlay = FrameLayout(this).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setPadding(basePadH, basePadV, basePadH, basePadV)
        setOnClickListener { onClose() }
    }
    ViewCompat.setOnApplyWindowInsetsListener(overlay) { v, insets ->
        val barsAndIme = insets.getInsets(
            WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()
        )
        v.setPadding(basePadH, basePadV, basePadH, basePadV + barsAndIme.bottom)
        insets
    }

    val palette = resolveModalPalette()
    val colorOnSurface = resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
    val colorOnSurfaceVariant = resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)
    val cardRadiusPx = dpInt(28f).toFloat()

    val card = MaterialCardView(this).apply {
        layoutParams = FrameLayout.LayoutParams(
            maxCardWidth,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        radius = cardRadiusPx
        cardElevation = dpInt(12f).toFloat()
        setContentPadding(0, 0, 0, 0)
        setCardBackgroundColor(palette.cardBg)
        strokeWidth = dpInt(1f)
        strokeColor = palette.cardBorder
        isClickable = true
        isFocusable = false
    }

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
    }

    // Header bar
    val headerRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dpInt(20f), dpInt(18f), dpInt(16f), dpInt(14f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    if (headerIconRes != 0) {
        val badgeBg = iconBgColor ?: palette.defaultBadgeBg
        val badgeFg = iconTintColor ?: palette.defaultBadgeFg
        val badge = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(36f), dpInt(36f)).apply {
                marginEnd = dpInt(12f)
            }
            radius = dpInt(18f).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            setContentPadding(0, 0, 0, 0)
            setCardBackgroundColor(badgeBg)
            addView(ImageView(this@createCenteredModalCard).apply {
                layoutParams = FrameLayout.LayoutParams(dpInt(18f), dpInt(18f), Gravity.CENTER)
                setImageResource(headerIconRes)
                imageTintList = ColorStateList.valueOf(badgeFg)
            })
        }
        headerRow.addView(badge)
    }

    val titleCol = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dpInt(8f)
        }
    }
    titleCol.addView(TextView(this).apply {
        text = title
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(colorOnSurface)
    })
    if (!subtitle.isNullOrBlank()) {
        titleCol.addView(TextView(this).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(colorOnSurfaceVariant)
            setPadding(0, dpInt(2f), 0, 0)
        })
    }
    headerRow.addView(titleCol)

    val rippleAttr = TypedValue()
    theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, rippleAttr, true)
    val closeBtn = MaterialCardView(this).apply {
        layoutParams = LinearLayout.LayoutParams(dpInt(32f), dpInt(32f))
        radius = dpInt(16f).toFloat()
        cardElevation = 0f
        strokeWidth = 0
        setContentPadding(0, 0, 0, 0)
        setCardBackgroundColor(palette.closeBtnBg)
        isClickable = true
        isFocusable = true
        contentDescription = getString(R.string.dialog_close)
        if (rippleAttr.resourceId != 0) foreground = getDrawable(rippleAttr.resourceId)
        addView(ImageView(this@createCenteredModalCard).apply {
            layoutParams = FrameLayout.LayoutParams(dpInt(16f), dpInt(16f), Gravity.CENTER)
            setImageResource(R.drawable.ic_clear)
            imageTintList = ColorStateList.valueOf(colorOnSurfaceVariant)
        })
        setOnClickListener { onClose() }
    }
    headerRow.addView(closeBtn)
    root.addView(headerRow)

    // Subtle divider below header
    root.addView(View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(1f).coerceAtLeast(1))
        setBackgroundColor(palette.dividerColor)
    })

    val bodyHost = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpInt(14f), dpInt(10f), dpInt(14f), dpInt(16f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }
    root.addView(bodyHost)
    card.addView(root)
    overlay.addView(card)

    return Triple(overlay, root, bodyHost)
}

/**
 * Configures a floating centered dialog window with transparent canvas, scrim dim (no blur), and keyboard resize.
 */
internal fun Dialog.configureCenteredWindow() {
    window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setDimAmount(0.55f)
        @Suppress("DEPRECATION")
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
}

/**
 * Creates a centered, floating Material 3 popup dialog scaffold.
 */
internal fun Context.createBottomSheetScaffold(
    title: CharSequence,
    subtitle: CharSequence? = null,
    @DrawableRes headerIconRes: Int = 0,
    iconBgColor: Int? = null,
    iconTintColor: Int? = null
): SheetScaffold {
    val dialog = AppCompatDialog(this, R.style.SidePanel_CenteredModalWindow)
    val (overlay, root, bodyHost) = createCenteredModalCard(
        title = title,
        subtitle = subtitle,
        headerIconRes = headerIconRes,
        iconBgColor = iconBgColor,
        iconTintColor = iconTintColor,
        onClose = { dialog.dismiss() }
    )
    dialog.setContentView(overlay)
    dialog.configureCenteredWindow()
    dialog.setCanceledOnTouchOutside(true)
    return SheetScaffold(dialog, root, bodyHost)
}

/**
 * Builds a consistent tonal-outlined pill [MaterialButton] for secondary dialog actions
 * such as Cancel, Close, or Clear.
 */
internal fun Context.createDialogSecondaryButton(
    label: CharSequence,
    palette: ModalPalette = resolveModalPalette(),
    textColor: Int = resolveM3Color(com.google.android.material.R.attr.colorOnSurface),
    onClick: () -> Unit
): MaterialButton = MaterialButton(
    this,
    null,
    com.google.android.material.R.attr.materialButtonOutlinedStyle
).apply {
    text = label
    cornerRadius = dpInt(22f)
    strokeWidth = dpInt(1f).coerceAtLeast(1)
    strokeColor = ColorStateList.valueOf(palette.optionStroke)
    backgroundTintList = ColorStateList.valueOf(palette.optionBg)
    setTextColor(textColor)
    insetTop = 0
    insetBottom = 0
    minHeight = dpInt(44f)
    minWidth = dpInt(88f)
    setPadding(dpInt(18f), 0, dpInt(18f), 0)
    setOnClickListener { onClick() }
}

/**
 * Displays a centered, polished Material 3 popup list of rounded selectable option cards.
 */
fun <T> Context.showSelectionSheet(
    title: CharSequence,
    subtitle: CharSequence? = null,
    @DrawableRes headerIconRes: Int = 0,
    options: List<SelectionOption<T>>,
    selectedValue: T? = null,
    showSelectionCheck: Boolean = true,
    onSelect: (SelectionOption<T>) -> Unit
) {
    val scaffold = createBottomSheetScaffold(title, subtitle, headerIconRes)

    val maxListHeight = (resources.displayMetrics.heightPixels * 0.62f).toInt()
    val scrollView = NestedScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        isVerticalScrollBarEnabled = false
    }

    val listCol = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    val palette = resolveModalPalette()
    val colorPrimary = resolveM3Color(com.google.android.material.R.attr.colorPrimary)
    val colorOnPrimary = resolveM3Color(com.google.android.material.R.attr.colorOnPrimary)
    val colorOnSurface = resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
    val colorOnSurfaceVariant = resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)

    val rippleAttr = TypedValue()
    theme.resolveAttribute(android.R.attr.selectableItemBackground, rippleAttr, true)

    options.forEachIndexed { index, option ->
        val isSelected = showSelectionCheck && option.value == selectedValue
        val nextSelected = index + 1 < options.size && showSelectionCheck && options[index + 1].value == selectedValue

        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (isSelected || nextSelected) bottomMargin = dpInt(3f)
            }
            radius = dpInt(14f).toFloat()
            cardElevation = 0f
            strokeWidth = if (isSelected) dpInt(1.5f).coerceAtLeast(1) else 0
            strokeColor = palette.selectedStroke
            setContentPadding(0, 0, 0, 0)
            setCardBackgroundColor(if (isSelected) palette.selectedBg else Color.TRANSPARENT)
            alpha = if (showSelectionCheck && !isSelected) 0.78f else 1f
            isClickable = true
            isFocusable = true
            if (rippleAttr.resourceId != 0) {
                foreground = getDrawable(rippleAttr.resourceId)
            }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpInt(14f), dpInt(12f), dpInt(14f), dpInt(12f))
        }

        if (option.iconRes != 0) {
            row.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dpInt(22f), dpInt(22f)).apply {
                    marginEnd = dpInt(12f)
                }
                setImageResource(option.iconRes)
                imageTintList = ColorStateList.valueOf(if (isSelected) colorPrimary else colorOnSurfaceVariant)
            })
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = option.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", if (isSelected) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (isSelected && palette.isDark) Color.WHITE else colorOnSurface)
        })
        if (!option.subtitle.isNullOrBlank()) {
            textCol.addView(TextView(this).apply {
                text = option.subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(colorOnSurfaceVariant)
                setPadding(0, dpInt(2f), 0, 0)
            })
        }
        row.addView(textCol)

        if (isSelected) {
            val checkBadge = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dpInt(22f), dpInt(22f)).apply {
                    marginStart = dpInt(12f)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colorPrimary)
                }
                addView(ImageView(this@showSelectionSheet).apply {
                    layoutParams = FrameLayout.LayoutParams(dpInt(14f), dpInt(14f), Gravity.CENTER)
                    setImageResource(R.drawable.ic_check)
                    imageTintList = ColorStateList.valueOf(colorOnPrimary)
                })
            }
            row.addView(checkBadge)
        } else if (!showSelectionCheck) {
            row.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dpInt(18f), dpInt(18f)).apply {
                    marginStart = dpInt(10f)
                }
                setImageResource(R.drawable.ic_chevron_right)
                imageTintList = ColorStateList.valueOf(colorOnSurfaceVariant)
            })
        }

        card.addView(row)
        card.setOnClickListener {
            scaffold.dialog.dismiss()
            onSelect(option)
        }
        listCol.addView(card)

        if (index < options.lastIndex && !isSelected && !nextSelected) {
            listCol.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dpInt(1f).coerceAtLeast(1)
                ).apply {
                    marginStart = dpInt(14f)
                    marginEnd = dpInt(14f)
                }
                setBackgroundColor(palette.dividerColor)
            })
        }
    }

    scrollView.addView(listCol)
    scrollView.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            scrollView.viewTreeObserver.removeOnGlobalLayoutListener(this)
            if (scrollView.height > maxListHeight) {
                scrollView.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    maxListHeight
                )
            }
        }
    })
    scaffold.bodyHost.addView(scrollView)
    scaffold.dialog.show()
}

/**
 * Opens a centered M3 searchable app picker modal with Glide icons for either single
 * selection (onSingleSelect) or multi-selection (onMultiSave).
 */
fun Context.showAppPickerSheet(
    lifecycleScope: LifecycleCoroutineScope,
    title: CharSequence,
    subtitle: CharSequence? = null,
    @DrawableRes headerIconRes: Int = R.drawable.ic_row_apps,
    multiSelect: Boolean = false,
    initialSelectedPackages: List<String> = emptyList(),
    onSingleSelect: ((String) -> Unit)? = null,
    onMultiSave: ((List<String>) -> Unit)? = null
) {
    val scaffold = createBottomSheetScaffold(title, subtitle, headerIconRes)

    val loadingBox = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(0, dpInt(28f), 0, dpInt(28f))
        addView(ProgressBar(this@showAppPickerSheet).apply {
            layoutParams = LinearLayout.LayoutParams(dpInt(26f), dpInt(26f)).apply {
                marginEnd = dpInt(12f)
            }
        })
        addView(TextView(this@showAppPickerSheet).apply {
            setText(R.string.please_wait_apps)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant))
        })
    }
    scaffold.bodyHost.addView(loadingBox)
    scaffold.dialog.show()

    lifecycleScope.launch(Dispatchers.Main) {
        val allApps = withContext(Dispatchers.IO) {
            AppRepository(this@showAppPickerSheet).getAllApps()
        }
        if (!scaffold.dialog.isShowing) return@launch

        scaffold.bodyHost.removeAllViews()
        val sortedApps = allApps.sortedBy { it.appName.lowercase() }
        val selectedPkgs = initialSelectedPackages.toMutableSet()
        val iconAppearanceKey = PanelPreferences(this@showAppPickerSheet).appearanceKey

        val palette = resolveModalPalette()
        val colorPrimary = resolveM3Color(com.google.android.material.R.attr.colorPrimary)
        val colorOnPrimary = resolveM3Color(com.google.android.material.R.attr.colorOnPrimary)
        val colorOnSurface = resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
        val colorOnSurfaceVariant = resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)
        val colorOutlineVariant = resolveM3Color(com.google.android.material.R.attr.colorOutlineVariant)

        val searchLayout = TextInputLayout(
            this@showAppPickerSheet,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            hint = getString(R.string.hint_search_apps)
            endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
            boxBackgroundColor = palette.wellBg
            setBoxCornerRadii(dpInt(14f).toFloat(), dpInt(14f).toFloat(), dpInt(14f).toFloat(), dpInt(14f).toFloat())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dpInt(10f)
            }
        }
        val searchInput = TextInputEditText(searchLayout.context).apply {
            setSingleLine()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        searchLayout.addView(searchInput)
        scaffold.bodyHost.addView(searchLayout)

        val listHeight = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        var btnSave: MaterialButton? = null

        class AppSheetAdapter(private var items: List<AppInfo>) :
            RecyclerView.Adapter<AppSheetAdapter.VH>() {

            inner class VH(
                val card: MaterialCardView,
                val row: LinearLayout,
                val icon: ImageView,
                val name: TextView,
                val pkg: TextView,
                val checkBadge: FrameLayout
            ) : RecyclerView.ViewHolder(card)

            fun submit(filtered: List<AppInfo>) {
                items = filtered
                notifyDataSetChanged()
            }

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
                val ctx = parent.context
                val card = MaterialCardView(ctx).apply {
                    layoutParams = RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT,
                        RecyclerView.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dpInt(2f)
                    }
                    radius = dpInt(14f).toFloat()
                    cardElevation = 0f
                    strokeWidth = 0
                    setContentPadding(0, 0, 0, 0)
                }
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dpInt(12f), dpInt(10f), dpInt(12f), dpInt(10f))
                }
                val ivIcon = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(dpInt(38f), dpInt(38f)).apply {
                        marginEnd = dpInt(12f)
                    }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvName = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(colorOnSurface)
                }
                val tvPkg = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTextColor(colorOnSurfaceVariant)
                }
                col.addView(tvName)
                col.addView(tvPkg)

                val checkBadge = FrameLayout(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(dpInt(22f), dpInt(22f)).apply {
                        marginStart = dpInt(10f)
                    }
                    addView(ImageView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(dpInt(14f), dpInt(14f), Gravity.CENTER)
                        setImageResource(R.drawable.ic_check)
                        imageTintList = ColorStateList.valueOf(colorOnPrimary)
                    })
                }

                row.addView(ivIcon)
                row.addView(col)
                row.addView(checkBadge)
                card.addView(row)
                return VH(card, row, ivIcon, tvName, tvPkg, checkBadge)
            }

            override fun onBindViewHolder(holder: VH, position: Int) {
                val app = items[position]
                val isSelected = selectedPkgs.contains(app.packageName)

                holder.name.text = app.appName
                holder.pkg.text = app.packageName
                Glide.with(holder.icon.context)
                    .load(AppIconRequest(app.packageName, iconAppearanceKey))
                    .into(holder.icon)

                holder.card.setCardBackgroundColor(if (isSelected) palette.selectedBg else Color.TRANSPARENT)
                holder.card.strokeWidth = if (isSelected) dpInt(1.5f).coerceAtLeast(1) else 0
                holder.card.strokeColor = palette.selectedStroke
                holder.row.background = null

                if (multiSelect) {
                    holder.checkBadge.isVisible = true
                    holder.checkBadge.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (isSelected) {
                            setColor(colorPrimary)
                        } else {
                            setColor(Color.TRANSPARENT)
                            setStroke(dpInt(1.5f), colorOutlineVariant)
                        }
                    }
                    (holder.checkBadge.getChildAt(0) as ImageView).isVisible = isSelected
                } else {
                    holder.checkBadge.isVisible = isSelected
                    if (isSelected) {
                        holder.checkBadge.background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(colorPrimary)
                        }
                    }
                }

                holder.card.setOnClickListener {
                    if (multiSelect) {
                        if (!selectedPkgs.add(app.packageName)) {
                            selectedPkgs.remove(app.packageName)
                        }
                        notifyItemChanged(holder.bindingAdapterPosition)
                        btnSave?.text = "${getString(R.string.btn_save)} (${selectedPkgs.size})"
                    } else {
                        scaffold.dialog.dismiss()
                        onSingleSelect?.invoke(app.packageName)
                    }
                }
            }

            override fun getItemCount() = items.size
        }

        val adapter = AppSheetAdapter(sortedApps)
        val rv = RecyclerView(this@showAppPickerSheet).apply {
            layoutManager = LinearLayoutManager(this@showAppPickerSheet)
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                listHeight
            )
        }
        scaffold.bodyHost.addView(rv)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim().orEmpty()
                adapter.submit(
                    if (q.isEmpty()) sortedApps
                    else sortedApps.filter {
                        it.appName.contains(q, ignoreCase = true) ||
                            it.packageName.contains(q, ignoreCase = true)
                    }
                )
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        if (multiSelect) {
            val actionsRow = LinearLayout(this@showAppPickerSheet).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dpInt(12f)
                }
            }
            actionsRow.addView(
                this@showAppPickerSheet.createDialogSecondaryButton(
                    label = getString(android.R.string.cancel),
                    palette = palette
                ) { scaffold.dialog.dismiss() }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        dpInt(44f)
                    ).apply { marginEnd = dpInt(10f) }
                }
            )
            btnSave = MaterialButton(this@showAppPickerSheet).apply {
                text = "${getString(R.string.btn_save)} (${selectedPkgs.size})"
                cornerRadius = dpInt(22f)
                insetTop = 0
                insetBottom = 0
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpInt(44f)
                )
                setOnClickListener {
                    scaffold.dialog.dismiss()
                    onMultiSave?.invoke(selectedPkgs.toList())
                }
            }
            actionsRow.addView(btnSave)
            scaffold.bodyHost.addView(actionsRow)
        }
    }
}

/**
 * Displays a centered, styled log viewer popup with Copy, optional Clear, and Close actions.
 */
fun Context.showLogViewerSheet(
    title: CharSequence,
    subtitle: CharSequence? = null,
    logText: String,
    @DrawableRes headerIconRes: Int = R.drawable.ic_row_bug,
    onClear: (() -> Unit)? = null
) {
    val scaffold = createBottomSheetScaffold(title, subtitle, headerIconRes)

    val modalPalette = resolveModalPalette()
    val codeCard = MaterialCardView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.42f).toInt()
        )
        radius = dpInt(16f).toFloat()
        cardElevation = 0f
        setContentPadding(0, 0, 0, 0)
        setCardBackgroundColor(modalPalette.wellBg)
        strokeWidth = dpInt(1f)
        strokeColor = modalPalette.optionStroke
    }

    val scroll = ScrollView(this).apply {
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        addView(TextView(this@showLogViewerSheet).apply {
            text = logText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.MONOSPACE
            setTextColor(resolveM3Color(com.google.android.material.R.attr.colorOnSurface))
            setPadding(dpInt(14f), dpInt(14f), dpInt(14f), dpInt(14f))
            setTextIsSelectable(true)
        })
    }
    codeCard.addView(scroll)
    scaffold.bodyHost.addView(codeCard)

    val btnRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dpInt(14f)
        }
    }

    if (onClear != null) {
        btnRow.addView(
            createDialogSecondaryButton(
                label = "Clear",
                textColor = resolveM3Color(com.google.android.material.R.attr.colorError)
            ) {
                onClear()
                scaffold.dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpInt(44f)
                ).apply { marginEnd = dpInt(10f) }
            }
        )
    }

    btnRow.addView(
        createDialogSecondaryButton(
            label = getString(R.string.dialog_close)
        ) { scaffold.dialog.dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpInt(44f)
            ).apply { marginEnd = dpInt(10f) }
        }
    )

    btnRow.addView(MaterialButton(this).apply {
        setText(R.string.btn_copy)
        cornerRadius = dpInt(22f)
        insetTop = 0
        insetBottom = 0
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dpInt(44f)
        )
        setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(title, logText))
            scaffold.root.showModernToast("Copied to clipboard")
        }
    })

    scaffold.bodyHost.addView(btnRow)
    scaffold.dialog.show()
}

/**
 * Displays a centered numeric input modal (e.g., OEM Freeform Windowing ID).
 */
fun Context.showNumberInputSheet(
    title: CharSequence,
    subtitle: CharSequence? = null,
    hint: String,
    initialValue: String,
    helperNote: CharSequence? = null,
    @DrawableRes headerIconRes: Int = R.drawable.ic_row_split,
    onSave: (Int?) -> Unit
) {
    val scaffold = createBottomSheetScaffold(title, subtitle, headerIconRes)

    val inputLayout = TextInputLayout(
        this,
        null,
        com.google.android.material.R.attr.textInputOutlinedStyle
    ).apply {
        this.hint = hint
        setBoxCornerRadii(dpInt(14f).toFloat(), dpInt(14f).toFloat(), dpInt(14f).toFloat(), dpInt(14f).toFloat())
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }
    val editText = TextInputEditText(inputLayout.context).apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setText(initialValue)
        setSelection(text?.length ?: 0)
    }
    inputLayout.addView(editText)
    scaffold.bodyHost.addView(inputLayout)

    if (!helperNote.isNullOrBlank()) {
        scaffold.bodyHost.addView(TextView(this).apply {
            text = helperNote
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant))
            setPadding(dpInt(4f), dpInt(12f), dpInt(4f), dpInt(4f))
        })
    }

    val btnRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpInt(16f) }
    }
    btnRow.addView(
        createDialogSecondaryButton(
            label = getString(android.R.string.cancel)
        ) { scaffold.dialog.dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dpInt(44f), 1f).apply {
                marginEnd = dpInt(10f)
            }
        }
    )
    btnRow.addView(MaterialButton(this).apply {
        setText(R.string.btn_save)
        cornerRadius = dpInt(22f)
        insetTop = 0
        insetBottom = 0
        layoutParams = LinearLayout.LayoutParams(0, dpInt(44f), 1f)
        setOnClickListener {
            scaffold.dialog.dismiss()
            onSave(editText.text?.toString()?.toIntOrNull())
        }
    })
    scaffold.bodyHost.addView(btnRow)
    scaffold.dialog.show()
}

/**
 * Displays a centered frosted acrylic confirmation or alert dialog with optional destructive emphasis.
 */
fun Context.showConfirmationSheet(
    title: CharSequence,
    message: CharSequence,
    subtitle: CharSequence? = null,
    @DrawableRes headerIconRes: Int = R.drawable.ic_restore,
    positiveText: CharSequence = getString(android.R.string.ok),
    negativeText: CharSequence? = null,
    isDestructive: Boolean = false,
    onConfirm: (() -> Unit)? = null
) {
    val palette = resolveModalPalette()
    val colorError = resolveM3Color(com.google.android.material.R.attr.colorError)
    val colorOnError = resolveM3Color(com.google.android.material.R.attr.colorOnError)
    val colorOnSurfaceVariant = resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)

    val badgeBg = if (isDestructive) {
        ColorUtils.setAlphaComponent(colorError, if (palette.isDark) 48 else 32)
    } else null
    val badgeFg = if (isDestructive) colorError else null

    val scaffold = createBottomSheetScaffold(
        title = title,
        subtitle = subtitle,
        headerIconRes = headerIconRes,
        iconBgColor = badgeBg,
        iconTintColor = badgeFg
    )

    scaffold.bodyHost.addView(TextView(this).apply {
        text = message
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        setTextColor(colorOnSurfaceVariant)
        setLineSpacing(0f, 1.32f)
        setPadding(dpInt(4f), dpInt(4f), dpInt(4f), dpInt(8f))
    })

    val btnRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dpInt(14f) }
    }

    if (!negativeText.isNullOrBlank()) {
        btnRow.addView(
            createDialogSecondaryButton(
                label = negativeText,
                palette = palette
            ) { scaffold.dialog.dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dpInt(44f), 1f).apply {
                    marginEnd = dpInt(10f)
                }
            }
        )
    }

    btnRow.addView(MaterialButton(this).apply {
        text = positiveText
        cornerRadius = dpInt(22f)
        insetTop = 0
        insetBottom = 0
        if (isDestructive) {
            backgroundTintList = ColorStateList.valueOf(colorError)
            setTextColor(colorOnError)
        }
        setOnClickListener {
            scaffold.dialog.dismiss()
            onConfirm?.invoke()
        }
        layoutParams = if (!negativeText.isNullOrBlank()) {
            LinearLayout.LayoutParams(0, dpInt(44f), 1f)
        } else {
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(44f))
        }
    })

    scaffold.bodyHost.addView(btnRow)
    scaffold.dialog.show()
}
