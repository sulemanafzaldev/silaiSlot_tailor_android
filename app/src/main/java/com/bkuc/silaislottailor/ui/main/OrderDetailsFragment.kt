package com.bkuc.silaislottailor.ui.main

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.LocalCustomerStore
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.TailorOrder
import com.bkuc.silaislottailor.databinding.DialogEditOrderBinding
import com.bkuc.silaislottailor.databinding.FragmentOrderDetailsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class OrderDetailsFragment : Fragment() {
    private var _binding: FragmentOrderDetailsBinding? = null
    private val binding get() = checkNotNull(_binding)
    private var order: TailorOrder? = null
    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    private val displayDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOrderDetailsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        order = LocalOrderStore.getOrders(requireContext()).firstOrNull { it.id == requireArguments().getString(ARG_ORDER_ID) }
        if (order == null) {
            Toast.makeText(requireContext(), R.string.order_not_found, Toast.LENGTH_SHORT).show()
            (activity as? MainActivity)?.returnFromOrderDetails()
            return
        }
        bindListeners()
        renderOrder()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) reloadOrder()
    }

    private fun bindListeners() {
        binding.backButton.setOnClickListener { (activity as? MainActivity)?.returnFromOrderDetails() }
        binding.editButton.setOnClickListener { showEditOrderDialog() }
        binding.moreButton.setOnClickListener { showMoreMenu() }
        binding.changeDeliveryDateButton.setOnClickListener { chooseDeliveryDate() }
        binding.updateStatusButton.setOnClickListener { showStatusMenu(binding.updateStatusButton) }
        binding.callCustomerButton.setOnClickListener { callCustomer() }
        binding.customerProfileButton.setOnClickListener { showCustomerProfile() }
        binding.viewMeasurementsButton.setOnClickListener { showMeasurements() }
        binding.recordPaymentButton.setOnClickListener {
            order?.let { current -> (activity as? MainActivity)?.showRecordPayment(current.id) }
        }
        binding.generateReceiptButton.setOnClickListener { shareOrder(isReceipt = true) }
        binding.shareDetailsButton.setOnClickListener { shareOrder(isReceipt = false) }
        binding.editOrderAction.setOnClickListener { showEditOrderDialog() }
        binding.viewHistoryButton.setOnClickListener { openCustomerOrders() }
    }

    private fun renderOrder() {
        val current = order ?: return
        binding.orderIdValue.text = current.id
        binding.statusBadge.setText(statusLabel(current.status))
        binding.statusBadge.setBackgroundResource(statusBackground(current.status))
        binding.statusBadge.setTextColor(ContextCompat.getColor(requireContext(), statusColor(current.status)))
        binding.orderDateValue.text = displayDate(current.createdAt)
        binding.deliveryDateValue.text = displayDate(current.dueDate)
        binding.customerName.text = current.customerName
        binding.customerPhone.text = current.phoneNumber.ifBlank { "—" }
        binding.customerInitials.text = initials(current.customerName)

        renderProgress(current.status)
        renderGarments(current)
        renderPayments(current)
        val instructions = current.fabricDesignDetails.trim()
        binding.fabricReferenceValue.text = buildString {
            append(getString(R.string.order_fabric_reference))
            append("\n")
            append(getString(R.string.order_no_fabric_reference))
        }
        binding.specialInstructionsValue.text = buildString {
            append(getString(R.string.order_special_instructions))
            append("\n")
            append(instructions.ifBlank { getString(R.string.order_no_special_instructions) })
        }
        binding.recordPaymentButton.isEnabled = current.dueAmount > 0L
        binding.recordPaymentButton.alpha = if (current.dueAmount > 0L) 1f else 0.55f
    }

    private fun renderProgress(status: String) {
        val stages = listOf(
            binding.stagePendingIcon to binding.stagePendingLabel,
            binding.stageCuttingIcon to binding.stageCuttingLabel,
            binding.stageStitchingIcon to binding.stageStitchingLabel,
            binding.stageReadyIcon to binding.stageReadyLabel,
            binding.stageDeliveredIcon to binding.stageDeliveredLabel
        )
        val activeIndex = when (status) {
            LocalOrderStore.STATUS_DELIVERED -> 4
            LocalOrderStore.STATUS_READY -> 3
            LocalOrderStore.STATUS_IN_PROGRESS, LocalOrderStore.STATUS_OVERDUE -> 2
            else -> 0
        }
        stages.forEachIndexed { index, (icon, label) ->
            val active = index <= activeIndex
            icon.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ContextCompat.getColor(requireContext(), if (active) R.color.splash_teal else R.color.white))
                if (!active) setStroke(
                    resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._1sdp).coerceAtLeast(1),
                    ContextCompat.getColor(requireContext(), R.color.welcome_border)
                )
            }
            icon.text = if (index < activeIndex) "✓" else "•"
            icon.setTextColor(ContextCompat.getColor(requireContext(), if (active) R.color.white else R.color.welcome_secondary_text))
            label.setTextColor(ContextCompat.getColor(requireContext(), if (active) R.color.splash_teal else R.color.welcome_secondary_text))
            label.setTypeface(null, if (index == activeIndex) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun renderGarments(current: TailorOrder) {
        val garments = current.garments
        val descriptionQuantity = Regex("^(\\d+)").find(current.itemDescription.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
        val quantity = garments.sumOf { it.quantity }.takeIf { it > 0 } ?: descriptionQuantity ?: 1
        val estimatedMinutes = garments.sumOf { it.quantity * it.hoursPerPiece * 60 }
            .takeIf { it > 0 } ?: current.estimatedWorkloadMinutes
        val remainingMinutes = if (current.status == LocalOrderStore.STATUS_READY || current.status == LocalOrderStore.STATUS_DELIVERED) {
            0
        } else current.estimatedWorkloadMinutes.takeIf { it > 0 } ?: estimatedMinutes
        val itemName = current.itemDescription.ifBlank { garments.joinToString(", ") { it.name } }
        binding.garmentSummary.text = getString(
            R.string.order_garment_summary,
            itemName,
            quantity,
            formatDuration(estimatedMinutes)
        )
        val unitPrice = garments.firstOrNull()?.unitPrice ?: (current.totalAmount / quantity.coerceAtLeast(1))
        binding.pricePerSuitValue.text = getString(R.string.order_price_per_suit, formatAmount(unitPrice))
        binding.estimatedTimeValue.text = formatDuration(estimatedMinutes)
        binding.remainingWorkValue.text = formatDuration(remainingMinutes)
        binding.viewMeasurementsButton.visibility = if (current.measurementSnapshot.isBlank()) View.GONE else View.VISIBLE
    }

    private fun renderPayments(current: TailorOrder) {
        val paid = current.advancePayment.coerceAtLeast(0L)
        val outstanding = current.dueAmount.coerceAtLeast(0L)
        val status = when {
            outstanding <= 0L -> R.string.order_payment_paid
            paid > 0L -> R.string.order_payment_partial
            else -> R.string.order_payment_unpaid
        }
        binding.paymentStatusBadge.setText(status)
        val (paymentBackground, paymentColor) = when {
            outstanding <= 0L -> R.drawable.bg_order_status_ready to R.color.dashboard_ready_icon
            paid > 0L -> R.drawable.bg_dashboard_stat_delivery to R.color.dashboard_delivery_icon
            else -> R.drawable.bg_order_status_pending to R.color.feature_payments_icon
        }
        binding.paymentStatusBadge.setBackgroundResource(paymentBackground)
        binding.paymentStatusBadge.setTextColor(ContextCompat.getColor(requireContext(), paymentColor))
        binding.totalAmountValue.text = currency(current.totalAmount)
        binding.amountPaidValue.text = currency(paid)
        binding.outstandingBalanceValue.text = currency(outstanding)
    }

    private fun chooseDeliveryDate() {
        val current = parseDate(order?.dueDate) ?: Calendar.getInstance()
        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                val selected = Calendar.getInstance().apply { set(year, month, day, 12, 0, 0) }
                val date = isoDateFormat.format(selected.time)
                val currentOrder = order
                if (currentOrder != null && LocalOrderStore.updateDeliveryDate(requireContext(), currentOrder.id, date)) {
                    order = currentOrder.copy(dueDate = date)
                    renderOrder()
                    Toast.makeText(requireContext(), R.string.order_date_updated, Toast.LENGTH_SHORT).show()
                }
            },
            current.get(Calendar.YEAR),
            current.get(Calendar.MONTH),
            current.get(Calendar.DAY_OF_MONTH)
        ).apply { datePicker.minDate = startOfToday().timeInMillis }.show()
    }

    private fun showStatusMenu(anchor: View) {
        val current = order ?: return
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, STATUS_PENDING, 0, getString(R.string.order_status_pending))
            menu.add(0, STATUS_IN_PROGRESS, 1, getString(R.string.order_status_in_progress))
            menu.add(0, STATUS_READY, 2, getString(R.string.order_status_ready))
            menu.add(0, STATUS_DELIVERED, 3, getString(R.string.order_status_delivered))
            setOnMenuItemClickListener { item ->
                val status = when (item.itemId) {
                    STATUS_IN_PROGRESS -> LocalOrderStore.STATUS_IN_PROGRESS
                    STATUS_READY -> LocalOrderStore.STATUS_READY
                    STATUS_DELIVERED -> LocalOrderStore.STATUS_DELIVERED
                    else -> LocalOrderStore.STATUS_PENDING
                }
                LocalOrderStore.updateStatus(requireContext(), current.id, status)
                reloadOrder()
                true
            }
            show()
        }
    }

    private fun showMoreMenu() {
        val current = order ?: return
        PopupMenu(requireContext(), binding.moreButton).apply {
            menu.add(0, ACTION_SHARE, 0, getString(R.string.order_share_details))
            menu.add(0, ACTION_DELETE, 1, getString(R.string.delete))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    ACTION_SHARE -> shareOrder(isReceipt = false)
                    ACTION_DELETE -> confirmDelete(current)
                }
                true
            }
            show()
        }
    }

    private fun confirmDelete(current: TailorOrder) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_order_title)
            .setMessage(R.string.delete_order_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                LocalOrderStore.deleteOrder(requireContext(), current.id)
                (activity as? MainActivity)?.returnFromOrderDetails()
            }
            .show()
    }

    private fun showEditOrderDialog() {
        val current = order ?: return
        val form = DialogEditOrderBinding.inflate(layoutInflater)
        form.customerNameInput.setText(current.customerName)
        form.garmentDetailsInput.setText(current.itemDescription)
        form.specialInstructionsInput.setText(current.fabricDesignDetails)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.order_edit_title)
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = form.customerNameInput.text?.toString()?.trim().orEmpty()
                val details = form.garmentDetailsInput.text?.toString()?.trim().orEmpty()
                if (name.isBlank() || details.isBlank()) {
                    if (name.isBlank()) form.customerNameInput.error = getString(R.string.customer_name_required)
                    if (details.isBlank()) form.garmentDetailsInput.error = getString(R.string.order_garment_required)
                    return@setOnClickListener
                }
                val updated = current.copy(
                    customerName = name,
                    itemDescription = details,
                    fabricDesignDetails = form.specialInstructionsInput.text?.toString()?.trim().orEmpty()
                )
                if (LocalOrderStore.updateOrder(requireContext(), updated)) {
                    order = updated
                    dialog.dismiss()
                    renderOrder()
                    Toast.makeText(requireContext(), R.string.order_details_updated, Toast.LENGTH_SHORT).show()
                }
            }
        }
        dialog.show()
    }

    private fun showMeasurements() {
        val snapshot = order?.measurementSnapshot.orEmpty()
        if (snapshot.isBlank()) return
        val json = runCatching { JSONObject(snapshot) }.getOrNull() ?: return
        val lines = listOf(
            R.string.chest_measurement to "chest",
            R.string.waist_measurement to "waist",
            R.string.hip_measurement to "hip",
            R.string.shoulder_measurement to "shoulder",
            R.string.sleeve_measurement to "sleeve",
            R.string.length_measurement to "length"
        ).map { (label, key) -> "${getString(label)}: ${json.optString(key)}" }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.review_measurements_title)
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun shareOrder(isReceipt: Boolean) {
        val current = order ?: return
        val due = current.dueAmount.coerceAtLeast(0L)
        val body = buildString {
            appendLine(getString(if (isReceipt) R.string.order_receipt_subject else R.string.order_share_subject))
            appendLine("${getString(R.string.order_id_label)}: ${current.id}")
            appendLine("${getString(R.string.customer_section_title)}: ${current.customerName}")
            appendLine("${getString(R.string.garments_title)}: ${current.itemDescription}")
            appendLine("${getString(R.string.delivery_date_label)}: ${displayDate(current.dueDate)}")
            appendLine("${getString(R.string.total_amount_label)}: ${currency(current.totalAmount)}")
            appendLine("${getString(R.string.order_amount_paid)}: ${currency(current.advancePayment)}")
            append("${getString(R.string.order_outstanding_balance)}: ${currency(due)}")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(if (isReceipt) R.string.order_receipt_subject else R.string.order_share_subject))
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.order_share_details)))
    }

    private fun callCustomer() {
        val phone = order?.phoneNumber.orEmpty().trim()
        if (phone.isBlank() || phone == "—") return
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}"))) }
    }

    private fun openCustomerOrders() {
        order?.customerName?.takeIf { it.isNotBlank() }?.let { name ->
            (activity as? MainActivity)?.showCustomerOrders(name)
        }
    }

    private fun showCustomerProfile() {
        val current = order ?: return
        val customer = LocalCustomerStore.getCustomers(requireContext()).firstOrNull { it.id == current.customerId }
        val phone = customer?.phoneNumber?.ifBlank { current.phoneNumber } ?: current.phoneNumber
        val orderCount = customer?.orderCount ?: LocalOrderStore.getOrders(requireContext())
            .count { it.customerId == current.customerId || it.customerName == current.customerName }
        val balance = customer?.balanceDue ?: current.dueAmount
        val message = listOf(
            getString(R.string.customer_details_phone, phone.ifBlank { "—" }),
            getString(R.string.customer_details_orders, orderCount),
            getString(R.string.customer_details_balance, formatAmount(balance))
        ).joinToString("\n")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(current.customerName)
            .setMessage(message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.order_view_history) { _, _ -> openCustomerOrders() }
            .show()
    }

    private fun reloadOrder() {
        order = order?.id?.let { id -> LocalOrderStore.getOrders(requireContext()).firstOrNull { it.id == id } }
        if (order == null) (activity as? MainActivity)?.returnFromOrderDetails() else renderOrder()
    }

    private fun statusLabel(status: String): Int = when (status) {
        LocalOrderStore.STATUS_IN_PROGRESS -> R.string.order_stage_stitching
        LocalOrderStore.STATUS_READY -> R.string.order_status_ready
        LocalOrderStore.STATUS_OVERDUE -> R.string.order_status_overdue
        LocalOrderStore.STATUS_DELIVERED -> R.string.order_status_delivered
        else -> R.string.order_status_pending
    }

    private fun statusBackground(status: String): Int = when (status) {
        LocalOrderStore.STATUS_IN_PROGRESS -> R.drawable.bg_order_status_progress
        LocalOrderStore.STATUS_READY -> R.drawable.bg_order_status_ready
        LocalOrderStore.STATUS_OVERDUE -> R.drawable.bg_order_status_overdue
        LocalOrderStore.STATUS_DELIVERED -> R.drawable.bg_order_status_delivered
        else -> R.drawable.bg_order_status_pending
    }

    private fun statusColor(status: String): Int = when (status) {
        LocalOrderStore.STATUS_IN_PROGRESS -> R.color.feature_delivery_icon
        LocalOrderStore.STATUS_READY -> R.color.dashboard_ready_icon
        LocalOrderStore.STATUS_OVERDUE -> R.color.dashboard_payment_icon
        LocalOrderStore.STATUS_DELIVERED -> R.color.welcome_secondary_text
        else -> R.color.feature_payments_icon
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

    private fun displayDate(value: String): String = runCatching {
        val parsed = isoDateFormat.parse(value) ?: return value
        displayDateFormat.format(parsed)
    }.getOrDefault(value)

    private fun parseDate(value: String?): Calendar? = runCatching {
        val parsed = isoDateFormat.parse(value ?: return null) ?: return null
        Calendar.getInstance().apply { time = parsed }
    }.getOrNull()

    private fun startOfToday(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun initials(name: String): String = name.trim().split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val ARG_ORDER_ID = "order_details_order_id"
        private const val STATUS_PENDING = 1
        private const val STATUS_IN_PROGRESS = 2
        private const val STATUS_READY = 3
        private const val STATUS_DELIVERED = 4
        private const val ACTION_SHARE = 11
        private const val ACTION_DELETE = 12

        fun newInstance(orderId: String) = OrderDetailsFragment().apply {
            arguments = Bundle().apply { putString(ARG_ORDER_ID, orderId) }
        }
    }
}
