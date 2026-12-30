package com.bkuc.silaislottailor.ui.setupscreen.fragment

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.SilaiSlotApplication
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentSetupCompleteBinding
import java.text.SimpleDateFormat
import java.util.Locale

class SetupCompleteFragment : Fragment() {
    private var _binding: FragmentSetupCompleteBinding? = null
    private val binding get() = checkNotNull(_binding)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSetupCompleteBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bindSummary()
        binding.backButton.setOnClickListener { returnToWorkingHours() }
        binding.reviewSettingsButton.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(R.id.setup_container, ShopSetupFragment())
                .addToBackStack("review_shop_settings")
                .commit()
        }
        binding.dashboardButton.setOnClickListener {
            SetupBackupStore.completeSetup(requireContext())
            (requireActivity().application as? SilaiSlotApplication)?.requestLegacyDataMigration()
            startActivity(Intent(requireContext(), MainActivity::class.java))
            requireActivity().finish()
        }
    }

    private fun bindSummary() {
        val setup = SetupBackupStore.savedSetup(requireContext())
        binding.shopNameValue.text = setup?.optString("shopName").orEmpty()
        binding.ownerNameValue.text = setup?.optString("ownerName").orEmpty()

        val opening = setup?.optString("openingTime")?.takeIf(String::isNotBlank) ?: "09:00"
        val closing = setup?.optString("closingTime")?.takeIf(String::isNotBlank) ?: "18:00"
        binding.workingHoursValue.text = "${displayTime(opening)} – ${displayTime(closing)}"

        val dailyCapacity = (setup?.optInt("dailyCapacityMinutes", 480) ?: 480).coerceAtLeast(0)
        binding.dailyCapacityValue.text = formatDuration(dailyCapacity)
        binding.weeklyCapacityValue.text = formatDuration((setup?.optInt("weeklyCapacityMinutes", dailyCapacity * 6) ?: dailyCapacity * 6).coerceAtLeast(0))

        val dayNames = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")
        val selectedDays = setup?.optJSONArray("workingDayNames")?.let { array ->
            (0 until array.length()).map { array.optString(it) }.toSet()
        } ?: dayNames.dropLast(1).toSet()
        val holidayNames = dayNames.filterNot { it in selectedDays }.map { day ->
            val resource = when (day) {
                "MONDAY" -> R.string.day_monday
                "TUESDAY" -> R.string.day_tuesday
                "WEDNESDAY" -> R.string.day_wednesday
                "THURSDAY" -> R.string.day_thursday
                "FRIDAY" -> R.string.day_friday
                "SATURDAY" -> R.string.day_saturday
                else -> R.string.day_sunday
            }
            getString(resource)
        }
        binding.weeklyHolidayValue.text = holidayNames.takeIf { it.isNotEmpty() }?.joinToString(", ")
            ?: getString(R.string.no_weekly_holiday_badge)

        binding.currencyValue.text = setup?.optString("currencyCode")?.ifBlank { "PKR" } ?: "PKR"
        binding.measurementUnitValue.text = when (setup?.optString("measurementUnit")) {
            "centimeters" -> getString(R.string.centimeters_unit)
            else -> getString(R.string.inches_unit)
        }
    }

    private fun returnToWorkingHours() {
        if (parentFragmentManager.backStackEntryCount > 0) {
            parentFragmentManager.popBackStack()
        } else {
            parentFragmentManager.beginTransaction()
                .replace(R.id.setup_container, WorkingHoursFragment())
                .commit()
        }
    }

    private fun displayTime(value: String): String = runCatching {
        val source = SimpleDateFormat("HH:mm", Locale.ROOT).parse(value) ?: return value
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(source)
    }.getOrDefault(value)

    private fun formatDuration(minutes: Int): String = when {
        minutes >= 60 && minutes % 60 == 0 -> getString(R.string.hours_value, minutes / 60)
        minutes >= 60 -> getString(R.string.hours_minutes_value, minutes / 60, minutes % 60)
        else -> getString(R.string.minutes_value, minutes)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
