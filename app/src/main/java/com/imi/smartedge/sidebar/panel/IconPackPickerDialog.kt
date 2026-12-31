package com.imi.smartedge.sidebar.panel

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class IconPackPickerDialog : DialogFragment() {

    private lateinit var panelPrefs: PanelPreferences
    private lateinit var iconPackManager: IconPackManager
    private var onSelected: (() -> Unit)? = null

    companion object {
        const val TAG = "IconPackPickerDialog"

        fun show(context: Context, onSelected: () -> Unit) {
            val dialog = IconPackPickerDialog()
            dialog.onSelected = onSelected
            (context as? androidx.fragment.app.FragmentActivity)?.let {
                dialog.show(it.supportFragmentManager, TAG)
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val dialog = AppCompatDialog(ctx, R.style.SidePanel_CenteredModalWindow)
        dialog.configureCenteredWindow()
        dialog.setCanceledOnTouchOutside(true)
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density
        panelPrefs = PanelPreferences(ctx)
        iconPackManager = IconPackManager(ctx)

        val colorOnSurface = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
        val badgeBg = ContextCompat.getColor(ctx, R.color.badge_appearance_bg)
        val badgeFg = ContextCompat.getColor(ctx, R.color.badge_appearance_fg)

        val (overlay, _, bodyHost) = ctx.createCenteredModalCard(
            title = getString(R.string.icon_pack),
            subtitle = panelPrefs.iconPackLabel,
            headerIconRes = R.drawable.ic_section_appearance,
            iconBgColor = badgeBg,
            iconTintColor = badgeFg,
            onClose = { dismiss() }
        )

        val searchContainer = TextInputLayout(
            ctx,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
            boxBackgroundColor = ctx.resolveModalPalette().wellBg
            setBoxCornerRadii(14 * density, 14 * density, 14 * density, 14 * density)
            hint = getString(R.string.hint_search_apps)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * density).toInt() }
        }
        val etSearch = TextInputEditText(searchContainer.context).apply {
            setSingleLine()
            setTextColor(colorOnSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        searchContainer.addView(etSearch)
        bodyHost.addView(searchContainer)

        val allPacks = mutableListOf<IconPackInfo>()
        allPacks.add(IconPackInfo("none", getString(R.string.icon_pack_default), ctx.getDrawable(android.R.drawable.sym_def_app_icon)!!))
        allPacks.addAll(iconPackManager.getInstalledIconPacks())

        val listHeight = if (allPacks.size <= 4) {
            LinearLayout.LayoutParams.WRAP_CONTENT
        } else {
            (resources.displayMetrics.heightPixels * 0.44f).toInt()
        }
        val rv = RecyclerView(ctx).apply {
            id = View.generateViewId()
            layoutManager = LinearLayoutManager(ctx)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                listHeight
            )
        }

        val adapter = PackAdapter(allPacks) { item ->
            panelPrefs.selectedIconPack = item.packageName
            panelPrefs.iconPackLabel = item.label

            val intent = Intent(ctx, FloatingPanelService::class.java).apply {
                action = FloatingPanelService.ACTION_REFRESH
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
            onSelected?.invoke()
            dismiss()
        }
        rv.adapter = adapter
        bodyHost.addView(rv)

        etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                adapter.filter(s.toString())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        return overlay
    }

    inner class PackAdapter(
        private val allItems: List<IconPackInfo>,
        private val onSelect: (IconPackInfo) -> Unit
    ) : RecyclerView.Adapter<PackAdapter.VH>() {

        private var displayItems = allItems.toList()

        fun filter(query: String) {
            displayItems = if (query.isEmpty()) allItems
            else allItems.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
            notifyDataSetChanged()
        }

        inner class VH(
            val card: MaterialCardView,
            val row: LinearLayout,
            val icon: ImageView,
            val name: TextView,
            val pkg: TextView,
            val checkBadge: FrameLayout
        ) : RecyclerView.ViewHolder(card)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val density = ctx.resources.displayMetrics.density
            val colorOnPrimary = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnPrimary)
            val colorOnSurface = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
            val colorOnSurfaceVariant = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)
            val colorPrimary = ctx.resolveM3Color(com.google.android.material.R.attr.colorPrimary)

            val card = MaterialCardView(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (2 * density).toInt() }
                radius = 14 * density
                cardElevation = 0f
                strokeWidth = 0
                setContentPadding(0, 0, 0, 0)
            }

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
            }

            val iconView = ImageView(ctx).apply {
                val size = (38 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = (12 * density).toInt() }
            }
            row.addView(iconView)

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvName = TextView(ctx).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(colorOnSurface)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            }
            val tvPkg = TextView(ctx).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(colorOnSurfaceVariant)
            }
            textCol.addView(tvName)
            textCol.addView(tvPkg)
            row.addView(textCol)

            val checkBadge = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams((22 * density).toInt(), (22 * density).toInt()).apply {
                    marginStart = (10 * density).toInt()
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colorPrimary)
                }
                addView(ImageView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams((14 * density).toInt(), (14 * density).toInt(), Gravity.CENTER)
                    setImageResource(R.drawable.ic_check)
                    imageTintList = ColorStateList.valueOf(colorOnPrimary)
                })
            }
            row.addView(checkBadge)
            card.addView(row)

            return VH(card, row, iconView, tvName, tvPkg, checkBadge)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ctx = holder.itemView.context
            val density = ctx.resources.displayMetrics.density
            val item = displayItems[position]
            val isSelected = item.packageName == panelPrefs.selectedIconPack

            val palette = ctx.resolveModalPalette()

            holder.icon.setImageDrawable(item.icon)
            holder.name.text = item.label
            holder.pkg.text = if (item.packageName == "none") getString(R.string.icon_pack_default_desc) else item.packageName
            holder.checkBadge.isVisible = isSelected

            holder.card.setCardBackgroundColor(if (isSelected) palette.selectedBg else Color.TRANSPARENT)
            holder.card.strokeWidth = if (isSelected) (1.5f * density).toInt().coerceAtLeast(1) else 0
            holder.card.strokeColor = palette.selectedStroke
            holder.row.background = null

            holder.card.setOnClickListener { onSelect(item) }
        }

        override fun getItemCount() = displayItems.size
    }
}
