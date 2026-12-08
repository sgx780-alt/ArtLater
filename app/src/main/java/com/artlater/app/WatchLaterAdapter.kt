package com.artlater.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WatchLaterAdapter(
    private val scope: CoroutineScope,
    private val onItemClick: (WatchLaterItem) -> Unit,
    private val onCopyClick: (WatchLaterItem) -> Unit
) : RecyclerView.Adapter<WatchLaterAdapter.ItemViewHolder>() {

    private var items: List<WatchLaterItem> = emptyList()
    private val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    fun submitList(newItems: List<WatchLaterItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_watch_later, parent, false)
        return ItemViewHolder(view)
    }

    override fun onBindViewHolder(holder: ItemViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ItemViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivThumb: ImageView = itemView.findViewById(R.id.ivThumb)
        private val tvMissingHint: TextView = itemView.findViewById(R.id.tvMissingHint)
        private val tvStatusBadge: TextView = itemView.findViewById(R.id.tvStatusBadge)
        private val tvWorkId: TextView = itemView.findViewById(R.id.tvWorkId)
        private val tvTime: TextView = itemView.findViewById(R.id.tvTime)
        private val btnQuickCopy: ImageView = itemView.findViewById(R.id.btnQuickCopy)
        private var loadJob: Job? = null

        fun bind(item: WatchLaterItem) {
            tvWorkId.text = item.workId
            tvTime.text = dateFormat.format(Date(item.createdAt))

            if (item.isViewed) {
                tvStatusBadge.text = "已看"
                tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_viewed)
            } else {
                tvStatusBadge.text = "待评鉴"
                tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_unviewed)
            }

            itemView.setOnClickListener { onItemClick(item) }
            btnQuickCopy.setOnClickListener { onCopyClick(item) }

            loadJob?.cancel()
            ivThumb.tag = item.imageUri
            tvMissingHint.visibility = View.GONE

            val cached = ImageLoader.getCachedThumbnail(item.imageUri)
            if (cached != null) {
                ivThumb.setImageBitmap(cached)
            } else {
                ivThumb.setImageBitmap(null)
                loadJob = scope.launch {
                    val bitmap = ImageLoader.loadThumbnail(itemView.context, item.imageUri)
                    if (ivThumb.tag == item.imageUri) {
                        if (bitmap != null) {
                            ivThumb.setImageBitmap(bitmap)
                            tvMissingHint.visibility = View.GONE
                        } else {
                            ivThumb.setImageBitmap(null)
                            tvMissingHint.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }
    }
}
