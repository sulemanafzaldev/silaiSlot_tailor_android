package com.bkuc.silaislottailor.ui.main

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentDeliveryAvailabilityBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class DeliveryAvailabilityFragment : Fragment() {
    private var _binding: FragmentDeliveryAvailabilityBinding? = null
    private val binding get() = checkNotNull(_binding)

    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    private val displayDateFormat = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault())
    private var requestedDate = ""
    private var requiredMinutes = 0
    private var recommendedDate = Calendar.getInstance()
    private var requestedCapacity = 0
    private var requestedBooked = 0
    private var recommendedCapacity = 0
    private var recommendedBooked = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDeliveryAvailabilityBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        requestedDate = savedInstanceState?.getString(STATE_REQUESTED_DATE)
            ?: args.getString(ARG_REQUESTED_DATE).orEmpty()
        requiredMinutes = args.getInt(ARG_REQUIRED_MINUTES).coerceAtLeast(0)
        if (savedInstanceState == null) {
            recommendedDate = Calendar.getInstance().apply { timeInMillis = args.getLong(ARG_RECOMMENDED_DATE, System.currentTimeMillis()) }
        } else {
            recommendedDate.timeInMillis = savedInstanceState.getLong(STATE_RECOMMENDED_DATE, recommendedDate.timeInMillis)
        }

        binding.orderIdValue.text = args.getString(ARG_ORDER_ID).orEmpty()
        binding.customerValue.text = args.getString(ARG_CUSTOMER).orEmpty()
        binding.garmentValue.text = args.getString(ARG_GARMENT).orEmpty()
        binding.quantityValue.text = args.getInt(ARG_QUANTITY).toString()
        binding.requiredValue.text = formatDuration(requiredMinutes)
        binding.requiredTimeValue.text = formatDuration(requiredMinutes)

        binding.backButton.setOnClickListener { returnToNewOrder() }
        binding.changeDateButton.setOnClickListener { chooseAnotherDate() }
        binding.chooseAnotherButton.setOnClickListener { chooseAnotherDate() }
        binding.acceptRecommendedButton.setOnClickListener { acceptRecommendedDate() }
        refreshAvailability()
    }

    private fun refreshAvailability() {
        val requested = parseDate(requestedDate) ?: Calendar.getInstance()
        requestedDate = isoDateFormat.format(requested.time)
        requestedCapacity = capacityUntil(requested)
        requestedBooked = bookedWorkloadUntil(requested)
        recommendedDate = findRecommendedDate(requested, requiredMinutes)
        recommendedCapacity = capacityUntil(recommendedDate)
        recommendedBooked = bookedWorkloadUntil(recommendedDate)

        val requestedAvailable = (requestedCapacity - requestedBooked).coerceAtLeast(0)
        val shortage = (requiredMinutes - requestedAvailable).coerceAtLeast(0)
        val recommendedRemaining = (recommendedCapacity - recommendedBooked - requiredMinutes).coerceAtLeast(0)
        val requestedFits = requestedAvailable >= requiredMinutes
        val recommendedFits = recommendedCapacity - recommendedBooked >= requiredMinutes

        binding.requestedDateValue.text = displayDateFormat.format(requested.time)
        binding.recommendedDateValue.text = displayDateFormat.format(recommendedDate.time)
        binding.requestedStateChip.setText(if (requestedFits) R.string.availability_state_a_available else R.string.availability_state_a_insufficient)
        binding.recommendedStateChip.setText(if (recommendedFits) R.string.availability_state_b_available else R.string.availability_state_b_insufficient)
        binding.recommendedStateChip.setBackgroundResource(
            if (recommendedFits) R.drawable.bg_measurement_selected else R.drawable.bg_order_status_overdue
        )
        binding.recommendedStateChip.setTextColor(
            ContextCompat.getColor(requireContext(), if (recommendedFits) R.color.white else R.color.feature_payments_icon)
        )

        binding.totalCapacityValue.text = formatDuration(requestedCapacity)
        binding.alreadyBookedValue.text = formatDuration(requestedBooked)
        binding.availableTimeValue.text = formatDuration(requestedAvailable)
        binding.shortageValue.text = formatDuration(shortage)
        binding.shortageBadge.text = if (shortage > 0) {
            getString(R.string.availability_capacity_shortage, compactDuration(shortage))
        } else getString(R.string.availability_no_shortage)
        binding.shortageRow.visibility = if (shortage > 0) View.VISIBLE else View.GONE
        binding.insufficientWarning.visibility = if (shortage > 0) View.VISIBLE else View.GONE
        if (shortage > 0) binding.insufficientMessage.text = getString(R.string.availability_insufficient_message, formatDuration(shortage))

        binding.bookedSummary.text = getString(
            R.string.hours_fraction_value,
            getString(R.string.booked_capacity_summary, compactDuration(requestedBooked)),
            compactDuration(requestedCapacity)
        )
        binding.needSummary.text = getString(
            R.string.need_capacity_summary,
            compactDuration(requiredMinutes),
            if (shortage > 0) getString(R.string.shortage_capacity_summary, compactDuration(shortage)) else getString(R.string.availability_no_shortage)
        )
        binding.capacityProgress.max = requestedCapacity.coerceAtLeast(1)
        binding.capacityProgress.progress = requestedBooked.coerceIn(0, requestedCapacity.coerceAtLeast(1))

        binding.recommendedTotalCapacityValue.text = formatDuration(recommendedCapacity)
        binding.recommendedBookedValue.text = formatDuration(recommendedBooked)
        binding.recommendedNewOrderValue.text = formatDuration(requiredMinutes)
        binding.recommendedRemainingValue.text = formatDuration(recommendedRemaining)
        binding.acceptRecommendedButton.isEnabled = recommendedFits
        binding.acceptRecommendedButton.alpha = if (recommendedFits) 1f else 0.55f
    }

    private fun chooseAnotherDate() {
        val initial = parseDate(requestedDate) ?: Calendar.getInstance()
        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                val date = Calendar.getInstance().apply { set(year, month, day, 12, 0, 0) }
                requestedDate = isoDateFormat.format(date.time)
                refreshAvailability()
            },
            initial.get(Calendar.YEAR),
            initial.get(Calendar.MONTH),
            initial.get(Calendar.DAY_OF_MONTH)
        ).apply { datePicker.minDate = startOfToday().timeInMillis }.show()
    }

    private fun acceptRecommendedDate() {
        if (recommendedCapacity - recommendedBooked < requiredMinutes) return
        val acceptedDate = isoDateFormat.format(recommendedDate.time)
        parentFragmentManager.setFragmentResult(
            RESULT_KEY,
            Bundle().apply { putString(RESULT_DELIVERY_DATE, acceptedDate) }
        )
        val reviewArguments = Bundle(requireArguments()).apply {
            putString(OrderReviewFragment.ARG_DELIVERY_DATE, acceptedDate)
            putInt(
                OrderReviewFragment.ARG_REMAINING_CAPACITY,
                (recommendedCapacity - recommendedBooked - requiredMinutes).coerceAtLeast(0)
            )
        }
        (activity as? MainActivity)?.showOrderReview(reviewArguments)
    }

    private fun capacityUntil(deliveryDate: Calendar): Int {
        val setup = SetupBackupStore.savedSetup(requireContext())
        val configuredDays = setup?.optJSONArray("workingDayNames")
        val workingDays = if (configuredDays != null && configuredDays.length() > 0) {
            (0 until configuredDays.length()).map { configuredDays.optString(it) }.toSet()
        } else {
            setOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY")
        }
        val dailyCapacity = (setup?.optInt("dailyCapacityMinutes", 480) ?: 480).coerceAtLeast(0)
        val breakMinutes = (setup?.optInt("breakMinutes", 0) ?: 0).coerceAtLeast(0)
        val customHours = setup?.optJSONObject("customHours")
        val cursor = startOfToday()
        val lastDay = (deliveryDate.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (lastDay.before(cursor)) return 0
        var totalCapacity = 0
        while (!cursor.after(lastDay)) {
            val day = dayName(cursor.get(Calendar.DAY_OF_WEEK))
            if (day in workingDays) {
                val dayHours = customHours?.optJSONObject(day)
                val dayCapacity = if (dayHours != null) {
                    (timeToMinutes(dayHours.optString("closesAt")) - timeToMinutes(dayHours.optString("opensAt")) - breakMinutes).coerceAtLeast(0)
                } else dailyCapacity
                totalCapacity += dayCapacity
            }
            cursor.add(Calendar.DAY_OF_MONTH, 1)
        }
        return totalCapacity
    }

    private fun timeToMinutes(value: String): Int {
        val pieces = value.split(":")
        return (pieces.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (pieces.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    private fun bookedWorkloadUntil(deliveryDate: Calendar): Int {
        val targetDate = isoDateFormat.format(deliveryDate.time)
        return LocalOrderStore.getOrders(requireContext())
            .filter {
                it.status != LocalOrderStore.STATUS_DELIVERED &&
                    it.status != LocalOrderStore.STATUS_READY &&
                    it.dueDate <= targetDate
            }
            .sumOf { it.estimatedWorkloadMinutes.coerceAtLeast(0) }
    }

    private fun findRecommendedDate(startDate: Calendar, required: Int): Calendar {
        val candidate = (startDate.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        repeat(90) {
            if (capacityUntil(candidate) - bookedWorkloadUntil(candidate) >= required) return candidate
            candidate.add(Calendar.DAY_OF_MONTH, 1)
        }
        return candidate
    }

    private fun formatDuration(minutes: Int): String {
        val hours = minutes.coerceAtLeast(0) / 60
        val remainder = minutes.coerceAtLeast(0) % 60
        return when {
            hours > 0 && remainder > 0 -> getString(R.string.hours_minutes_value, hours, remainder)
            hours > 0 -> getString(R.string.hours_value, hours)
            else -> getString(R.string.minutes_value, remainder)
        }
    }

    private fun compactDuration(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hours = safe / 60
        val remainder = safe % 60
        return when {
            hours > 0 && remainder > 0 -> getString(R.string.compact_hours_minutes, hours, remainder)
            hours > 0 -> getString(R.string.compact_hours, hours)
            else -> getString(R.string.compact_minutes, remainder)
        }
    }

    private fun parseDate(value: String): Calendar? = runCatching {
        val parsed = isoDateFormat.parse(value) ?: return null
        Calendar.getInstance().apply { time = parsed }
    }.getOrNull()

    private fun startOfToday(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun dayName(day: Int): String = when (day) {
        Calendar.MONDAY -> "MONDAY"
        Calendar.TUESDAY -> "TUESDAY"
        Calendar.WEDNESDAY -> "WEDNESDAY"
        Calendar.THURSDAY -> "THURSDAY"
        Calendar.FRIDAY -> "FRIDAY"
        Calendar.SATURDAY -> "SATURDAY"
        else -> "SUNDAY"
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_REQUESTED_DATE, requestedDate)
        outState.putLong(STATE_RECOMMENDED_DATE, recommendedDate.timeInMillis)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun returnToNewOrder() {
        (activity as? MainActivity)?.returnToNewOrder()
    }

    companion object {
        const val ARG_ORDER_ID = "order_id"
        const val ARG_CUSTOMER = "customer"
        const val ARG_GARMENT = "garment"
        const val ARG_QUANTITY = "quantity"
        const val ARG_REQUIRED_MINUTES = "required_minutes"
        const val ARG_REQUESTED_DATE = "requested_date"
        const val ARG_REQUESTED_CAPACITY = "requested_capacity"
        const val ARG_REQUESTED_BOOKED = "requested_booked"
        const val ARG_RECOMMENDED_DATE = "recommended_date"
        const val ARG_RECOMMENDED_CAPACITY = "recommended_capacity"
        const val ARG_RECOMMENDED_BOOKED = "recommended_booked"
        const val ARG_RECOMMENDED_REMAINING = "recommended_remaining"
        const val RESULT_KEY = "delivery_availability_result"
        const val RESULT_DELIVERY_DATE = "delivery_date"
        private const val STATE_REQUESTED_DATE = "state_requested_date"
        private const val STATE_RECOMMENDED_DATE = "state_recommended_date"

        fun newInstance(arguments: Bundle) = DeliveryAvailabilityFragment().apply {
            this.arguments = Bundle(arguments)
        }
    }
}
