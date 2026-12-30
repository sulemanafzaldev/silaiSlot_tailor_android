package com.bkuc.silaislottailor.ui.main

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.LocalCustomerStore
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.OrderGarment
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentOrderReviewBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class OrderReviewFragment : Fragment() {
    private var _binding: FragmentOrderReviewBinding? = null
    private val binding get() = checkNotNull(_binding)

    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    private val orderDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val deliveryDateFormat = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault())
    private var deliveryDate = ""
    private var remainingCapacityMinutes = 0
    private var isDeliveryAvailable = true
    private var garments: List<OrderGarment> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOrderReviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        deliveryDate = savedInstanceState?.getString(STATE_DELIVERY_DATE)
            ?: args.getString(ARG_DELIVERY_DATE).orEmpty()
        remainingCapacityMinutes = args.getInt(ARG_REMAINING_CAPACITY)
        garments = parseGarments(args.getString(ARG_GARMENTS_JSON).orEmpty())

        binding.orderIdBadge.text = args.getString(ARG_ORDER_ID).orEmpty()
        binding.orderIdValue.text = args.getString(ARG_ORDER_ID).orEmpty()
        binding.customerName.text = args.getString(ARG_CUSTOMER_NAME).orEmpty()
        binding.customerPhone.text = args.getString(ARG_CUSTOMER_PHONE).orEmpty().ifBlank { "—" }
        binding.customerInitials.text = initials(args.getString(ARG_CUSTOMER_NAME).orEmpty())
        binding.customerId.text = getString(R.string.review_customer_id, displayCustomerId(args.getString(ARG_CUSTOMER_ID).orEmpty()))
        binding.orderDateValue.text = formatDate(args.getString(ARG_ORDER_DATE).orEmpty(), orderDateFormat)
        renderGarments()
        renderPaymentSummary()
        binding.specialInstructionsValue.text = args.getString(ARG_SPECIAL_INSTRUCTIONS).orEmpty()
            .ifBlank { getString(R.string.review_no_special_instructions) }

        binding.backButton.setOnClickListener { returnToNewOrder() }
        binding.editOrderButton.setOnClickListener { returnToNewOrder() }
        binding.editCustomerButton.setOnClickListener { returnToNewOrder() }
        binding.viewMeasurementsButton.setOnClickListener { showMeasurements() }
        binding.changeDateButton.setOnClickListener { chooseDeliveryDate() }
        binding.confirmSaveButton.setOnClickListener { saveOrder() }
        renderDeliveryDate()
    }

    private fun renderGarments() {
        binding.garmentSummary.text = if (garments.isEmpty()) {
            requireArguments().getString(ARG_ITEM_DESCRIPTION).orEmpty()
        } else {
            garments.joinToString("\n\n") { garment ->
                getString(
                    R.string.review_garment_detail,
                    garment.name,
                    garment.quantity,
                    formatDuration(garment.quantity * garment.hoursPerPiece * 60),
                    formatAmount(garment.unitPrice)
                )
            }
        }
        val hasMeasurements = requireArguments().getString(ARG_MEASUREMENT_SNAPSHOT).orEmpty().isNotBlank()
        binding.viewMeasurementsButton.alpha = if (hasMeasurements) 1f else 0.72f
    }

    private fun renderPaymentSummary() {
        val args = requireArguments()
        val subtotal = args.getLong(ARG_SUBTOTAL)
        val discount = args.getLong(ARG_DISCOUNT)
        val total = args.getLong(ARG_TOTAL)
        val advance = args.getLong(ARG_ADVANCE)
        val due = (total - advance).coerceAtLeast(0L)
        val method = paymentMethodLabel(args.getString(ARG_PAYMENT_METHOD).orEmpty())
        binding.subtotalValue.text = currency(subtotal)
        binding.discountValue.text = currency(discount)
        binding.totalAmountValue.text = currency(total)
        binding.advanceValue.text = currency(advance)
        binding.remainingBalanceValue.text = currency(due)
        binding.paymentMethodValue.text = method
        binding.paymentMethodBadge.text = method
    }

    private fun renderDeliveryDate() {
        val parsed = parseDate(deliveryDate) ?: Calendar.getInstance()
        deliveryDate = isoDateFormat.format(parsed.time)
        val capacity = capacityUntil(parsed)
        val booked = bookedWorkloadUntil(parsed)
        val workload = requireArguments().getInt(ARG_WORKLOAD_MINUTES).coerceAtLeast(0)
        remainingCapacityMinutes = capacity - booked - workload
        isDeliveryAvailable = remainingCapacityMinutes >= 0

        binding.deliveryDateValue.text = deliveryDateFormat.format(parsed.time)
        binding.deliveryStatus.setText(
            if (isDeliveryAvailable) R.string.review_delivery_available else R.string.review_delivery_unavailable
        )
        val statusColor = ContextCompat.getColor(
            requireContext(),
            if (isDeliveryAvailable) R.color.splash_teal else R.color.feature_payments_icon
        )
        binding.deliveryStatus.setTextColor(statusColor)
        binding.deliveryCard.setBackgroundResource(
            if (isDeliveryAvailable) R.drawable.bg_language_illustration else R.drawable.bg_order_status_overdue
        )
        binding.remainingCapacityValue.text = if (isDeliveryAvailable) {
            getString(R.string.review_remaining_capacity, formatDuration(remainingCapacityMinutes))
        } else {
            getString(R.string.review_capacity_shortage, formatDuration(-remainingCapacityMinutes))
        }
        binding.remainingCapacityValue.setTextColor(statusColor)
        binding.confirmSaveButton.isEnabled = isDeliveryAvailable
        binding.confirmSaveButton.alpha = if (isDeliveryAvailable) 1f else 0.55f
    }

    private fun chooseDeliveryDate() {
        val current = parseDate(deliveryDate) ?: Calendar.getInstance()
        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                val selected = Calendar.getInstance().apply { set(year, month, day, 12, 0, 0) }
                deliveryDate = isoDateFormat.format(selected.time)
                renderDeliveryDate()
            },
            current.get(Calendar.YEAR),
            current.get(Calendar.MONTH),
            current.get(Calendar.DAY_OF_MONTH)
        ).apply { datePicker.minDate = startOfToday().timeInMillis }.show()
    }

    private fun showMeasurements() {
        val snapshot = requireArguments().getString(ARG_MEASUREMENT_SNAPSHOT).orEmpty()
        if (snapshot.isBlank()) {
            Toast.makeText(requireContext(), R.string.no_saved_measurements, Toast.LENGTH_SHORT).show()
            return
        }
        val json = runCatching { JSONObject(snapshot) }.getOrNull()
        if (json == null) {
            Toast.makeText(requireContext(), R.string.no_saved_measurements, Toast.LENGTH_SHORT).show()
            return
        }
        val lines = listOf(
            R.string.chest_measurement to "chest",
            R.string.waist_measurement to "waist",
            R.string.hip_measurement to "hip",
            R.string.shoulder_measurement to "shoulder",
            R.string.sleeve_measurement to "sleeve",
            R.string.length_measurement to "length"
        ).map { (label, key) -> getString(R.string.review_measurement_line, getString(label), json.optString(key)) }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.review_measurements_title)
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun saveOrder() {
        if (!isDeliveryAvailable) return
        val args = requireArguments()
        val customerId = args.getString(ARG_CUSTOMER_ID).orEmpty()
        val customerName = args.getString(ARG_CUSTOMER_NAME).orEmpty()
        val customerPhone = args.getString(ARG_CUSTOMER_PHONE).orEmpty()
        if (customerName.isBlank() || garments.isEmpty()) {
            Toast.makeText(requireContext(), R.string.order_garment_required, Toast.LENGTH_SHORT).show()
            return
        }
        binding.confirmSaveButton.isEnabled = false
        val total = args.getLong(ARG_TOTAL)
        val advance = args.getLong(ARG_ADVANCE)
        val order = LocalOrderStore.addOrder(
            context = requireContext(),
            customerName = customerName,
            phoneNumber = customerPhone,
            itemDescription = args.getString(ARG_ITEM_DESCRIPTION).orEmpty(),
            dueDate = deliveryDate,
            totalAmount = total,
            dueAmount = (total - advance).coerceAtLeast(0L),
            subtotalAmount = args.getLong(ARG_SUBTOTAL),
            discountAmount = args.getLong(ARG_DISCOUNT),
            advancePayment = advance,
            paymentMethod = args.getString(ARG_PAYMENT_METHOD).orEmpty().ifBlank { LocalOrderStore.PAYMENT_CASH },
            priority = args.getString(ARG_PRIORITY).orEmpty().ifBlank { "NORMAL" },
            manualSlipNumber = args.getString(ARG_MANUAL_SLIP).orEmpty(),
            fabricDesignDetails = args.getString(ARG_SPECIAL_INSTRUCTIONS).orEmpty(),
            estimatedWorkloadMinutes = args.getInt(ARG_WORKLOAD_MINUTES).coerceAtLeast(0),
            customerId = customerId,
            measurementSnapshot = args.getString(ARG_MEASUREMENT_SNAPSHOT).orEmpty(),
            garments = garments
        )
        LocalCustomerStore.recordOrder(requireContext(), customerId, (total - advance).coerceAtLeast(0L))
        Toast.makeText(requireContext(), R.string.order_saved, Toast.LENGTH_SHORT).show()
        (activity as? MainActivity)?.showOrderDetails(order.id)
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
        var capacity = 0
        while (!cursor.after(lastDay)) {
            val day = dayName(cursor.get(Calendar.DAY_OF_WEEK))
            if (day in workingDays) {
                val custom = customHours?.optJSONObject(day)
                capacity += if (custom == null) dailyCapacity else {
                    (timeToMinutes(custom.optString("closesAt")) - timeToMinutes(custom.optString("opensAt")) - breakMinutes).coerceAtLeast(0)
                }
            }
            cursor.add(Calendar.DAY_OF_MONTH, 1)
        }
        return capacity
    }

    private fun bookedWorkloadUntil(deliveryDate: Calendar): Int {
        val target = isoDateFormat.format(deliveryDate.time)
        return LocalOrderStore.getOrders(requireContext())
            .filter {
                it.status != LocalOrderStore.STATUS_DELIVERED &&
                    it.status != LocalOrderStore.STATUS_READY &&
                    it.dueDate <= target
            }
            .sumOf { it.estimatedWorkloadMinutes.coerceAtLeast(0) }
    }

    private fun parseGarments(json: String): List<OrderGarment> = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { item ->
                OrderGarment(
                    name = item.optString("name"),
                    quantity = item.optInt("quantity", 1),
                    unitPrice = item.optLong("unitPrice"),
                    hoursPerPiece = item.optInt("hoursPerPiece", 3)
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun paymentMethodLabel(method: String): String = when (method) {
        LocalOrderStore.PAYMENT_JAZZCASH -> getString(R.string.payment_method_jazzcash)
        LocalOrderStore.PAYMENT_EASYPAISA -> getString(R.string.payment_method_easypaisa)
        LocalOrderStore.PAYMENT_BANK -> getString(R.string.payment_method_bank)
        else -> getString(R.string.payment_method_cash)
    }

    private fun currency(amount: Long): String = getString(R.string.order_currency_amount, formatAmount(amount))

    private fun formatAmount(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount)

    private fun formatDuration(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hours = safe / 60
        val remainder = safe % 60
        return when {
            hours > 0 && remainder > 0 -> getString(R.string.hours_minutes_value, hours, remainder)
            hours == 1 -> getString(R.string.review_one_hour, hours)
            hours > 1 -> getString(R.string.hours_value, hours)
            remainder == 1 -> getString(R.string.review_one_minute, remainder)
            else -> getString(R.string.minutes_value, remainder)
        }
    }

    private fun formatDate(value: String, formatter: SimpleDateFormat): String = runCatching {
        formatter.format(isoDateFormat.parse(value) ?: return value)
    }.getOrDefault(value)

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

    private fun timeToMinutes(value: String): Int {
        val pieces = value.split(":")
        return (pieces.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (pieces.getOrNull(1)?.toIntOrNull() ?: 0)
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

    private fun initials(name: String): String = name.trim().split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

    private fun displayCustomerId(id: String): String = id.replaceFirst("CUSTOMER-", "CUS-")

    private fun returnToNewOrder() {
        parentFragmentManager.setFragmentResult(
            DeliveryAvailabilityFragment.RESULT_KEY,
            Bundle().apply { putString(DeliveryAvailabilityFragment.RESULT_DELIVERY_DATE, deliveryDate) }
        )
        (activity as? MainActivity)?.returnToNewOrder()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_DELIVERY_DATE, deliveryDate)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val ARG_ORDER_ID = "review_order_id"
        const val ARG_CUSTOMER_ID = "review_customer_id"
        const val ARG_CUSTOMER_NAME = "review_customer_name"
        const val ARG_CUSTOMER_PHONE = "review_customer_phone"
        const val ARG_ORDER_DATE = "review_order_date"
        const val ARG_DELIVERY_DATE = "review_delivery_date"
        const val ARG_GARMENTS_JSON = "review_garments_json"
        const val ARG_ITEM_DESCRIPTION = "review_item_description"
        const val ARG_QUANTITY = "review_quantity"
        const val ARG_SUBTOTAL = "review_subtotal"
        const val ARG_DISCOUNT = "review_discount"
        const val ARG_TOTAL = "review_total"
        const val ARG_ADVANCE = "review_advance"
        const val ARG_PAYMENT_METHOD = "review_payment_method"
        const val ARG_PRIORITY = "review_priority"
        const val ARG_MANUAL_SLIP = "review_manual_slip"
        const val ARG_SPECIAL_INSTRUCTIONS = "review_special_instructions"
        const val ARG_WORKLOAD_MINUTES = "review_workload_minutes"
        const val ARG_MEASUREMENT_SNAPSHOT = "review_measurement_snapshot"
        const val ARG_REMAINING_CAPACITY = "review_remaining_capacity"

        private const val STATE_DELIVERY_DATE = "state_review_delivery_date"

        fun newInstance(arguments: Bundle) = OrderReviewFragment().apply {
            this.arguments = Bundle(arguments)
        }
    }
}
