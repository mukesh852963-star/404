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
        fun bind(entity: BookingLogEntity) {
            val fareStr = String.format(Locale.US, "%.1f", entity.fare)
            val pickStr = String.format(Locale.US, "%.1f", entity.pickupKm)
            val tripStr = String.format(Locale.US, "%.1f", entity.tripKm)

            binding.tvAppName.text = entity.appName
              val (appColor, appIconRes) = when (entity.appName.lowercase(Locale.US)) {
                  "rapido" -> Pair(android.graphics.Color.parseColor("#FACC15"), android.R.drawable.ic_menu_directions)
                  "uber" -> Pair(android.graphics.Color.parseColor("#E5E7EB"), android.R.drawable.ic_menu_mylocation)
                  "ola" -> Pair(android.graphics.Color.parseColor("#84CC16"), android.R.drawable.ic_menu_compass)
                  else -> Pair(android.graphics.Color.parseColor("#38BDF8"), android.R.drawable.ic_menu_info_details)
              }
              binding.tvAppName.setTextColor(appColor)
              binding.ivAppIcon.setImageResource(appIconRes)
              binding.ivAppIcon.setColorFilter(appColor)
            binding.tvFare.text = "₹$fareStr"
            binding.tvPickupKm.text = "Pickup: ${pickStr} km"
            binding.tvTripKm.text = "  |  Trip: ${tripStr} km"
            binding.tvDropPickup.text = if (entity.fullCardText.isNotBlank()) entity.fullCardText else entity.dropPickup

            val cleanStatus = when {
                entity.reason.equals("On Trip", ignoreCase = true) -> "ON TRIP  "
                  entity.reason.contains("Monitor", ignoreCase = true) -> "WATCH  "
                entity.status.equals("ACCEPTED", ignoreCase = true) -> "ACCEPTED  "
                else -> "DECLINED  "
            }
            binding.tvStatus.text = cleanStatus
            binding.tvStatus.setTextColor(
                when {
                    entity.status.equals("ACCEPTED", ignoreCase = true) ->
                        itemView.context.resources.getColor(R.color.green_accept, null)
                    entity.reason.contains("Monitor", ignoreCase = true) ->
                        android.graphics.Color.parseColor("#38BDF8")
                    else ->
                        itemView.context.resources.getColor(R.color.red_reject, null)
                }
            )
            val tsMs = if (entity.timestamp < 10_000_000_000L) entity.timestamp * 1000L else entity.timestamp
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(tsMs))
            binding.tvReason.text = entity.reason
            runCatching { binding.tvTimestamp.text = timeStr }
        }
    }
}
