package com.example.app404

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.app404.databinding.ItemBookingLogBinding
import java.util.ArrayList
import java.util.List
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
            binding.tvFare.text = "₹$fareStr"
            binding.tvPickupKm.text = "Pickup: ${pickStr} km"
            binding.tvTripKm.text = "  |  Trip: ${tripStr} km"
            val fullCard = try { entity.fullCardText } catch (_: Throwable) { "" }
            binding.tvDropPickup.text = if (fullCard.isNotBlank()) fullCard else entity.dropPickup

            val cleanStatus = when {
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
            binding.tvReason.text = entity.reason
        }
    }
}
