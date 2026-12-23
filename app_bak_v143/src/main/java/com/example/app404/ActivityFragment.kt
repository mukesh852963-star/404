package com.example.app404

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.app404.databinding.FragmentActivityBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Calendar

class ActivityFragment : Fragment() {

    private var _binding: FragmentActivityBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: BookingLogAdapter
    private var selectedDayOffset = 0
    private var collectJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentActivityBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        try {
            adapter = BookingLogAdapter()
            binding.rvBookings.layoutManager = LinearLayoutManager(requireContext())
            binding.rvBookings.adapter = adapter
            binding.rvBookings.visibility = View.VISIBLE

            binding.btnToday.setOnClickListener {
                selectedDayOffset = 0
                loadBookings()
            }
            binding.btnYesterday.setOnClickListener {
                selectedDayOffset = -1
                loadBookings()
            }
            binding.btn7days.setOnClickListener {
                selectedDayOffset = -7
                loadBookings()
            }
            binding.radioFilter.setOnCheckedChangeListener { _, _ ->
                loadBookings()
            }

            loadBookings()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Activity error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun getStartTimeMillis(offsetDays: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (offsetDays != 0) {
            cal.add(Calendar.DAY_OF_YEAR, offsetDays)
        }
        return cal.timeInMillis
    }

    private fun loadBookings() {
        collectJob?.cancel()
        collectJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val dao = AppDatabase.getInstance(requireContext()).bookingDao()
                dao.getAllFlow().collectLatest { allLogs ->
                    if (_binding == null) return@collectLatest
                    val cutoffMs = getStartTimeMillis(selectedDayOffset)
                    val dateFiltered = allLogs.filter { log ->
                        val tsMs = if (log.timestamp < 10_000_000_000L) log.timestamp * 1000L else log.timestamp
                        tsMs >= cutoffMs
                    }
                    val finalList = if (binding.rbRides.isChecked) {
                        dateFiltered
                    } else {
                        dateFiltered.filter { it.status == "ACCEPTED" }
                    }
                    binding.rvBookings.visibility = View.VISIBLE
                    @Suppress("UNCHECKED_CAST")
                    adapter.submitList(finalList.toMutableList() as java.util.List<BookingLogEntity>)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        collectJob?.cancel()
        _binding = null
    }

    companion object {
        fun newInstance(): ActivityFragment = ActivityFragment()
    }
}
