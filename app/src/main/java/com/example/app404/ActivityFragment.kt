package com.example.app404

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.app404.databinding.FragmentActivityBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ActivityFragment : Fragment() {

    private lateinit var binding: FragmentActivityBinding
    private lateinit var adapter: BookingLogAdapter
    private var currentTime: String = "today"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentActivityBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        try {
        try {

        adapter = BookingLogAdapter()
        binding.rvBookings.layoutManager = LinearLayoutManager(requireContext())
        binding.rvBookings.adapter = adapter

        binding.rbRides.setOnClickListener { loadBookings() }
        binding.rbEarnings.setOnClickListener { loadBookings() }

        binding.btnToday.setOnClickListener {
            currentTime = "today"
            loadBookings()
            binding.btnToday.setBackgroundResource(R.drawable.button_default_state)
            binding.btnYesterday.setBackgroundResource(R.drawable.button_default_state)
            binding.btn7days.setBackgroundResource(R.drawable.button_default_state)
        }

        binding.btnYesterday.setOnClickListener {
            currentTime = "yesterday"
            loadBookings()
            binding.btnToday.setBackgroundResource(R.drawable.button_default_state)
            binding.btnYesterday.setBackgroundResource(R.drawable.button_pressed_state)
            binding.btn7days.setBackgroundResource(R.drawable.button_default_state)
        }

        binding.btn7days.setOnClickListener {
            currentTime = "7days"
            loadBookings()
            binding.btnToday.setBackgroundResource(R.drawable.button_default_state)
            binding.btnYesterday.setBackgroundResource(R.drawable.button_default_state)
            binding.btn7days.setBackgroundResource(R.drawable.button_pressed_state)
        }

        loadBookings()
        } catch (e: Exception) {
            android.widget.Toast.makeText(requireContext(), "Activity error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun loadBookings() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                try {
                val dao = AppDatabase.getInstance(requireContext()).bookingDao()
            val all = dao.getTodayFlow(System.currentTimeMillis() - 86400000).first()
            adapter.submitList(ArrayList(all))
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadBookings()
        } catch (e: Exception) {
            android.widget.Toast.makeText(requireContext(), "Activity error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        fun newInstance(): ActivityFragment = ActivityFragment()
    }
}
