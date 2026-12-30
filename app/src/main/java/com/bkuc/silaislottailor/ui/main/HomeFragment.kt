package com.bkuc.silaislottailor.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentHomeBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeFragment : Fragment() {
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = checkNotNull(_binding)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val setup = SetupBackupStore.savedSetup(requireContext())
        binding.shopName.text = setup?.optString("shopName")?.takeIf { it.isNotBlank() }
            ?: getString(R.string.default_shop_name)
        binding.currentDate.text =
            SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(Date())

        val capacityMinutes = (setup?.optInt("dailyCapacityMinutes", 480) ?: 480).coerceAtLeast(0)
        val capacityHours = (capacityMinutes + 59) / 60
        val bookedHours = minOf(5, capacityHours)
        val availableHours = (capacityHours - bookedHours).coerceAtLeast(0)
        val progressMax = capacityHours.coerceAtLeast(1)
        binding.totalCapacityValue.text =
            getString(R.string.total_hours_value, formatCapacity(capacityMinutes))
        binding.bookedTimeValue.text = getString(R.string.dashboard_hours_value, bookedHours)
        binding.availableTimeValue.text = getString(R.string.dashboard_hours_value, availableHours)
        binding.capacityProgress.max = progressMax
        binding.capacityProgress.progress = bookedHours.coerceAtMost(progressMax)
        binding.capacityProgress.contentDescription = getString(
            R.string.capacity_progress_description,
            bookedHours,
            capacityHours
        )

        binding.homeSettingsButton.setOnClickListener { openTab(MainTab.MORE) }
        binding.viewAllDeliveries.setOnClickListener { openTab(MainTab.ORDERS) }
        binding.addOrderAction.setOnClickListener { openTab(MainTab.ORDERS) }
        binding.addCustomerAction.setOnClickListener { (activity as? MainActivity)?.showAddCustomer() }
        binding.measurementsAction.setOnClickListener { openTab(MainTab.CUSTOMERS) }
        binding.addPaymentAction.setOnClickListener { openTab(MainTab.MORE) }
    }

    private fun formatCapacity(minutes: Int): String {
        val hours = minutes / 60
        val remainingMinutes = minutes % 60
        return if (remainingMinutes == 0) {
            getString(R.string.dashboard_hours_value, hours)
        } else {
            getString(R.string.dashboard_hours_minutes_value, hours, remainingMinutes)
        }
    }

    private fun openTab(tab: MainTab) {
        (activity as? MainActivity)?.showTab(tab)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
