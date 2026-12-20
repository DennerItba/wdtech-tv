package com.mytv.app.adapter

import android.graphics.Color
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mytv.app.R
import com.mytv.app.model.ChannelCategory

class CategorySidebarAdapter(
    private var categories: List<ChannelCategory>,
    private val onCategoryFocused: (ChannelCategory) -> Unit,
    private val onCategoryClicked: (ChannelCategory) -> Unit,
    private val onNavigateRightToContent: (() -> Unit)? = null,
    private val onNavigateUpToTabs: (() -> Unit)? = null
) : RecyclerView.Adapter<CategorySidebarAdapter.CategoryViewHolder>() {

    private var selectedIndex = 0
    private var lastSelectedHolder: CategoryViewHolder? = null

    class CategoryViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val viewIndicator: View = view.findViewById(R.id.view_indicator)
        val imgIcon: ImageView = view.findViewById(R.id.img_category_icon)
        val txtName: TextView = view.findViewById(R.id.txt_category_name)
        val txtCount: TextView = view.findViewById(R.id.txt_category_count)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CategoryViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_sidebar_category, parent, false)
        return CategoryViewHolder(view)
    }

    private fun clearPreviousSelection(except: CategoryViewHolder?) {
        val prev = lastSelectedHolder
        if (prev != null && prev !== except) {
            prev.itemView.isSelected = false
            prev.itemView.scaleX = 1f
            prev.itemView.scaleY = 1f
            prev.viewIndicator.visibility = View.INVISIBLE
            prev.txtName.setTextColor(Color.parseColor("#CBD5E1"))
        }
    }

    override fun onBindViewHolder(holder: CategoryViewHolder, position: Int) {
        val cat = categories[position]
        holder.txtName.text = if (cat.isLocked) "🔒 " + cat.name else cat.name
        holder.imgIcon.setImageResource(if (cat.iconRes != 0) cat.iconRes else R.drawable.outline_live_tv_24)

        if (cat.id == "cat_settings" || cat.id == "cat_ajustes") {
            holder.txtCount.visibility = View.GONE
            holder.imgIcon.setColorFilter(Color.parseColor("#00E5FF"))
        } else if (cat.channels.isEmpty()) {
            holder.txtCount.visibility = View.GONE
            holder.imgIcon.clearColorFilter()
        } else {
            holder.txtCount.visibility = View.VISIBLE
            holder.txtCount.text = cat.channels.size.toString()
            holder.txtCount.setTextColor(Color.parseColor("#7DD3FC"))
            holder.imgIcon.clearColorFilter()
        }

        val isCurrentSelected = (position == selectedIndex)
        holder.itemView.isSelected = isCurrentSelected
        holder.itemView.scaleX = 1f
        holder.itemView.scaleY = 1f
        if (isCurrentSelected) {
            lastSelectedHolder = holder
        }

        if (holder.itemView.isFocused) {
            holder.txtName.setTextColor(Color.WHITE)
            holder.viewIndicator.visibility = View.VISIBLE
        } else if (isCurrentSelected) {
            holder.txtName.setTextColor(Color.parseColor("#00E5FF"))
            holder.viewIndicator.visibility = View.VISIBLE
        } else {
            holder.txtName.setTextColor(Color.parseColor("#CBD5E1"))
            holder.viewIndicator.visibility = View.INVISIBLE
        }

        // Foco limpo sem rastro azul: limpa imediatamente o item anterior ao mover na grade
        holder.itemView.setOnFocusChangeListener { view, hasFocus ->
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION && pos < categories.size) {
                if (hasFocus) {
                    clearPreviousSelection(holder)
                    selectedIndex = pos
                    lastSelectedHolder = holder
                    view.isSelected = true
                    holder.viewIndicator.visibility = View.VISIBLE
                    holder.txtName.setTextColor(Color.WHITE)
                    view.animate().scaleX(1.025f).scaleY(1.025f).setDuration(110).start()
                    onCategoryFocused(categories[pos])
                } else {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                    val stillActive = (holder === lastSelectedHolder && pos == selectedIndex)
                    view.isSelected = stillActive
                    holder.viewIndicator.visibility = if (stillActive) View.VISIBLE else View.INVISIBLE
                    holder.txtName.setTextColor(if (stillActive) Color.parseColor("#00E5FF") else Color.parseColor("#CBD5E1"))
                }
            }
        }

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION && pos < categories.size) {
                clearPreviousSelection(holder)
                selectedIndex = pos
                lastSelectedHolder = holder
                holder.itemView.isSelected = true
                holder.viewIndicator.visibility = View.VISIBLE
                onCategoryClicked(categories[pos])
            }
        }

        holder.itemView.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < categories.size) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            selectedIndex = pos
                            onCategoryClicked(categories[pos])
                            onNavigateRightToContent?.invoke()
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            selectedIndex = pos
                            onCategoryClicked(categories[pos])
                            onNavigateRightToContent?.invoke()
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (pos == 0) {
                                onNavigateUpToTabs?.invoke()
                                return@setOnKeyListener true
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (pos == categories.size - 1) {
                                return@setOnKeyListener true
                            }
                        }
                    }
                }
            }
            false
        }
    }

    override fun getItemCount(): Int = categories.size

    fun updateCategories(newCategories: List<ChannelCategory>) {
        this.categories = newCategories
        if (selectedIndex >= newCategories.size) {
            selectedIndex = 0
        }
        notifyDataSetChanged()
    }

    fun getSelectedPosition(): Int = selectedIndex

    fun setSelectedCategory(category: ChannelCategory) {
        val index = categories.indexOfFirst { it.id == category.id }
        if (index != -1) {
            selectedIndex = index
            notifyDataSetChanged()
        }
    }
}
