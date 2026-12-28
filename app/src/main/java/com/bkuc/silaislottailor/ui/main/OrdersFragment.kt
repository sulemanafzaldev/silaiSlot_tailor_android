package com.bkuc.silaislottailor.ui.main

import android.app.DatePickerDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.core.content.ContextCompat
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.TailorOrder
import com.bkuc.silaislottailor.databinding.DialogNewOrderBinding
import com.bkuc.silaislottailor.databinding.FragmentOrdersBinding
import com.bkuc.silaislottailor.databinding.ItemOrderBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class OrdersFragment : Fragment() {
    private var _binding: FragmentOrdersBinding? = null
    private val binding get() = checkNotNull(_binding)

    private var selectedStatus: String? = null
    private var dueDateAscending: Boolean? = null
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    private val displayDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOrdersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bindListeners()
        renderOrders()
    }

    private fun bindListeners() {
        binding.filterAll.setOnClickListener { setStatusFilter(null) }
        binding.filterPending.setOnClickListener { setStatusFilter(LocalOrderStore.STATUS_PENDING) }
        binding.filterInProgress.setOnClickListener { setStatusFilter(LocalOrderStore.STATUS_IN_PROGRESS) }
        binding.filterReady.setOnClickListener { setStatusFilter(LocalOrderStore.STATUS_READY) }
        binding.filterButton.setOnClickListener { showFilterMenu() }
        binding.sortButton.setOnClickListener {
            dueDateAscending = dueDateAscending?.not() ?: true
            binding.sortButton.contentDescription = getString(
                if (dueDateAscending == true) R.string.order_sort_ascending else R.string.order_sort_descending
            )
            renderOrders()
        }
        binding.newOrderButton.setOnClickListener { showNewOrderDialog() }
        binding.clearSearchButton.setOnClickListener { binding.searchInput.text?.clear() }
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.clearSearchButton.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                renderOrders()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun setStatusFilter(status: String?) {
        selectedStatus = status
        renderFilterChips()
        renderOrders()
    }

    private fun renderFilterChips() {
        val chips = listOf(
            binding.filterAll to null,
            binding.filterPending to LocalOrderStore.STATUS_PENDING,
            binding.filterInProgress to LocalOrderStore.STATUS_IN_PROGRESS,
            binding.filterReady to LocalOrderStore.STATUS_READY
        )
        chips.forEach { (chip, status) ->
            val active = selectedStatus == status
            chip.setBackgroundResource(if (active) R.drawable.bg_measurement_selected else R.drawable.bg_measurement_unselected)
            chip.setTextColor(ContextCompat.getColor(requireContext(), if (active) R.color.white else R.color.welcome_heading))
        }
    }

    private fun renderOrders() {
        val query = binding.searchInput.text?.toString()?.trim()?.lowercase(Locale.getDefault()).orEmpty()
        var orders = LocalOrderStore.getOrders(requireContext())
        if (selectedStatus != null) orders = orders.filter { it.status == selectedStatus }
        if (query.isNotEmpty()) {
            orders = orders.filter { order ->
                order.customerName.lowercase(Locale.getDefault()).contains(query) ||
                    order.id.lowercase(Locale.getDefault()).contains(query) ||
                    order.phoneNumber.lowercase(Locale.getDefault()).contains(query) ||
                    order.itemDescription.lowercase(Locale.getDefault()).contains(query)
            }
        }
        dueDateAscending?.let { ascending ->
            orders = if (ascending) orders.sortedBy { it.dueDate } else orders.sortedByDescending { it.dueDate }
        }

        binding.ordersListContainer.removeAllViews()
        binding.emptyState.visibility = if (orders.isEmpty()) View.VISIBLE else View.GONE
        orders.forEach { order ->
            val itemBinding = ItemOrderBinding.inflate(layoutInflater, binding.ordersListContainer, false)
            bindOrderRow(itemBinding, order)
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._5sdp)
            }
            binding.ordersListContainer.addView(itemBinding.root, params)
        }
        renderFilterChips()
    }

    private fun bindOrderRow(item: ItemOrderBinding, order: TailorOrder) {
        item.customerName.text = order.customerName
        item.orderDescription.text = "${order.id} · ${order.itemDescription}"
        item.dueDate.text = displayDate(order.dueDate)
        item.totalAmount.text = getString(R.string.order_total_amount, formatAmount(order.totalAmount))
        if (order.dueAmount <= 0L) {
            item.dueAmount.text = getString(R.string.order_paid)
            item.dueAmount.setTextColor(ContextCompat.getColor(requireContext(), R.color.dashboard_ready_icon))
        } else {
            item.dueAmount.text = getString(R.string.order_due_amount, formatAmount(order.dueAmount))
            item.dueAmount.setTextColor(ContextCompat.getColor(requireContext(), R.color.dashboard_payment_icon))
        }

        val (label, background, color) = when (order.status) {
            LocalOrderStore.STATUS_IN_PROGRESS -> Triple(R.string.order_status_in_progress, R.drawable.bg_order_status_progress, R.color.feature_delivery_icon)
            LocalOrderStore.STATUS_READY -> Triple(R.string.order_status_ready, R.drawable.bg_order_status_ready, R.color.dashboard_ready_icon)
            LocalOrderStore.STATUS_OVERDUE -> Triple(R.string.order_status_overdue, R.drawable.bg_order_status_overdue, R.color.dashboard_payment_icon)
            LocalOrderStore.STATUS_DELIVERED -> Triple(R.string.order_status_delivered, R.drawable.bg_order_status_delivered, R.color.welcome_secondary_text)
            else -> Triple(R.string.order_status_pending, R.drawable.bg_order_status_pending, R.color.feature_payments_icon)
        }
        item.orderStatus.setText(label)
        item.orderStatus.setBackgroundResource(background)
        item.orderStatus.setTextColor(ContextCompat.getColor(requireContext(), color))
        item.moreButton.setOnClickListener { showOrderActions(item.moreButton, order) }
        item.root.setOnClickListener { showOrderDetails(order) }
    }

    private fun showFilterMenu() {
        val popup = PopupMenu(requireContext(), binding.filterButton)
        popup.menu.add(0, MENU_ALL, 0, getString(R.string.all_orders_filter))
        popup.menu.add(0, MENU_PENDING, 1, getString(R.string.pending_filter))
        popup.menu.add(0, MENU_PROGRESS, 2, getString(R.string.in_progress_filter))
        popup.menu.add(0, MENU_READY, 3, getString(R.string.ready_filter))
        popup.menu.add(0, MENU_OVERDUE, 4, getString(R.string.overdue_filter))
        popup.menu.add(0, MENU_DELIVERED, 5, getString(R.string.delivered_filter))
        popup.setOnMenuItemClickListener { item ->
            setStatusFilter(when (item.itemId) {
                MENU_PENDING -> LocalOrderStore.STATUS_PENDING
                MENU_PROGRESS -> LocalOrderStore.STATUS_IN_PROGRESS
                MENU_READY -> LocalOrderStore.STATUS_READY
                MENU_OVERDUE -> LocalOrderStore.STATUS_OVERDUE
                MENU_DELIVERED -> LocalOrderStore.STATUS_DELIVERED
                else -> null
            })
            true
        }
        popup.show()
    }

    private fun showOrderActions(anchor: View, order: TailorOrder) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, ACTION_MARK_READY, 0, getString(R.string.order_action_mark_ready))
            menu.add(0, ACTION_MARK_DELIVERED, 1, getString(R.string.order_action_mark_delivered))
            menu.add(0, ACTION_DELETE, 2, getString(R.string.order_action_delete))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    ACTION_MARK_READY -> updateStatus(order, LocalOrderStore.STATUS_READY)
                    ACTION_MARK_DELIVERED -> updateStatus(order, LocalOrderStore.STATUS_DELIVERED)
                    ACTION_DELETE -> confirmDelete(order)
                }
                true
            }
            show()
        }
    }

    private fun updateStatus(order: TailorOrder, status: String) {
        LocalOrderStore.updateStatus(requireContext(), order.id, status)
        renderOrders()
    }

    private fun confirmDelete(order: TailorOrder) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_order_title)
            .setMessage(R.string.delete_order_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                LocalOrderStore.deleteOrder(requireContext(), order.id)
                renderOrders()
            }
            .show()
    }

    private fun showOrderDetails(order: TailorOrder) {
        val details = buildString {
            append(order.id)
            append("\n")
            append(order.itemDescription)
            append("\n")
            append(getString(R.string.order_total_amount, formatAmount(order.totalAmount)))
            append("\n")
            append(if (order.dueAmount == 0L) getString(R.string.order_paid) else getString(R.string.order_due_amount, formatAmount(order.dueAmount)))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(order.customerName)
            .setMessage(details)
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun showNewOrderDialog() {
        val form = DialogNewOrderBinding.inflate(layoutInflater)
        var selectedDate = dateFormat.format(Calendar.getInstance().time)
        form.dueDateInput.setText(displayDate(selectedDate))
        form.dueDateInput.setOnClickListener {
            val current = parseDate(selectedDate) ?: Calendar.getInstance()
            DatePickerDialog(
                requireContext(),
                { _, year, month, dayOfMonth ->
                    val picked = Calendar.getInstance().apply { set(year, month, dayOfMonth, 12, 0, 0) }
                    selectedDate = dateFormat.format(picked.time)
                    form.dueDateInput.setText(displayDate(selectedDate))
                },
                current.get(Calendar.YEAR),
                current.get(Calendar.MONTH),
                current.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.new_order_title)
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save_order, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val customer = form.customerNameInput.text?.toString()?.trim().orEmpty()
                val phone = form.phoneInput.text?.toString()?.trim().orEmpty()
                val description = form.itemDescriptionInput.text?.toString()?.trim().orEmpty()
                val total = form.totalAmountInput.text?.toString()?.trim()?.toLongOrNull()
                val dueText = form.dueAmountInput.text?.toString()?.trim().orEmpty()
                val due = if (dueText.isEmpty()) total else dueText.toLongOrNull()

                form.customerNameInput.error = null
                form.itemDescriptionInput.error = null
                form.totalAmountInput.error = null
                form.dueAmountInput.error = null

                when {
                    customer.isEmpty() -> form.customerNameInput.error = getString(R.string.order_customer_required)
                    description.isEmpty() -> form.itemDescriptionInput.error = getString(R.string.order_item_required)
                    total == null || total <= 0L -> form.totalAmountInput.error = getString(R.string.order_total_required)
                    due == null || due < 0L || due > total -> form.dueAmountInput.error = getString(R.string.order_due_invalid)
                    else -> {
                        LocalOrderStore.addOrder(requireContext(), customer, phone, description, selectedDate, total, due)
                        selectedStatus = null
                        binding.searchInput.text?.clear()
                        renderOrders()
                        dialog.dismiss()
                        Toast.makeText(requireContext(), R.string.order_saved, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun displayDate(isoDate: String): String = runCatching {
        val parsed = dateFormat.parse(isoDate) ?: return isoDate
        displayDateFormat.format(parsed)
    }.getOrDefault(isoDate)

    private fun parseDate(isoDate: String): Calendar? = runCatching {
        val parsed = dateFormat.parse(isoDate) ?: return null
        Calendar.getInstance().apply { time = parsed }
    }.getOrNull()

    private fun formatAmount(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount)

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val MENU_ALL = 10
        const val MENU_PENDING = 11
        const val MENU_PROGRESS = 12
        const val MENU_READY = 13
        const val MENU_OVERDUE = 14
        const val MENU_DELIVERED = 15
        const val ACTION_MARK_READY = 21
        const val ACTION_MARK_DELIVERED = 22
        const val ACTION_DELETE = 23
    }
}
