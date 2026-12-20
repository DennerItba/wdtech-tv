package com.mytv.app.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.mytv.app.R
import com.mytv.app.model.VodItem

class OttPosterAdapter(
    private var items: List<VodItem>,
    private val onItemFocus: (VodItem) -> Unit,
    private val onItemClick: (VodItem) -> Unit,
    private val onNavigateUpToTabs: (() -> Unit)? = null,
    private val onNavigateLeftToCategories: (() -> Unit)? = null,
    private val spanCount: Int = 5
) : RecyclerView.Adapter<OttPosterAdapter.PosterViewHolder>() {

    class PosterViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imgCover: ImageView = view.findViewById(R.id.img_poster_cover)
        val txtTag: TextView = view.findViewById(R.id.txt_poster_tag)
        val txtRating: TextView = view.findViewById(R.id.txt_poster_rating)
        val txtTitle: TextView = view.findViewById(R.id.txt_poster_title)
        val viewFocusRing: View = view.findViewById(R.id.view_poster_focus_ring)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PosterViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_ott_poster_card, parent, false)
        return PosterViewHolder(view)
    }

    override fun onBindViewHolder(holder: PosterViewHolder, position: Int) {
        val item = items[position]

        holder.itemView.clipToOutline = true
        holder.txtTitle.text = item.name

        // Micro-badge discreto estilo Netflix
        holder.txtTag.text = when {
            item.isSeries -> "SÉRIE"
            item.name.contains("4K", ignoreCase = true) || item.categoryName.contains("4K", ignoreCase = true) -> "4K"
            else -> "HD"
        }
        holder.txtRating.text = item.getFormattedRating()

        if (!item.posterUrl.isNullOrEmpty()) {
            holder.imgCover.load(item.posterUrl) {
                crossfade(160)
                size(240, 360)
                placeholder(R.drawable.logo)
                error(R.drawable.logo)
            }
        } else {
            holder.imgCover.setImageResource(R.drawable.logo)
        }

        // Foco e Escala Suave D-Pad estilo Netflix / Apple TV+ (60fps)
        holder.itemView.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                holder.itemView.animate()
                    .scaleX(1.075f)
                    .scaleY(1.075f)
                    .translationZ(10f)
                    .setDuration(130)
                    .start()
                holder.viewFocusRing.visibility = View.VISIBLE
                onItemFocus(item)
            } else {
                holder.itemView.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .translationZ(0f)
                    .setDuration(120)
                    .start()
                holder.viewFocusRing.visibility = View.GONE
            }
        }

        holder.itemView.setOnClickListener {
            onItemClick(item)
        }

        holder.itemView.setOnKeyListener { _, keyCode, event ->
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP && pos < spanCount) {
                        onNavigateUpToTabs?.invoke()
                        return@setOnKeyListener true
                    }
                    if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT && pos % spanCount == 0) {
                        onNavigateLeftToCategories?.invoke()
                        return@setOnKeyListener true
                    }
                }
            }
            false
        }
    }

    override fun getItemCount(): Int = items.size

    fun updateItems(newItems: List<VodItem>) {
        this.items = newItems
        notifyDataSetChanged()
    }
}
