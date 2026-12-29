package com.bkuc.silaislottailor.ui.main

import android.app.DatePickerDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.CustomerMeasurements
import com.bkuc.silaislottailor.data.LocalCustomerStore
import com.bkuc.silaislottailor.data.LocalMeasurementStore
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.OrderGarment
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.data.TailorCustomer
import com.bkuc.silaislottailor.databinding.DialogMeasurementsBinding
import com.bkuc.silaislottailor.databinding.DialogNewCustomerBinding
import com.bkuc.silaislottailor.databinding.FragmentNewOrderBinding
import com.bkuc.silaislottailor.databinding.ItemNewOrderGarmentBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class NewOrderFragment : Fragment() {
    private var _binding: FragmentNewOrderBinding? = null
    private val binding get() = checkNotNull(_binding)

    private val garments = mutableListOf<GarmentDraft>()
    private var nextGarmentKey = 1
    private var customers: List<TailorCustomer> = emptyList()
    private var selectedCustomer: TailorCustomer? = null
    private var selectedDate = ""
    private var priority = PRIORITY_NORMAL
    private var paymentMethod = LocalOrderStore.PAYMENT_CASH
    private var savedMeasurements: CustomerMeasurements? = null
    private var useMeasurements = false

    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    private val displayDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val pickerDateFormat = SimpleDateFormat("MM/dd/yyyy", Locale.getDefault())

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentNewOrderBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        parentFragmentManager.setFragmentResultListener(DeliveryAvailabilityFragment.RESULT_KEY, this) { _, result ->
            if (!result.getBoolean(DeliveryAvailabilityFragment.RESULT_ACCEPTED)) return@setFragmentResultListener
            selectedDate = result.getString(DeliveryAvailabilityFragment.RESULT_DELIVERY_DATE).orEmpty().ifBlank { selectedDate }
            binding.deliveryDateButton.text = pickerDateFormat.format(parseDate(selectedDate)?.time ?: Date())
            val customer = selectedCustomer ?: return@setFragmentResultListener
            val subtotal = subtotalAmount()
            val discount = binding.discountInput.text?.toString()?.toLongOrNull() ?: 0L
            val total = (subtotal - discount).coerceAtLeast(0L)
            val advance = binding.advanceInput.text?.toString()?.toLongOrNull() ?: 0L
            saveOrder(customer, subtotal, discount, total, advance)
        }
        val context = requireContext()
        customers = LocalCustomerStore.getCustomers(context)
        selectedCustomer = customers.firstOrNull { it.name == "Ahmed Khan" } ?: customers.firstOrNull()
        val orderDate = Date()
        val defaultDeliveryDate = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }.time
        selectedDate = isoDateFormat.format(defaultDeliveryDate)
        binding.orderIdValue.text = LocalOrderStore.nextOrderId(context)
        binding.orderDateValue.text = displayDate(isoDateFormat.format(orderDate))
        binding.deliveryDateButton.text = pickerDateFormat.format(defaultDeliveryDate)
        garments.clear()
        garments.add(GarmentDraft(nextGarmentKey++, "Shalwar Kameez", 2, 1500))

        bindListeners()
        renderCustomer()
        renderGarments()
        renderPaymentMethods()
        updateTotals()
        renderPriority()
    }

    private fun bindListeners() {
        binding.backButton.setOnClickListener { returnToOrders() }
        binding.changeCustomerButton.setOnClickListener { chooseCustomer() }
        binding.addNewCustomerButton.setOnClickListener { addNewCustomer() }
        binding.addGarmentButton.setOnClickListener {
            garments.add(GarmentDraft(nextGarmentKey++, "", 1, 0))
            renderGarments()
            updateTotals()
        }
        binding.usePreviousMeasurementsButton.setOnClickListener { usePreviousMeasurements() }
        binding.viewMeasurementsButton.setOnClickListener { viewMeasurements() }
        binding.addMeasurementsButton.setOnClickListener { addMeasurements() }
        binding.fabricDetailsToggle.setOnClickListener {
            val expanded = binding.fabricDetailsContainer.visibility != View.VISIBLE
            binding.fabricDetailsContainer.visibility = if (expanded) View.VISIBLE else View.GONE
            binding.fabricDetailsChevron.rotation = if (expanded) 180f else 0f
        }
        binding.deliveryDateButton.setOnClickListener { chooseDeliveryDate() }
        binding.priorityNormalButton.setOnClickListener { priority = PRIORITY_NORMAL; renderPriority(); renderWorkload() }
        binding.priorityUrgentButton.setOnClickListener { priority = PRIORITY_URGENT; renderPriority(); renderWorkload() }
        binding.paymentCashButton.setOnClickListener { setPaymentMethod(LocalOrderStore.PAYMENT_CASH) }
        binding.paymentJazzcashButton.setOnClickListener { setPaymentMethod(LocalOrderStore.PAYMENT_JAZZCASH) }
        binding.paymentEasypaisaButton.setOnClickListener { setPaymentMethod(LocalOrderStore.PAYMENT_EASYPAISA) }
        binding.paymentBankButton.setOnClickListener { setPaymentMethod(LocalOrderStore.PAYMENT_BANK) }
        binding.checkAvailabilityButton.setOnClickListener { checkDeliveryAvailability() }
        binding.discountInput.addTextChangedListener(simpleTextWatcher { updateTotals() })
        binding.advanceInput.addTextChangedListener(simpleTextWatcher { updateTotals() })
    }

    private fun renderCustomer() {
        val customer = selectedCustomer
        binding.customerName.text = customer?.name ?: getString(R.string.default_shop_name)
        binding.customerPhone.text = customer?.phoneNumber?.ifBlank { "—" } ?: "—"
        binding.customerInitials.text = customer?.name?.let(::initials) ?: "?"
        savedMeasurements = customer?.let { LocalMeasurementStore.get(requireContext(), it.id) }
        useMeasurements = savedMeasurements != null
        renderMeasurementStatus()
    }

    private fun chooseCustomer() {
        customers = LocalCustomerStore.getCustomers(requireContext())
        if (customers.isEmpty()) {
            addNewCustomer()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.change_customer)
            .setItems(customers.map { "${it.name} · ${it.phoneNumber}" }.toTypedArray()) { _, index ->
                selectedCustomer = customers[index]
                renderCustomer()
                renderGarments()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun addNewCustomer() {
        val form = DialogNewCustomerBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.add_customer_title)
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save_customer, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = form.customerNameInput.text?.toString()?.trim().orEmpty()
                val phone = form.customerPhoneInput.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    form.customerNameInput.error = getString(R.string.customer_name_required)
                    return@setOnClickListener
                }
                val newCustomer = LocalCustomerStore.addCustomer(requireContext(), name, phone)
                customers = LocalCustomerStore.getCustomers(requireContext())
                selectedCustomer = newCustomer
                renderCustomer()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun renderGarments() {
        binding.garmentListContainer.removeAllViews()
        binding.itemTypeCount.text = if (garments.size == 1) {
            getString(R.string.item_type_count_singular)
        } else {
            getString(R.string.item_type_count, garments.size)
        }
        garments.forEach { garment ->
            val row = ItemNewOrderGarmentBinding.inflate(layoutInflater, binding.garmentListContainer, false)
            row.garmentNameInput.setText(garment.name)
            row.quantityValue.text = garment.quantity.toString()
            row.unitPriceInput.setText(if (garment.unitPrice == 0L) "" else garment.unitPrice.toString())
            renderGarmentRowSummary(row, garment)

            row.quantityMinusButton.setOnClickListener {
                if (garment.quantity > 1) garment.quantity--
                renderGarments()
                updateTotals()
            }
            row.quantityPlusButton.setOnClickListener {
                garment.quantity = (garment.quantity + 1).coerceAtMost(99)
                renderGarments()
                updateTotals()
            }
            row.removeGarmentButton.setOnClickListener {
                if (garments.size == 1) {
                    Toast.makeText(requireContext(), R.string.order_garment_required, Toast.LENGTH_SHORT).show()
                } else {
                    garments.removeAll { it.key == garment.key }
                    renderGarments()
                    updateTotals()
                }
            }
            row.garmentNameInput.addTextChangedListener(simpleTextWatcher { text ->
                garment.name = text
                renderGarmentRowSummary(row, garment)
                renderTotalsOnly()
            })
            row.unitPriceInput.addTextChangedListener(simpleTextWatcher { text ->
                garment.unitPrice = text.toLongOrNull() ?: 0L
                renderGarmentRowSummary(row, garment)
                renderTotalsOnly()
            })
            binding.garmentListContainer.addView(row.root)
        }
        renderWorkload()
        renderTotalsOnly()
    }

    private fun renderGarmentRowSummary(row: ItemNewOrderGarmentBinding, garment: GarmentDraft) {
        row.quantityValue.text = garment.quantity.toString()
        row.garmentTimeValue.text = getString(R.string.garment_quantity_time, garment.quantity, garment.hoursPerPiece)
        row.garmentPriceValue.text = getString(R.string.order_currency_amount, formatAmount(garment.unitPrice * garment.quantity))
    }

    private fun updateTotals() {
        renderTotalsOnly()
        renderWorkload()
    }

    private fun renderTotalsOnly() {
        val subtotal = subtotalAmount()
        val discount = binding.discountInput.text?.toString()?.toLongOrNull() ?: 0L
        val total = (subtotal - discount).coerceAtLeast(0L)
        val advance = binding.advanceInput.text?.toString()?.toLongOrNull() ?: 0L
        val remaining = (total - advance).coerceAtLeast(0L)
        binding.garmentTotalAmount.text = getString(R.string.order_currency_amount, formatAmount(subtotal))
        binding.subtotalValue.text = getString(R.string.order_currency_amount, formatAmount(subtotal))
        binding.totalAmountValue.text = getString(R.string.order_currency_amount, formatAmount(total))
        binding.remainingBalanceValue.text = getString(R.string.order_currency_amount, formatAmount(remaining))
        binding.footerTotalValue.text = getString(R.string.order_currency_amount, formatAmount(total))
    }

    private fun renderWorkload() {
        val workloadMinutes = workloadMinutes()
        val hours = (workloadMinutes + 59) / 60
        binding.garmentTotalTime.text = getString(R.string.garment_total_time, formatDuration(workloadMinutes))
        binding.workloadValue.text = getString(
            R.string.workload_hours_value,
            hours,
            if (priority == PRIORITY_NORMAL) getString(R.string.priority_normal) else getString(R.string.priority_urgent)
        )
    }

    private fun renderPriority() {
        renderChoice(binding.priorityNormalButton, priority == PRIORITY_NORMAL)
        renderChoice(binding.priorityUrgentButton, priority == PRIORITY_URGENT)
    }

    private fun renderPaymentMethods() {
        renderChoice(binding.paymentCashButton, paymentMethod == LocalOrderStore.PAYMENT_CASH)
        renderChoice(binding.paymentJazzcashButton, paymentMethod == LocalOrderStore.PAYMENT_JAZZCASH)
        renderChoice(binding.paymentEasypaisaButton, paymentMethod == LocalOrderStore.PAYMENT_EASYPAISA)
        renderChoice(binding.paymentBankButton, paymentMethod == LocalOrderStore.PAYMENT_BANK)
    }

    private fun setPaymentMethod(method: String) {
        paymentMethod = method
        renderPaymentMethods()
    }

    private fun renderChoice(view: TextView, selected: Boolean) {
        view.setBackgroundResource(if (selected) R.drawable.bg_measurement_selected else R.drawable.bg_measurement_unselected)
        view.setTextColor(ContextCompat.getColor(requireContext(), if (selected) R.color.white else R.color.welcome_heading))
    }

    private fun chooseDeliveryDate() {
        val initial = parseDate(selectedDate) ?: Calendar.getInstance()
        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                val calendar = Calendar.getInstance().apply { set(year, month, day, 12, 0, 0) }
                selectedDate = isoDateFormat.format(calendar.time)
                binding.deliveryDateButton.text = pickerDateFormat.format(calendar.time)
            },
            initial.get(Calendar.YEAR),
            initial.get(Calendar.MONTH),
            initial.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.minDate = startOfToday().timeInMillis
        }.show()
    }

    private fun usePreviousMeasurements() {
        val customer = selectedCustomer ?: return
        val measurements = LocalMeasurementStore.get(requireContext(), customer.id)
        if (measurements == null) {
            Toast.makeText(requireContext(), R.string.no_saved_measurements, Toast.LENGTH_SHORT).show()
            addMeasurements()
            return
        }
        savedMeasurements = measurements
        useMeasurements = true
        renderMeasurementStatus()
        Toast.makeText(requireContext(), R.string.measurements_applied, Toast.LENGTH_SHORT).show()
    }

    private fun renderMeasurementStatus() {
        val measurements = savedMeasurements
        binding.measurementUpdated.text = if (measurements == null) {
            getString(R.string.no_saved_measurements)
        } else {
            getString(R.string.measurement_last_updated, displayDate(measurements.updatedAt))
        }
    }

    private fun viewMeasurements() {
        val measurements = selectedCustomer?.let { LocalMeasurementStore.get(requireContext(), it.id) }
        if (measurements == null) {
            Toast.makeText(requireContext(), R.string.no_saved_measurements, Toast.LENGTH_SHORT).show()
            return
        }
        val unit = measurementUnitLabel()
        val message = listOf(
            measurementLine(R.string.chest_measurement, measurements.chest, unit),
            measurementLine(R.string.waist_measurement, measurements.waist, unit),
            measurementLine(R.string.hip_measurement, measurements.hip, unit),
            measurementLine(R.string.shoulder_measurement, measurements.shoulder, unit),
            measurementLine(R.string.sleeve_measurement, measurements.sleeve, unit),
            measurementLine(R.string.length_measurement, measurements.length, unit)
        ).joinToString("\n")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.measurements_dialog_title)
            .setMessage(message)
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun addMeasurements() {
        val customer = selectedCustomer ?: return
        val form = DialogMeasurementsBinding.inflate(layoutInflater)
        LocalMeasurementStore.get(requireContext(), customer.id)?.let { saved ->
            form.chestInput.setText(saved.chest)
            form.waistInput.setText(saved.waist)
            form.hipInput.setText(saved.hip)
            form.shoulderInput.setText(saved.shoulder)
            form.sleeveInput.setText(saved.sleeve)
            form.lengthInput.setText(saved.length)
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.measurements_dialog_title)
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save_measurements, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = listOf(
                    form.chestInput.text?.toString()?.trim().orEmpty(),
                    form.waistInput.text?.toString()?.trim().orEmpty(),
                    form.hipInput.text?.toString()?.trim().orEmpty(),
                    form.shoulderInput.text?.toString()?.trim().orEmpty(),
                    form.sleeveInput.text?.toString()?.trim().orEmpty(),
                    form.lengthInput.text?.toString()?.trim().orEmpty()
                )
                if (values.any { it.isBlank() }) {
                    Toast.makeText(requireContext(), R.string.measurement_required, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                LocalMeasurementStore.save(requireContext(), customer.id, CustomerMeasurements(
                    chest = values[0], waist = values[1], hip = values[2], shoulder = values[3], sleeve = values[4], length = values[5], updatedAt = ""
                ))
                savedMeasurements = LocalMeasurementStore.get(requireContext(), customer.id)
                useMeasurements = true
                renderMeasurementStatus()
                dialog.dismiss()
                Toast.makeText(requireContext(), R.string.measurements_saved, Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun measurementLine(label: Int, value: String, unit: String): String =
        "${getString(label)}: $value $unit"

    private fun measurementUnitLabel(): String = when (
        SetupBackupStore.savedSetup(requireContext())?.optString("measurementUnit")
    ) {
        "centimeters" -> "cm"
        else -> "in"
    }

    private fun checkDeliveryAvailability() {
        val customer = selectedCustomer
        if (customer == null) {
            Toast.makeText(requireContext(), R.string.customer_name_required, Toast.LENGTH_SHORT).show()
            return
        }
        val invalidGarment = garments.any { it.name.isBlank() || it.unitPrice <= 0L || it.quantity <= 0 }
        if (invalidGarment) {
            Toast.makeText(requireContext(), R.string.order_garment_required, Toast.LENGTH_SHORT).show()
            return
        }
        val subtotal = subtotalAmount()
        val discount = binding.discountInput.text?.toString()?.toLongOrNull() ?: 0L
        if (discount < 0 || discount > subtotal) {
            binding.discountInput.error = getString(R.string.order_discount_invalid)
            return
        }
        val total = subtotal - discount
        val advance = binding.advanceInput.text?.toString()?.toLongOrNull() ?: 0L
        if (advance < 0 || advance > total) {
            binding.advanceInput.error = getString(R.string.order_advance_invalid)
            return
        }
        val delivery = parseDate(selectedDate) ?: Calendar.getInstance()
        val required = workloadMinutes()
        val requestedCapacity = capacityUntil(delivery)
        val requestedBooked = bookedWorkloadUntil(delivery)
        val recommended = findRecommendedDate(delivery, required)
        val recommendedCapacity = capacityUntil(recommended)
        val recommendedBooked = bookedWorkloadUntil(recommended)
        val args = Bundle().apply {
            putString(DeliveryAvailabilityFragment.ARG_ORDER_ID, binding.orderIdValue.text.toString())
            putString(DeliveryAvailabilityFragment.ARG_CUSTOMER, customer.name)
            putString(DeliveryAvailabilityFragment.ARG_GARMENT, garments.joinToString(", ") { "${it.quantity} ${it.name.trim()}" })
            putInt(DeliveryAvailabilityFragment.ARG_QUANTITY, garments.sumOf { it.quantity })
            putInt(DeliveryAvailabilityFragment.ARG_REQUIRED_MINUTES, required)
            putString(DeliveryAvailabilityFragment.ARG_REQUESTED_DATE, selectedDate)
            putInt(DeliveryAvailabilityFragment.ARG_REQUESTED_CAPACITY, requestedCapacity)
            putInt(DeliveryAvailabilityFragment.ARG_REQUESTED_BOOKED, requestedBooked)
            putLong(DeliveryAvailabilityFragment.ARG_RECOMMENDED_DATE, recommended.timeInMillis)
            putInt(DeliveryAvailabilityFragment.ARG_RECOMMENDED_CAPACITY, recommendedCapacity)
            putInt(DeliveryAvailabilityFragment.ARG_RECOMMENDED_BOOKED, recommendedBooked)
        }
        (activity as? MainActivity)?.showDeliveryAvailability(args)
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

    private fun findRecommendedDate(startDate: Calendar, requiredMinutes: Int): Calendar {
        val candidate = (startDate.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        repeat(90) {
            if (capacityUntil(candidate) - bookedWorkloadUntil(candidate) >= requiredMinutes) return candidate
            candidate.add(Calendar.DAY_OF_MONTH, 1)
        }
        return candidate
    }

    private fun saveOrder(customer: TailorCustomer, subtotal: Long, discount: Long, total: Long, advance: Long) {
        val due = (total - advance).coerceAtLeast(0L)
        val orderDescription = garments.joinToString(", ") { "${it.quantity} ${it.name.trim()}" }
        LocalOrderStore.addOrder(
            context = requireContext(),
            customerName = customer.name,
            phoneNumber = customer.phoneNumber,
            itemDescription = orderDescription,
            dueDate = selectedDate,
            totalAmount = total,
            dueAmount = due,
            subtotalAmount = subtotal,
            discountAmount = discount,
            advancePayment = advance,
            paymentMethod = paymentMethod,
            priority = priority,
            manualSlipNumber = binding.manualSlipInput.text?.toString().orEmpty(),
            fabricDesignDetails = binding.fabricDetailsInput.text?.toString().orEmpty(),
            estimatedWorkloadMinutes = workloadMinutes(),
            customerId = customer.id,
            measurementSnapshot = if (useMeasurements) savedMeasurements?.toSnapshotJson().orEmpty() else "",
            garments = garments.map { OrderGarment(it.name.trim(), it.quantity, it.unitPrice, it.hoursPerPiece) }
        )
        LocalCustomerStore.recordOrder(requireContext(), customer.id, due)
        Toast.makeText(requireContext(), R.string.order_saved, Toast.LENGTH_SHORT).show()
        (activity as? MainActivity)?.showTab(MainTab.ORDERS)
    }

    private fun subtotalAmount(): Long = garments.sumOf { it.unitPrice * it.quantity }

    private fun workloadMinutes(): Int = garments.sumOf { it.quantity * it.hoursPerPiece * 60 }

    private fun formatDuration(minutes: Int): String {
        val hours = minutes / 60
        val remaining = minutes % 60
        return when {
            hours > 0 && remaining > 0 -> getString(R.string.hours_minutes_value, hours, remaining)
            hours > 0 -> getString(R.string.hours_value, hours)
            else -> getString(R.string.minutes_value, remaining)
        }
    }

    private fun formatAmount(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount)

    private fun displayDate(isoDate: String): String = runCatching {
        val parsed = isoDateFormat.parse(isoDate) ?: return isoDate
        displayDateFormat.format(parsed)
    }.getOrDefault(isoDate)

    private fun parseDate(isoDate: String): Calendar? = runCatching {
        val parsed = isoDateFormat.parse(isoDate) ?: return null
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

    private fun initials(name: String): String = name.trim().split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

    private fun simpleTextWatcher(onChanged: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = onChanged(s?.toString().orEmpty())
        override fun afterTextChanged(s: Editable?) = Unit
    }

    private fun returnToOrders() {
        (activity as? MainActivity)?.showTab(MainTab.ORDERS)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private data class GarmentDraft(
        val key: Int,
        var name: String,
        var quantity: Int,
        var unitPrice: Long,
        val hoursPerPiece: Int = 3
    )

    private companion object {
        const val PRIORITY_NORMAL = "NORMAL"
        const val PRIORITY_URGENT = "URGENT"
    }
}
