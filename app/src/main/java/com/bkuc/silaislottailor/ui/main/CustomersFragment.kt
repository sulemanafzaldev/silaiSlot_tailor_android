package com.bkuc.silaislottailor.ui.main

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.core.content.ContextCompat
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.LocalCustomerStore
import com.bkuc.silaislottailor.data.TailorCustomer
import com.bkuc.silaislottailor.databinding.DialogNewCustomerBinding
import com.bkuc.silaislottailor.databinding.FragmentCustomersBinding
import com.bkuc.silaislottailor.databinding.ItemCustomerBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.NumberFormat
import java.util.Locale

class CustomersFragment : Fragment() {
    private var _binding: FragmentCustomersBinding? = null
    private val binding get() = checkNotNull(_binding)

    private var selectedFilter = CustomerFilter.ALL
    private var sortByNameAscending: Boolean? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCustomersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bindListeners()
        renderCustomers()
    }

    private fun bindListeners() {
        binding.filterButton.setOnClickListener { showFilterMenu() }
        binding.sortButton.setOnClickListener {
            sortByNameAscending = sortByNameAscending?.not() ?: true
            binding.sortButton.contentDescription = getString(
                if (sortByNameAscending == true) R.string.customer_sort_name_ascending else R.string.customer_sort_name_descending
            )
            renderCustomers()
        }
        binding.addCustomerButton.setOnClickListener { showAddCustomerDialog() }
        binding.clearSearchButton.setOnClickListener { binding.searchInput.text?.clear() }
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.clearSearchButton.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                renderCustomers()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun renderCustomers() {
        val allCustomers = LocalCustomerStore.getCustomers(requireContext())
        val query = binding.searchInput.text?.toString()?.trim()?.lowercase(Locale.getDefault()).orEmpty()
        var customers = when (selectedFilter) {
            CustomerFilter.ALL -> allCustomers
            CustomerFilter.WITH_BALANCE -> allCustomers.filter { it.balanceDue > 0 }
            CustomerFilter.PAID -> allCustomers.filter { it.balanceDue <= 0 }
        }
        if (query.isNotEmpty()) {
            customers = customers.filter { customer ->
                customer.name.lowercase(Locale.getDefault()).contains(query) ||
                    customer.phoneNumber.lowercase(Locale.getDefault()).contains(query)
            }
        }
        sortByNameAscending?.let { ascending ->
            customers = if (ascending) customers.sortedBy { it.name.lowercase(Locale.getDefault()) }
            else customers.sortedByDescending { it.name.lowercase(Locale.getDefault()) }
        }

        binding.customerTotalCount.text = allCustomers.size.toString()
        binding.pendingPaymentCount.text = allCustomers.count { it.balanceDue > 0 }.toString()
        binding.customersListContainer.removeAllViews()
        binding.emptyState.visibility = if (customers.isEmpty()) View.VISIBLE else View.GONE
        customers.forEach { customer ->
            val item = ItemCustomerBinding.inflate(layoutInflater, binding.customersListContainer, false)
            bindCustomer(item, customer)
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._5sdp)
            }
            binding.customersListContainer.addView(item.root, params)
        }
    }

    private fun bindCustomer(item: ItemCustomerBinding, customer: TailorCustomer) {
        item.customerName.text = customer.name
        item.customerPhone.text = customer.phoneNumber.ifBlank { "—" }
        item.customerInitials.text = initials(customer.name)
        item.customerOrderCount.text = getString(R.string.customer_orders_count, customer.orderCount)

        val avatarOptions = listOf(
            R.drawable.bg_customer_avatar_teal to R.color.splash_teal,
            R.drawable.bg_customer_avatar_green to R.color.dashboard_ready_icon,
            R.drawable.bg_customer_avatar_orange to R.color.dashboard_delivery_icon,
            R.drawable.bg_customer_avatar_pink to R.color.dashboard_payment_icon
        )
        val avatar = avatarOptions[(customer.id.hashCode() and Int.MAX_VALUE) % avatarOptions.size]
        item.customerInitials.setBackgroundResource(avatar.first)
        item.customerInitials.setTextColor(ContextCompat.getColor(requireContext(), avatar.second))

        if (customer.balanceDue > 0) {
            item.customerBalanceStatus.text = getString(R.string.customer_due_amount, formatAmount(customer.balanceDue))
            item.customerBalanceStatus.setBackgroundResource(R.drawable.bg_order_status_pending)
            item.customerBalanceStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.dashboard_delivery_icon))
        } else {
            item.customerBalanceStatus.setText(R.string.customer_paid)
            item.customerBalanceStatus.setBackgroundResource(R.drawable.bg_order_status_ready)
            item.customerBalanceStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.dashboard_ready_icon))
        }

        item.callCustomerButton.setOnClickListener { callCustomer(customer) }
        item.customerDetailsButton.setOnClickListener { showCustomerDetails(customer) }
        item.customerOrdersButton.setOnClickListener {
            (activity as? MainActivity)?.showCustomerOrders(customer.name)
        }
        item.root.setOnClickListener { showCustomerDetails(customer) }
    }

    private fun showFilterMenu() {
        PopupMenu(requireContext(), binding.filterButton).apply {
            menu.add(0, FILTER_ALL, 0, getString(R.string.all_customers_filter))
            menu.add(0, FILTER_BALANCE, 1, getString(R.string.customers_with_balance_filter))
            menu.add(0, FILTER_PAID, 2, getString(R.string.fully_paid_filter))
            setOnMenuItemClickListener { item ->
                selectedFilter = when (item.itemId) {
                    FILTER_BALANCE -> CustomerFilter.WITH_BALANCE
                    FILTER_PAID -> CustomerFilter.PAID
                    else -> CustomerFilter.ALL
                }
                renderCustomers()
                true
            }
            show()
        }
    }

    private fun callCustomer(customer: TailorCustomer) {
        val digits = customer.phoneNumber.filter { it.isDigit() }
        if (digits.length < MIN_PHONE_DIGITS) {
            Toast.makeText(requireContext(), R.string.customer_phone_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")))
    }

    private fun showCustomerDetails(customer: TailorCustomer) {
        val phone = customer.phoneNumber.ifBlank { getString(R.string.customer_phone_unavailable) }
        val details = listOf(
            getString(R.string.customer_details_phone, phone),
            getString(R.string.customer_details_orders, customer.orderCount),
            getString(R.string.customer_details_balance, formatAmount(customer.balanceDue))
        ).joinToString("\n")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(customer.name)
            .setMessage(details)
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun showAddCustomerDialog() {
        val form = DialogNewCustomerBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.add_customer_title)
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save_customer, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = form.customerNameInput.text?.toString()?.trim().orEmpty()
                val phone = form.customerPhoneInput.text?.toString()?.trim().orEmpty()
                form.customerNameInput.error = null
                if (name.isEmpty()) {
                    form.customerNameInput.error = getString(R.string.customer_name_required)
                    return@setOnClickListener
                }
                LocalCustomerStore.addCustomer(requireContext(), name, phone)
                selectedFilter = CustomerFilter.ALL
                binding.searchInput.text?.clear()
                renderCustomers()
                dialog.dismiss()
                Toast.makeText(requireContext(), R.string.customer_saved, Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun initials(name: String): String = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

    private fun formatAmount(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount)

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private enum class CustomerFilter { ALL, WITH_BALANCE, PAID }

    private companion object {
        const val FILTER_ALL = 31
        const val FILTER_BALANCE = 32
        const val FILTER_PAID = 33
        const val MIN_PHONE_DIGITS = 7
    }
}
