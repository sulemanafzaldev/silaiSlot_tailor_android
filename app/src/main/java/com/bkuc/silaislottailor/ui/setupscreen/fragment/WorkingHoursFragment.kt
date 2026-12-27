package com.bkuc.silaislottailor.ui.setupscreen.fragment

import android.app.TimePickerDialog
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentWorkingHoursBinding
import com.intuit.sdp.R as SdpR
import com.intuit.ssp.R as SspR
import java.text.SimpleDateFormat
import java.util.Locale

class WorkingHoursFragment : Fragment() {
    private var _binding: FragmentWorkingHoursBinding? = null
    private val binding get() = checkNotNull(_binding)

    private var openingTime = DEFAULT_OPENING_TIME
    private var closingTime = DEFAULT_CLOSING_TIME
    private var breakMinutes = DEFAULT_BREAK_MINUTES
    private val workingDays = linkedSetOf<String>()
    private val customHours = linkedMapOf<String, Pair<String, String>>()

    private val days = listOf(
        DayOption("MONDAY", R.string.day_monday),
        DayOption("TUESDAY", R.string.day_tuesday),
        DayOption("WEDNESDAY", R.string.day_wednesday),
        DayOption("THURSDAY", R.string.day_thursday),
        DayOption("FRIDAY", R.string.day_friday),
        DayOption("SATURDAY", R.string.day_saturday),
        DayOption("SUNDAY", R.string.day_sunday)
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentWorkingHoursBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        restoreForm()
        render()
        binding.backButton.setOnClickListener { returnToShopSetup() }
        binding.openingTimeButton.setOnClickListener {
            showTimePicker(openingTime) { selected -> openingTime = selected; render() }
        }
        binding.closingTimeButton.setOnClickListener {
            showTimePicker(closingTime) { selected -> closingTime = selected; render() }
        }
        binding.decreaseBreakButton.setOnClickListener {
            breakMinutes = (breakMinutes - BREAK_STEP).coerceAtLeast(0)
            render()
        }
        binding.increaseBreakButton.setOnClickListener {
            breakMinutes = (breakMinutes + BREAK_STEP).coerceAtMost(MAX_BREAK_MINUTES)
            render()
        }
        days.forEach { day ->
            dayView(day)?.setOnClickListener {
                if (day.name in workingDays && workingDays.size == 1) {
                    toast(R.string.no_working_days_selected)
                } else if (!workingDays.add(day.name)) {
                    workingDays.remove(day.name)
                }
                render()
            }
        }
        binding.customHoursToggle.setOnClickListener {
            val show = binding.customHoursContainer.visibility != View.VISIBLE
            binding.customHoursContainer.visibility = if (show) View.VISIBLE else View.GONE
            binding.customHoursChevron.rotation = if (show) 180f else 0f
            if (show) renderCustomHours()
        }
        binding.saveContinueButton.setOnClickListener { saveAndContinue() }
    }

    private fun restoreForm() {
        val setup = SetupBackupStore.savedSetup(requireContext())
        openingTime = setup?.optString("openingTime")?.takeIf { isValidTime(it) } ?: DEFAULT_OPENING_TIME
        closingTime = setup?.optString("closingTime")?.takeIf { isValidTime(it) } ?: DEFAULT_CLOSING_TIME
        breakMinutes = setup?.optInt("breakMinutes", DEFAULT_BREAK_MINUTES)
            ?.coerceIn(0, MAX_BREAK_MINUTES) ?: DEFAULT_BREAK_MINUTES

        val dayNames = setup?.optJSONArray("workingDayNames")
        if (dayNames != null && dayNames.length() > 0) {
            for (index in 0 until dayNames.length()) dayNames.optString(index).takeIf { it in DAY_NAMES }?.let(workingDays::add)
        } else {
            workingDays.addAll(DEFAULT_WORKING_DAYS)
        }
        if (workingDays.isEmpty()) workingDays.addAll(DEFAULT_WORKING_DAYS)

        setup?.optJSONObject("customHours")?.let { stored ->
            DAY_NAMES.forEach { day ->
                stored.optJSONObject(day)?.let { hours ->
                    val opens = hours.optString("opensAt")
                    val closes = hours.optString("closesAt")
                    if (isValidTime(opens) && isValidTime(closes)) customHours[day] = opens to closes
                }
            }
        }
        // Older backups store each day's hours in the workingHours array.
        setup?.optJSONArray("workingHours")?.let { storedDays ->
            for (index in 0 until storedDays.length()) {
                val item = storedDays.optJSONObject(index) ?: continue
                val day = item.optString("day")
                val opens = item.optString("opensAt")
                val closes = item.optString("closesAt")
                if (day in DAY_NAMES && isValidTime(opens) && isValidTime(closes) &&
                    (opens != openingTime || closes != closingTime)
                ) customHours[day] = opens to closes
            }
        }
    }

    private fun render() {
        val openMinutes = timeToMinutes(openingTime)
        val closeMinutes = timeToMinutes(closingTime)
        val workDuration = (closeMinutes - openMinutes).coerceAtLeast(0)
        val dailyCapacity = (workDuration - breakMinutes).coerceAtLeast(0)
        val weeklyCapacity = workingDays.sumOf { day ->
            val hours = customHours[day] ?: (openingTime to closingTime)
            (timeToMinutes(hours.second) - timeToMinutes(hours.first) - breakMinutes).coerceAtLeast(0)
        }

        binding.openingTimeValue.text = formatDisplayTime(openingTime)
        binding.closingTimeValue.text = formatDisplayTime(closingTime)
        binding.breakDurationValue.text = formatBreak(breakMinutes)
        days.forEach { day ->
            val textView = dayView(day) ?: return@forEach
            val selected = day.name in workingDays
            textView.setBackgroundResource(if (selected) R.drawable.bg_measurement_selected else R.drawable.bg_measurement_unselected)
            textView.setTextColor(requireContext().getColor(if (selected) R.color.white else R.color.welcome_heading))
            textView.isSelected = selected
        }

        val holidays = days.filterNot { it.name in workingDays }.map { getString(it.fullName) }
        binding.weeklyHolidayBadge.text = when {
            holidays.isEmpty() -> getString(R.string.no_weekly_holiday_badge)
            holidays.size == 1 && "SUNDAY" in days.filterNot { it.name in workingDays }.map { it.name } -> getString(R.string.sunday_holiday_badge)
            else -> getString(R.string.holiday_days_badge, holidays.size)
        }
        binding.weeklyHolidayNote.text = if (holidays.isEmpty()) {
            getString(R.string.no_weekly_holiday_note)
        } else {
            getString(R.string.holiday_days_note, holidays.joinToString(", "))
        }

        binding.dailyCapacityValue.text = formatDuration(dailyCapacity)
        binding.totalShopHoursValue.text = getString(R.string.total_shop_hours_label, formatDuration(workDuration))
        binding.breakSummaryValue.text = getString(R.string.break_summary_label, formatDuration(breakMinutes))
        binding.workingDaysCountValue.text = getString(R.string.working_days_summary_label, workingDays.size)
        binding.weeklyCapacityValue.text = getString(R.string.weekly_capacity_label, formatDuration(weeklyCapacity))
        if (binding.customHoursContainer.visibility == View.VISIBLE) renderCustomHours()
    }

    private fun renderCustomHours() {
        val container = binding.customHoursContainer
        container.removeAllViews()
        val activeDays = days.filter { it.name in workingDays }
        if (activeDays.isEmpty()) return
        val hint = TextView(requireContext()).apply {
            text = getString(R.string.customize_hours_hint)
            setTextColor(requireContext().getColor(R.color.welcome_secondary_text))
            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(SspR.dimen._7ssp))
            setPadding(0, 0, 0, resources.getDimensionPixelSize(SdpR.dimen._4sdp))
        }
        container.addView(hint)
        activeDays.forEach { day ->
            val hours = customHours[day.name] ?: (openingTime to closingTime)
            val row = TextView(requireContext()).apply {
                text = getString(R.string.custom_hours_row, getString(day.fullName), formatDisplayTime(hours.first), formatDisplayTime(hours.second))
                setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(SspR.dimen._8ssp))
                setTextColor(requireContext().getColor(R.color.welcome_heading))
                background = requireContext().getDrawable(R.drawable.bg_setup_input)
                setPadding(
                    resources.getDimensionPixelSize(SdpR.dimen._8sdp),
                    resources.getDimensionPixelSize(SdpR.dimen._7sdp),
                    resources.getDimensionPixelSize(SdpR.dimen._8sdp),
                    resources.getDimensionPixelSize(SdpR.dimen._7sdp)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener { editDayHours(day) }
            }
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = resources.getDimensionPixelSize(SdpR.dimen._3sdp)
            }
            container.addView(row, params)
        }
    }

    private fun editDayHours(day: DayOption) {
        val current = customHours[day.name] ?: (openingTime to closingTime)
        showTimePicker(current.first) { newOpen ->
            showTimePicker(current.second) { newClose ->
                if (timeToMinutes(newClose) <= timeToMinutes(newOpen)) {
                    toast(R.string.closing_after_opening)
                } else {
                    customHours[day.name] = newOpen to newClose
                    render()
                }
            }
        }
    }

    private fun showTimePicker(current: String, onSelected: (String) -> Unit) {
        val (hour, minute) = parseTime(current)
        TimePickerDialog(requireContext(), { _, selectedHour, selectedMinute ->
            onSelected(String.format(Locale.ROOT, "%02d:%02d", selectedHour, selectedMinute))
        }, hour, minute, false).show()
    }

    private fun saveAndContinue() {
        if (workingDays.isEmpty()) {
            toast(R.string.no_working_days_selected)
            return
        }
        if (timeToMinutes(closingTime) <= timeToMinutes(openingTime)) {
            toast(R.string.closing_after_opening)
            return
        }
        if (breakMinutes >= timeToMinutes(closingTime) - timeToMinutes(openingTime)) {
            toast(R.string.break_exceeds_working_hours)
            return
        }
        if (workingDays.any { day ->
                val dayHours = customHours[day] ?: (openingTime to closingTime)
                timeToMinutes(dayHours.second) <= timeToMinutes(dayHours.first) ||
                    breakMinutes >= timeToMinutes(dayHours.second) - timeToMinutes(dayHours.first)
            }
        ) {
            toast(R.string.invalid_custom_day_hours)
            return
        }

        SetupBackupStore.saveWorkingHours(requireContext(), openingTime, closingTime, breakMinutes, workingDays, customHours)
        parentFragmentManager.beginTransaction()
            .replace(R.id.setup_container, SetupCompleteFragment())
            .addToBackStack("setup_complete")
            .commit()
    }

    private fun returnToShopSetup() {
        if (parentFragmentManager.backStackEntryCount > 0) {
            parentFragmentManager.popBackStack()
        } else {
            parentFragmentManager.beginTransaction()
                .replace(R.id.setup_container, ShopSetupFragment())
                .commit()
        }
    }

    private fun dayView(day: DayOption): TextView? = when (day.name) {
        "MONDAY" -> binding.dayMonday
        "TUESDAY" -> binding.dayTuesday
        "WEDNESDAY" -> binding.dayWednesday
        "THURSDAY" -> binding.dayThursday
        "FRIDAY" -> binding.dayFriday
        "SATURDAY" -> binding.daySaturday
        else -> binding.daySunday
    }

    private fun formatBreak(minutes: Int): String = when {
        minutes == 0 -> getString(R.string.minutes_value, 0)
        minutes % 60 == 0 -> getString(R.string.hours_value, minutes / 60)
        else -> getString(R.string.minutes_value, minutes)
    }

    private fun formatDuration(minutes: Int): String = when {
        minutes >= 60 && minutes % 60 == 0 -> getString(R.string.hours_value, minutes / 60)
        minutes >= 60 -> getString(R.string.hours_minutes_value, minutes / 60, minutes % 60)
        else -> getString(R.string.minutes_value, minutes)
    }

    private fun formatDisplayTime(value: String): String = runCatching {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(SimpleDateFormat("HH:mm", Locale.ROOT).parse(value)!!)
    }.getOrDefault(value)

    private fun parseTime(value: String): Pair<Int, Int> {
        val parts = value.split(":")
        return (parts.getOrNull(0)?.toIntOrNull() ?: 9) to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    private fun timeToMinutes(value: String): Int {
        val (hour, minute) = parseTime(value)
        return hour * 60 + minute
    }

    private fun isValidTime(value: String): Boolean = value.matches(Regex("\\d{2}:\\d{2}")) &&
        parseTime(value).let { (hour, minute) -> hour in 0..23 && minute in 0..59 }

    private fun toast(messageRes: Int) = Toast.makeText(requireContext(), messageRes, Toast.LENGTH_SHORT).show()

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private data class DayOption(val name: String, val fullName: Int)

    private companion object {
        const val DEFAULT_OPENING_TIME = "09:00"
        const val DEFAULT_CLOSING_TIME = "18:00"
        const val DEFAULT_BREAK_MINUTES = 60
        const val BREAK_STEP = 15
        const val MAX_BREAK_MINUTES = 240
        val DAY_NAMES = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")
        val DEFAULT_WORKING_DAYS = DAY_NAMES.dropLast(1)
    }
}
