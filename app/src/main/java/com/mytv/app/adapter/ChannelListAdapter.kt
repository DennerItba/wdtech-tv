package com.mytv.app.adapter

import android.graphics.Color
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.mytv.app.R
import com.mytv.app.model.Channel

class ChannelListAdapter(
    private var channels: List<Channel>,
    private val onChannelSelected: (Channel) -> Unit,
    private val onChannelClicked: (Channel) -> Unit,
    private val onNavigateToCategories: () -> Unit,
    private val onNavigateToPlayer: () -> Unit,
    private val onNavigateUpToTabs: (() -> Unit)? = null
) : RecyclerView.Adapter<ChannelListAdapter.ChannelViewHolder>() {

    private var selectedIndex = 0
    private var lastSelectedHolder: ChannelViewHolder? = null

    class ChannelViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imgLogo: ImageView = view.findViewById(R.id.img_row_logo)
        val txtNumber: TextView = view.findViewById(R.id.txt_row_number)
        val txtTitle: TextView = view.findViewById(R.id.txt_row_title)
        val txtEpg: TextView = view.findViewById(R.id.txt_row_epg)
        val txtBadge: TextView = view.findViewById(R.id.txt_row_badge)
        val txtPlayback: TextView = view.findViewById(R.id.txt_row_playback)
        val pbProgress: android.widget.ProgressBar = view.findViewById(R.id.pb_row_progress)
        val imgFavorite: ImageView? = view.findViewById(R.id.btn_row_favorite)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChannelViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_channel_list_row, parent, false)
        return ChannelViewHolder(view)
    }

    private fun clearPreviousSelection(except: ChannelViewHolder?) {
        val prev = lastSelectedHolder
        if (prev != null && prev !== except) {
            prev.itemView.isSelected = false
            prev.itemView.scaleX = 1f
            prev.itemView.scaleY = 1f
            prev.itemView.elevation = 0f
            prev.txtTitle.setTextColor(Color.parseColor("#E6EDF8"))
            prev.txtNumber.setTextColor(Color.parseColor("#64748B"))
        }
    }

    override fun onBindViewHolder(holder: ChannelViewHolder, position: Int) {
        val channel = channels[position]

        val num = channel.number.toIntOrNull() ?: (position + 1)
        holder.txtNumber.text = String.format("%03d", num)
        holder.txtTitle.text = channel.title
        holder.txtBadge.text = channel.quality
        holder.txtPlayback.visibility = if (channel.hasPlayback) View.VISIBLE else View.GONE

        val isFav = com.mytv.app.data.UserLibraryRepository.isFavoriteChannel(holder.itemView.context, channel.id)
        holder.imgFavorite?.visibility = if (isFav) View.VISIBLE else View.GONE

        if (channel.progressPercent > 0) {
            holder.pbProgress.visibility = View.VISIBLE
            holder.pbProgress.progress = channel.progressPercent
        } else {
            holder.pbProgress.visibility = View.GONE
        }

        var epg = channel.currentProgram
        if (epg == null) {
            val (cur, next, third) = com.mytv.app.data.EpgRepository.getProgramsForChannel(channel)
            channel.currentProgram = cur
            channel.nextProgram = next
            channel.thirdProgram = third
            epg = cur
        }
        holder.txtEpg.text = "▶ ${epg.title} • ${epg.startTime}"

        if (!channel.logoUrl.isNullOrEmpty()) {
            holder.imgLogo.load(channel.logoUrl) {
                size(96, 72)
                crossfade(false)
                placeholder(R.drawable.logo)
                error(R.drawable.logo)
            }
        } else {
            holder.imgLogo.setImageResource(R.drawable.logo)
        }

        val isCurrentSelected = (position == selectedIndex)
        holder.itemView.isSelected = isCurrentSelected
        if (isCurrentSelected) {
            lastSelectedHolder = holder
        }

        if (holder.itemView.isFocused) {
            holder.txtTitle.setTextColor(Color.WHITE)
            holder.txtNumber.setTextColor(Color.parseColor("#00E5FF"))
            holder.itemView.scaleX = 1.03f
            holder.itemView.scaleY = 1.03f
            holder.itemView.elevation = 8f
        } else {
            holder.itemView.scaleX = 1.0f
            holder.itemView.scaleY = 1.0f
            holder.itemView.elevation = 0f
            if (isCurrentSelected) {
                holder.txtTitle.setTextColor(Color.parseColor("#00E5FF"))
                holder.txtNumber.setTextColor(Color.parseColor("#00E5FF"))
            } else {
                holder.txtTitle.setTextColor(Color.parseColor("#E6EDF8"))
                holder.txtNumber.setTextColor(Color.parseColor("#64748B"))
            }
        }

        // Foco limpo sem rastro azul: limpa imediatamente o canal anterior ao navegar
        holder.itemView.setOnFocusChangeListener { view, hasFocus ->
            val pos = holder.bindingAdapterPosition
            if (hasFocus) {
                clearPreviousSelection(holder)
                lastSelectedHolder = holder
                holder.txtTitle.setTextColor(Color.WHITE)
                holder.txtNumber.setTextColor(Color.parseColor("#00E5FF"))
                view.isSelected = true
                view.animate().scaleX(1.03f).scaleY(1.03f).setDuration(110).start()
                view.elevation = 8f
                if (pos != RecyclerView.NO_POSITION && pos < channels.size) {
                    selectedIndex = pos
                    onChannelSelected(channels[pos])
                }
            } else {
                view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(110).start()
                view.elevation = 0f
                val stillActive = (holder === lastSelectedHolder && pos == selectedIndex)
                view.isSelected = stillActive
                holder.txtTitle.setTextColor(if (stillActive) Color.parseColor("#00E5FF") else Color.parseColor("#E6EDF8"))
                holder.txtNumber.setTextColor(if (stillActive) Color.parseColor("#00E5FF") else Color.parseColor("#64748B"))
            }
        }

        // Navegação D-Pad precisa: transições fluidas e estáveis
        holder.itemView.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < channels.size) {
                    when (keyCode) {
                        // Seta para Esquerda: volta diretamente para as Categorias
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            onNavigateToCategories()
                            return@setOnKeyListener true
                        }
                        // Seta para Direita: move foco para a área do Player / Tela Cheia
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            onNavigateToPlayer()
                            return@setOnKeyListener true
                        }
                        // Seta para Cima no primeiro canal: sobe para as abas superiores
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (pos == 0) {
                                onNavigateUpToTabs?.invoke()
                                return@setOnKeyListener true
                            }
                        }
                        // Seta para Baixo no último canal: NÃO deixa escapar para fora
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (pos == channels.size - 1) {
                                return@setOnKeyListener true
                            }
                        }
                        // Clicar OK: abre em Tela Cheia
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            onChannelClicked(channels[pos])
                            return@setOnKeyListener true
                        }
                    }
                }
            }
            false
        }

        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION && pos < channels.size) {
                onChannelClicked(channels[pos])
            }
        }
    }

    override fun getItemCount(): Int = channels.size

    fun getSelectedPosition(): Int = selectedIndex

    fun getChannels(): List<Channel> = channels

    fun updateChannels(newChannels: List<Channel>) {
        this.channels = newChannels
        this.selectedIndex = 0
        notifyDataSetChanged()
    }
}
