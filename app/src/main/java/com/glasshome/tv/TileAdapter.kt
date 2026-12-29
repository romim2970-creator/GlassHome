package com.glasshome.tv

import android.graphics.Outline
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class TileAdapter(
    private val onFocused: (TvAppItem) -> Unit,
    private val onLaunch: (TvAppItem, View) -> Unit,
    private val onLongPress: (TvAppItem) -> Unit
) : RecyclerView.Adapter<TileAdapter.TileVH>() {

    private val items = mutableListOf<TvAppItem>()
    private val handler = Handler(Looper.getMainLooper())

    fun submit(newItems: List<TvAppItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TileVH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_app_tile, parent, false)
        return TileVH(v)
    }

    override fun onBindViewHolder(holder: TileVH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class TileVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val roundedRoot: RoundedTileLayout? = itemView as? RoundedTileLayout
        private val banner: ImageView = itemView.findViewById(R.id.tileBanner)
        private val icon: ImageView = itemView.findViewById(R.id.tileIcon)
        private val title: TextView = itemView.findViewById(R.id.tileTitle)
        private val favMark: TextView = itemView.findViewById(R.id.tileFavMark)

        private var longPressTriggered = false
        private var holdRunnable: Runnable? = null

        init {
            // Smooth rounded corners on mobile/sideloaded app icons so there is no sharp square-in-round look
            val iconRadiusPx = itemView.resources.displayMetrics.density * 11f
            icon.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width, view.height, iconRadiusPx)
                    }
                }
            }
            icon.clipToOutline = true
        }

        private fun cancelHold() {
            holdRunnable?.let { handler.removeCallbacks(it) }
            holdRunnable = null
        }

        fun bind(item: TvAppItem) {
            title.text = item.label
            favMark.visibility = if (item.isFavorite) View.VISIBLE else View.GONE
            roundedRoot?.setTileFocused(itemView.hasFocus())

            if (item.banner != null) {
                // Pure clean full-bleed banner artwork: no black bar, no duplicate text over logo
                banner.setImageDrawable(item.banner)
                banner.visibility = View.VISIBLE
                icon.visibility = View.GONE
                title.visibility = View.GONE
            } else {
                // Clean curved icon tile for sideloaded mobile apps
                banner.visibility = View.GONE
                icon.visibility = View.VISIBLE
                icon.setImageDrawable(item.icon)
                title.visibility = View.VISIBLE
            }

            itemView.setOnFocusChangeListener { v, hasFocus ->
                if (!hasFocus) cancelHold()
                roundedRoot?.setTileFocused(hasFocus)
                val scale = if (hasFocus) 1.07f else 1.0f
                val duration = if (Prefs.isLiteMode) 0L else 120L
                v.animate().scaleX(scale).scaleY(scale).setDuration(duration).start()
                v.elevation = if (hasFocus) 12f else 2f
                if (hasFocus) onFocused(item)
            }

            itemView.setOnClickListener {
                onLaunch(item, it)
            }

            itemView.setOnLongClickListener {
                onLongPress(item)
                true
            }

            // Works reliably even on Singer ATBR1 remotes that skip repeatCount / isLongPress
            itemView.setOnKeyListener { _, keyCode, event ->
                val isOk = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                if (!isOk) return@setOnKeyListener false

                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (event.repeatCount == 0) {
                            longPressTriggered = false
                            cancelHold()
                            holdRunnable = Runnable {
                                longPressTriggered = true
                                onLongPress(item)
                            }
                            handler.postDelayed(holdRunnable!!, 550L)
                        } else if ((event.isLongPress || event.repeatCount >= 4) && !longPressTriggered) {
                            cancelHold()
                            longPressTriggered = true
                            onLongPress(item)
                            return@setOnKeyListener true
                        }
                    }
                    KeyEvent.ACTION_UP -> {
                        cancelHold()
                        if (longPressTriggered) {
                            longPressTriggered = false
                            return@setOnKeyListener true
                        }
                    }
                }
                false
            }
        }
    }
}
