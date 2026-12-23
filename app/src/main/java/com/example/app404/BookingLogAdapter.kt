package com.example.app404

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.app404.databinding.ItemBookingLogBinding
import java.util.ArrayList
import java.util.List
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BookingLogAdapter : RecyclerView.Adapter<BookingLogAdapter.ViewHolder>() {

    private val items: MutableList<BookingLogEntity> = ArrayList()

    fun submitList(newItems: List<BookingLogEntity>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemBookingLogBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(private val binding: ItemBookingLogBinding) : RecyclerView.ViewHolder(binding.root) {
        private val timeFmt = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
        fun bind(entity: BookingLogEntity) {
            val fareStr = String.format(Locale.US, "%.1f", entity.fare)
            val pickStr = String.format(Locale.US, "%.1f", entity.pickupKm)
            val tripStr = String.format(Locale.US, "%.1f", entity.tripKm)

            binding.tvAppName.text = entity.appName
            val tsMs = if (entity.timestamp in 1..9_999_999_999L) entity.timestamp * 1000L else entity.timestamp
            binding.tvTimestamp.text = if (tsMs > 0L) timeFmt.format(Date(tsMs)) else "--:--:--"
            binding.tvFare.text = "₹$fareStr"
            binding.tvPickupKm.text = "Pickup: ${pickStr} km"
            binding.tvTripKm.text = "  |  Trip: ${tripStr} km"
            binding.tvDropPickup.text = if (entity.fullCardText.isNotBlank()) entity.fullCardText else entity.dropPickup

            val cleanStatus = when {
                entity.reason.contains("Monitor", ignoreCase = true) -> "WATCH"
                entity.reason.contains("Status: LOADING", ignoreCase = true) || entity.status.equals("LOADING", ignoreCase = true) -> "LOADING"
                entity.reason.contains("Status: MISS", ignoreCase = true) || entity.status.equals("MISS", ignoreCase = true) -> "MISS"
                entity.status.equals("ACCEPTED", ignoreCase = true) || entity.reason.contains("Status: ACCEPTED", ignoreCase = true) -> "ACCEPTED"
                else -> "DECLINED"
            }
            binding.tvStatus.text = cleanStatus
            binding.tvStatus.setTextColor(
                when {
                    entity.reason.contains("Monitor", ignoreCase = true) ->
                        android.graphics.Color.parseColor("#38BDF8")
                    entity.reason.contains("Status: LOADING", ignoreCase = true) || entity.status.equals("LOADING", ignoreCase = true) ->
                        android.graphics.Color.parseColor("#FACC15")
                    entity.status.equals("ACCEPTED", ignoreCase = true) || entity.reason.contains("Status: ACCEPTED", ignoreCase = true) ->
                        itemView.context.resources.getColor(R.color.green_accept, null)
                    else ->
                        itemView.context.resources.getColor(R.color.red_reject, null)
                }
            )
            binding.tvReason.maxLines = 8
            binding.tvReason.setSingleLine(false)
            binding.tvReason.text = entity.reason
                .replace(Regex("""(?m)^Status:\s*(ACCEPTED|MISS|DECLINED|LOADING|WATCH)\R?"""), "")
                .trim()
        }
    }
}
