package com.example.app404

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.app404.databinding.ItemBookingLogBinding
import java.util.ArrayList
import java.util.List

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
            binding.tvAppName.text = entity.appName
            binding.tvFare.text = "₹${entity.fare}"
            binding.tvPickupKm.text = "${entity.pickupKm} km"
            binding.tvTripKm.text = "${entity.tripKm} km"
            binding.tvDropPickup.text = entity.dropPickup
            binding.tvStatus.text = entity.status
            binding.tvStatus.setTextColor(
                if (entity.status == "ACCEPTED") {
                    itemView.context.resources.getColor(R.color.green_accept, null)
                } else {
                    itemView.context.resources.getColor(R.color.red_reject, null)
                }
            )
            binding.tvReason.text = entity.reason
        }
    }
}