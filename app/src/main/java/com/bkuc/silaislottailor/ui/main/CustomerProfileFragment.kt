package com.bkuc.silaislottailor.ui.main

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.CustomerMeasurements
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.data.database.CustomerEntity
import com.bkuc.silaislottailor.data.database.MeasurementEntity
import com.bkuc.silaislottailor.data.database.OrderEntity
import com.bkuc.silaislottailor.data.database.PaymentEntity
import com.bkuc.silaislottailor.data.repository.CustomerRepository
import com.bkuc.silaislottailor.data.repository.NewCustomerDetails
import com.bkuc.silaislottailor.databinding.DialogCustomerProfileEditBinding
import com.bkuc.silaislottailor.databinding.DialogMeasurementsBinding
import com.bkuc.silaislottailor.databinding.FragmentCustomerProfileBinding
import com.bkuc.silaislottailor.databinding.ItemCustomerMeasurementBinding
import com.bkuc.silaislottailor.databinding.ItemCustomerProfileOrderBinding
import com.bkuc.silaislottailor.databinding.ItemCustomerProfilePaymentBinding
import com.bkuc.silaislottailor.databinding.ItemCustomerProfileStatBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CustomerProfileFragment : Fragment() {
    private var _binding: FragmentCustomerProfileBinding? = null
    private val binding get() = checkNotNull(_binding)
    private lateinit var viewModel: CustomerProfileViewModel
    private var editDialog: AlertDialog? = null
    private var measurementDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val customerId = requireArguments().getString(ARG_CUSTOMER_ID).orEmpty()
        viewModel = ViewModelProvider(
            this,
            CustomerProfileViewModel.Factory(customerId, CustomerRepository(requireContext()))
        )[CustomerProfileViewModel::class.java]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCustomerProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bindListeners()
        parentFragmentManager.setFragmentResultListener(
            SelectGarmentFragment.RESULT_KEY,
            viewLifecycleOwner
        ) { _, result ->
            val garmentType = result.getString(SelectGarmentFragment.RESULT_SELECTED_TYPE).orEmpty()
            val customer = (viewModel.state.value as? CustomerProfileState.Ready)
                ?.profile?.customer
            if (garmentType.isNotBlank() && customer != null) {
                (activity as? MainActivity)?.showMeasurementEntry(
                    customer.id,
                    garmentType,
                    result.getBoolean(SelectGarmentFragment.RESULT_IS_EDITING)
                )
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::render) }
                launch { viewModel.events.collect(::handleEvent) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshLegacyOrderState()
    }

    private fun bindListeners() {
        binding.backButton.setOnClickListener { (activity as? MainActivity)?.returnFromCustomerProfile() }
        binding.editCustomerButton.setOnClickListener { (viewModel.state.value as? CustomerProfileState.Ready)?.profile?.customer?.let(::showEditCustomerDialog) }
        binding.moreCustomerButton.setOnClickListener { showMoreMenu() }
        binding.callCustomerButton.setOnClickListener { (viewModel.state.value as? CustomerProfileState.Ready)?.profile?.customer?.let(::callCustomer) }
        binding.whatsappCustomerButton.setOnClickListener { (viewModel.state.value as? CustomerProfileState.Ready)?.profile?.customer?.let(::openWhatsApp) }
        binding.newOrderAction.setOnClickListener {
            val customer = (viewModel.state.value as? CustomerProfileState.Ready)?.profile?.customer ?: return@setOnClickListener
            (activity as? MainActivity)?.showNewOrder(customer.id)
        }
        binding.addMeasurementsAction.setOnClickListener {
            val customer = (viewModel.state.value as? CustomerProfileState.Ready)?.profile?.customer ?: return@setOnClickListener
            showGarmentSelection(customer)
        }
        binding.recordPaymentAction.setOnClickListener { chooseOrderForPayment() }
        binding.measurementsTab.setOnClickListener { viewModel.selectTab(CustomerProfileTab.MEASUREMENTS) }
        binding.ordersTab.setOnClickListener { viewModel.selectTab(CustomerProfileTab.ORDERS) }
        binding.paymentsTab.setOnClickListener { viewModel.selectTab(CustomerProfileTab.PAYMENTS) }
        binding.notesAddressHeader.setOnClickListener {
            val expanded = binding.notesAddressContent.visibility != View.VISIBLE
            binding.notesAddressContent.visibility = if (expanded) View.VISIBLE else View.GONE
            binding.notesAddressChevron.rotation = if (expanded) 180f else 0f
        }
    }

    private fun render(state: CustomerProfileState) {
        when (state) {
            CustomerProfileState.Loading -> showEmptyState(R.string.loading, R.string.customer_profile_load_failed)
            CustomerProfileState.NotFound -> {
                Toast.makeText(requireContext(), R.string.customer_profile_not_found, Toast.LENGTH_SHORT).show()
                (activity as? MainActivity)?.returnFromCustomerProfile()
            }
            CustomerProfileState.Failed -> showEmptyState(R.string.customer_profile_load_failed, R.string.customer_profile_load_failed)
            is CustomerProfileState.Ready -> renderProfile(state)
        }
    }

    private fun renderProfile(state: CustomerProfileState.Ready) {
        val customer = state.profile.customer ?: return
        binding.customerName.text = customer.name
        binding.customerIdBadge.text = customer.id
        binding.customerPhone.text = customer.phoneNumber.ifBlank { getString(R.string.customer_phone_unavailable) }
        binding.customerCity.text = customer.city.ifBlank { getString(R.string.customer_city_unavailable) }
        binding.customerCity.visibility = if (customer.city.isBlank()) View.GONE else View.VISIBLE
        binding.customerInitials.text = initials(customer.name)
        renderCustomerPhoto(customer)
        val phoneAvailable = customer.phoneNumber.filter(Char::isDigit).length >= MIN_PHONE_DIGITS
        binding.callCustomerButton.isEnabled = phoneAvailable
        binding.whatsappCustomerButton.isEnabled = phoneAvailable
        binding.callCustomerButton.alpha = if (phoneAvailable) 1f else 0.6f
        binding.whatsappCustomerButton.alpha = if (phoneAvailable) 1f else 0.6f

        val orders = state.profile.orders
        val totalOrders = maxOf(customer.legacyOrderCount, orders.size)
        val activeOrders = orders.count { it.status !in FINISHED_ORDER_STATUSES }
        val dueAmount = if (orders.isNotEmpty()) orders.sumOf { it.dueAmount.coerceAtLeast(0L) }
            else customer.legacyBalanceDue.coerceAtLeast(0L)
        bindStat(binding.totalOrdersCard, R.drawable.ic_dashboard_orders, R.color.feature_orders_background, R.color.feature_orders_icon, totalOrders.toString(), R.string.customer_profile_total_orders)
        bindStat(binding.activeOrdersCard, R.drawable.ic_dashboard_calendar, R.color.feature_measurements_background, R.color.feature_measurements_icon, activeOrders.toString(), R.string.customer_profile_active_orders)
        bindStat(binding.pendingBalanceCard, R.drawable.ic_welcome_payment, R.color.feature_payments_background, R.color.feature_payments_icon, getString(R.string.customer_pending_amount, currency(dueAmount)), R.string.customer_profile_pending)

        renderTabs(state.selectedTab)
        renderRecords(state)
        binding.customerAddressValue.text = listOf(customer.address, customer.city).filter(String::isNotBlank).joinToString(", ")
        binding.customerAddressValue.visibility = if (customer.address.isBlank() && customer.city.isBlank()) View.GONE else View.VISIBLE
        binding.customerNotesValue.text = customer.notes
        binding.customerNotesValue.visibility = if (customer.notes.isBlank()) View.GONE else View.VISIBLE
        editDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !state.isSaving
        measurementDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !state.isSaving
    }

    private fun bindStat(
        stat: ItemCustomerProfileStatBinding,
        icon: Int,
        background: Int,
        iconColor: Int,
        value: String,
        label: Int
    ) {
        stat.statCard.setCardBackgroundColor(ContextCompat.getColor(requireContext(), background))
        stat.statIcon.setImageResource(icon)
        ImageViewCompat.setImageTintList(stat.statIcon, ColorStateList.valueOf(ContextCompat.getColor(requireContext(), iconColor)))
        stat.statValue.text = value
        stat.statLabel.setText(label)
    }

    private fun renderTabs(tab: CustomerProfileTab) {
        val selectedBackground = R.drawable.bg_measurement_selected
        val unselectedBackground = R.drawable.bg_measurement_unselected
        listOf(
            binding.measurementsTab to CustomerProfileTab.MEASUREMENTS,
            binding.ordersTab to CustomerProfileTab.ORDERS,
            binding.paymentsTab to CustomerProfileTab.PAYMENTS
        ).forEach { (view, candidate) ->
            val selected = candidate == tab
            view.setBackgroundResource(if (selected) selectedBackground else unselectedBackground)
            view.setTextColor(ContextCompat.getColor(requireContext(), if (selected) R.color.white else R.color.welcome_heading))
            view.typeface = android.graphics.Typeface.create("sans-serif", if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun renderRecords(state: CustomerProfileState.Ready) {
        binding.profileRecordsContainer.removeAllViews()
        val records = binding.profileRecordsContainer
        when (state.selectedTab) {
            CustomerProfileTab.MEASUREMENTS -> {
                val latestByGarment = state.profile.measurements
                    .groupBy { it.garmentType.ifBlank { LEGACY_GENERAL_TYPE } }
                    .values
                    .mapNotNull { versions -> versions.maxByOrNull(MeasurementEntity::capturedAt) }
                    .sortedByDescending(MeasurementEntity::capturedAt)
                binding.profileEmptyState.visibility = if (latestByGarment.isEmpty()) View.VISIBLE else View.GONE
                if (latestByGarment.isEmpty()) showEmptyText(R.string.customer_no_measurements_title, R.string.customer_no_measurements_body)
                latestByGarment.forEach { measurement ->
                    val item = ItemCustomerMeasurementBinding.inflate(layoutInflater, records, false)
                    item.garmentName.text = garmentLabel(measurement.garmentType)
                    item.measurementUpdated.text = getString(R.string.customer_measurement_last_updated, displayDate(measurement.capturedAt))
                    item.viewMeasurementsButton.setOnClickListener { showMeasurementDetails(measurement) }
                    item.editMeasurementButton.setOnClickListener {
                        (viewModel.state.value as? CustomerProfileState.Ready)?.profile?.customer?.let { customer ->
                            showGarmentSelection(customer, measurement.garmentType)
                        }
                    }
                    records.addView(item.root)
                }
            }
            CustomerProfileTab.ORDERS -> {
                val orders = state.profile.orders.sortedByDescending(OrderEntity::deliveryDate)
                binding.profileEmptyState.visibility = if (orders.isEmpty()) View.VISIBLE else View.GONE
                if (orders.isEmpty()) showEmptyText(R.string.customer_no_orders_title, R.string.customer_no_orders_body)
                orders.forEach { order ->
                    val item = ItemCustomerProfileOrderBinding.inflate(layoutInflater, records, false)
                    item.orderId.text = order.id
                    item.orderStatus.setText(orderStatusLabel(order.status))
                    item.orderStatus.setBackgroundResource(orderStatusBackground(order.status))
                    item.orderStatus.setTextColor(ContextCompat.getColor(requireContext(), orderStatusColor(order.status)))
                    item.orderDescription.text = getString(R.string.customer_order_summary, order.itemDescription, displayDate(order.deliveryDate))
                    item.orderTotal.text = getString(R.string.customer_order_total, currency(order.totalAmount))
                    item.orderBalance.text = if (order.dueAmount > 0L) getString(R.string.customer_order_balance, currency(order.dueAmount)) else getString(R.string.order_paid)
                    item.orderCard.setOnClickListener { (activity as? MainActivity)?.showCustomerOrderDetails(order.id) }
                    records.addView(item.root)
                }
            }
            CustomerProfileTab.PAYMENTS -> {
                val payments = state.profile.payments
                binding.profileEmptyState.visibility = if (payments.isEmpty()) View.VISIBLE else View.GONE
                if (payments.isEmpty()) showEmptyText(R.string.customer_no_payments_title, R.string.customer_no_payments_body)
                payments.forEach { payment ->
                    val item = ItemCustomerProfilePaymentBinding.inflate(layoutInflater, records, false)
                    item.paymentMethod.text = getString(R.string.customer_payment_summary, methodLabel(payment.method), payment.orderId)
                    item.paymentDate.text = displayDate(payment.recordedAt)
                    item.paymentAmount.text = currency(payment.amount)
                    records.addView(item.root)
                }
            }
        }
    }

    private fun showEmptyState(title: Int, body: Int) {
        binding.profileRecordsContainer.removeAllViews()
        binding.profileEmptyState.visibility = View.VISIBLE
        showEmptyText(title, body)
    }

    private fun showEmptyText(title: Int, body: Int) {
        binding.profileEmptyTitle.setText(title)
        binding.profileEmptyBody.setText(body)
    }

    private fun renderCustomerPhoto(customer: CustomerEntity) {
        binding.customerPhoto.outlineProvider = ViewOutlineProvider.BACKGROUND
        binding.customerPhoto.clipToOutline = true
        if (customer.photoUri.isBlank()) {
            binding.customerPhoto.visibility = View.GONE
            binding.customerInitials.visibility = View.VISIBLE
        } else {
            binding.customerInitials.visibility = View.GONE
            binding.customerPhoto.visibility = View.VISIBLE
            binding.customerPhoto.setImageURI(customer.photoUri.toUri())
            ImageViewCompat.setImageTintList(binding.customerPhoto, null)
        }
    }

    private fun showEditCustomerDialog(customer: CustomerEntity) {
        val form = DialogCustomerProfileEditBinding.inflate(layoutInflater)
        val mobile = localNumber(customer.phoneNumber)
        val whatsApp = localNumber(customer.whatsAppNumber)
        val sameWhatsApp = customer.whatsAppNumber.isBlank() || mobile == whatsApp
        form.customerNameInput.setText(customer.name)
        form.mobileInput.setText(mobile)
        form.whatsappInput.setText(if (sameWhatsApp) mobile else whatsApp)
        form.sameWhatsappCheckbox.isChecked = sameWhatsApp
        form.whatsappInput.isEnabled = !sameWhatsApp
        form.cityInput.setText(customer.city)
        form.addressInput.setText(customer.address)
        form.notesInput.setText(customer.notes)
        form.sameWhatsappCheckbox.setOnCheckedChangeListener { _, checked ->
            form.whatsappInput.isEnabled = !checked
            if (checked) form.whatsappInput.setText(form.mobileInput.text?.toString().orEmpty())
        }
        form.mobileInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (form.sameWhatsappCheckbox.isChecked) form.whatsappInput.setText(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.customer_edit_title)
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()
        editDialog = dialog
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = form.customerNameInput.text?.toString()?.trim().orEmpty()
                val mobileText = nationalDigits(form.mobileInput.text?.toString().orEmpty())
                val whatsAppText = nationalDigits(form.whatsappInput.text?.toString().orEmpty())
                form.customerNameLayout.error = if (name.isBlank()) getString(R.string.customer_name_required) else null
                form.mobileLayout.error = when {
                    mobileText.isBlank() -> getString(R.string.customer_mobile_required)
                    mobileText.length !in MIN_PHONE_DIGITS..MAX_PHONE_DIGITS -> getString(R.string.customer_mobile_invalid)
                    else -> null
                }
                form.whatsappLayout.error = if (!form.sameWhatsappCheckbox.isChecked && whatsAppText.isNotBlank() &&
                    whatsAppText.length !in MIN_PHONE_DIGITS..MAX_PHONE_DIGITS
                ) getString(R.string.customer_whatsapp_invalid) else null
                if (name.isBlank() || mobileText.length !in MIN_PHONE_DIGITS..MAX_PHONE_DIGITS || form.whatsappLayout.error != null) return@setOnClickListener
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                viewModel.updateCustomer(
                    NewCustomerDetails(
                        name = name,
                        countryCode = COUNTRY_CODE,
                        mobileNumber = mobileText,
                        whatsAppNumber = whatsAppText,
                        sameWhatsAppNumber = form.sameWhatsappCheckbox.isChecked,
                        city = form.cityInput.text?.toString().orEmpty(),
                        address = form.addressInput.text?.toString().orEmpty(),
                        notes = form.notesInput.text?.toString().orEmpty(),
                        photoUri = customer.photoUri
                    )
                )
            }
        }
        dialog.setOnDismissListener { if (editDialog === dialog) editDialog = null }
        dialog.show()
    }

    private fun showGarmentSelection(customer: CustomerEntity, initialGarmentType: String? = null) {
        val savedTypes = (viewModel.state.value as? CustomerProfileState.Ready)
            ?.profile?.measurements
            ?.map(MeasurementEntity::garmentType)
            ?.filter(String::isNotBlank)
            ?.filterNot { it.equals(LEGACY_GENERAL_TYPE, ignoreCase = true) }
            .orEmpty()
        (activity as? MainActivity)?.showGarmentSelection(
            customerName = customer.name,
            customerId = customer.id,
            customerIsActive = !customer.archived,
            savedGarmentTypes = savedTypes,
            initialGarmentType = initialGarmentType
        )
    }

    private fun showMeasurementsDialog(garmentType: String) {
        val profile = (viewModel.state.value as? CustomerProfileState.Ready)?.profile ?: return
        val record = profile.measurements
            .filter { it.garmentType.equals(garmentType, ignoreCase = true) }
            .maxByOrNull(MeasurementEntity::capturedAt)
        val form = DialogMeasurementsBinding.inflate(layoutInflater)
        val existing = record?.let(::measurementValues)
        existing?.let { values ->
            form.chestInput.setText(values.chest)
            form.waistInput.setText(values.waist)
            form.hipInput.setText(values.hip)
            form.shoulderInput.setText(values.shoulder)
            form.sleeveInput.setText(values.sleeve)
            form.lengthInput.setText(values.length)
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.customer_measurement_form_title, garmentLabel(garmentType)))
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save_measurements, null)
            .create()
        measurementDialog = dialog
        dialog.setOnDismissListener { if (measurementDialog === dialog) measurementDialog = null }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val measurements = CustomerMeasurements(
                    chest = form.chestInput.text?.toString()?.trim().orEmpty(),
                    waist = form.waistInput.text?.toString()?.trim().orEmpty(),
                    hip = form.hipInput.text?.toString()?.trim().orEmpty(),
                    shoulder = form.shoulderInput.text?.toString()?.trim().orEmpty(),
                    sleeve = form.sleeveInput.text?.toString()?.trim().orEmpty(),
                    length = form.lengthInput.text?.toString()?.trim().orEmpty(),
                    updatedAt = ""
                )
                val unit = record?.measurementUnit?.ifBlank { measurementUnit() } ?: measurementUnit()
                viewModel.saveMeasurementVersion(measurements, unit, garmentType, record?.fitNotes.orEmpty())
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            }
        }
        dialog.show()
    }

    private fun showMeasurementDetails(measurement: MeasurementEntity) {
        val json = runCatching { JSONObject(measurement.measurementsJson) }.getOrNull() ?: return
        val unit = measurement.measurementUnit.ifBlank { measurementUnit() }
        val values = json.optJSONObject("values") ?: json
        val detailedKeys = listOf(
            "kameez_length" to R.string.length_measurement,
            "kameez_shoulder" to R.string.shoulder_measurement,
            "kameez_chest" to R.string.chest_measurement,
            "kameez_waist" to R.string.waist_measurement,
            "kameez_hip" to R.string.hip_measurement,
            "kameez_sleeve" to R.string.sleeve_measurement,
            "kameez_neck" to R.string.neck_measurement,
            "kameez_cuff" to R.string.cuff_measurement,
            "kameez_armhole" to R.string.armhole_measurement,
            "kameez_width" to R.string.measurement_width_label,
            "shalwar_length" to R.string.length_measurement,
            "shalwar_waist" to R.string.waist_measurement,
            "shalwar_hip" to R.string.hip_measurement,
            "shalwar_pauncha" to R.string.measurement_pauncha_label,
            "shalwar_thigh" to R.string.measurement_thigh_label,
            "shalwar_rise" to R.string.measurement_rise_label,
            "shirt_length" to R.string.length_measurement,
            "shirt_shoulder" to R.string.shoulder_measurement,
            "shirt_chest" to R.string.chest_measurement,
            "shirt_waist" to R.string.waist_measurement,
            "shirt_sleeve" to R.string.sleeve_measurement,
            "shirt_cuff" to R.string.cuff_measurement,
            "shirt_neck" to R.string.neck_measurement,
            "shirt_armhole" to R.string.armhole_measurement,
            "pant_length" to R.string.length_measurement,
            "pant_waist" to R.string.waist_measurement,
            "pant_hip" to R.string.hip_measurement,
            "pant_thigh" to R.string.measurement_thigh_label,
            "pant_rise" to R.string.measurement_rise_label,
            "pant_knee" to R.string.measurement_knee_label,
            "pant_bottom" to R.string.measurement_bottom_label,
            "trouser_length" to R.string.length_measurement,
            "trouser_waist" to R.string.waist_measurement,
            "trouser_hip" to R.string.hip_measurement,
            "trouser_thigh" to R.string.measurement_thigh_label,
            "trouser_rise" to R.string.measurement_rise_label,
            "trouser_knee" to R.string.measurement_knee_label,
            "trouser_bottom" to R.string.measurement_bottom_label,
            "neck" to R.string.neck_measurement,
            "cuff" to R.string.cuff_measurement,
            "armhole" to R.string.armhole_measurement,
            "width" to R.string.measurement_width_label,
            "pauncha" to R.string.measurement_pauncha_label,
            "thigh" to R.string.measurement_thigh_label,
            "rise" to R.string.measurement_rise_label,
            "knee" to R.string.measurement_knee_label,
            "bottom" to R.string.measurement_bottom_label,
            "length" to R.string.length_measurement,
            "shoulder" to R.string.shoulder_measurement,
            "chest" to R.string.chest_measurement,
            "waist" to R.string.waist_measurement,
            "hip" to R.string.hip_measurement,
            "sleeve" to R.string.sleeve_measurement
        )
        val lines = detailedKeys.mapNotNull { (key, label) ->
            values.optString(key).takeIf(String::isNotBlank)?.let { value ->
                getString(R.string.review_measurement_line, getString(label), "$value $unit")
            }
        }
        val preferenceLabels = mapOf(
            "collar" to R.string.measurement_collar_style,
            "sleeveStyle" to R.string.measurement_sleeve_style,
            "fitting" to R.string.measurement_fitting,
            "pocket" to R.string.measurement_pocket_options
        )
        val preferences = json.optJSONObject("preferences")
        val preferenceLines = preferenceLabels.mapNotNull { (key, label) ->
            preferences?.optString(key)?.takeIf(String::isNotBlank)?.let { value ->
                getString(R.string.measurement_detail_line, getString(label), value)
            }
        }
        val notes = json.optString("specialInstructions").ifBlank { measurement.fitNotes }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.customer_measurement_view_title, garmentLabel(measurement.garmentType)))
            .setMessage((lines + preferenceLines + notes.takeIf(String::isNotBlank)).joinToString("\n"))
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun chooseOrderForPayment() {
        val profile = (viewModel.state.value as? CustomerProfileState.Ready)?.profile ?: return
        val unpaidOrders = profile.orders.filter { it.dueAmount > 0L }
        if (unpaidOrders.isEmpty()) {
            Toast.makeText(requireContext(), R.string.customer_payment_none_due, Toast.LENGTH_SHORT).show()
            return
        }
        val items = unpaidOrders.map { order -> "${order.id} · ${currency(order.dueAmount)} · ${order.itemDescription}" }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.customer_choose_order_payment)
            .setItems(items) { _, index ->
                (activity as? MainActivity)?.showCustomerPayment(unpaidOrders[index].id)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showMoreMenu() {
        PopupMenu(requireContext(), binding.moreCustomerButton).apply {
            menu.add(0, MENU_EDIT, 0, getString(R.string.edit_customer))
            menu.add(0, MENU_ORDERS, 1, getString(R.string.customer_orders_tab))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_EDIT -> (viewModel.state.value as? CustomerProfileState.Ready)?.profile?.customer?.let(::showEditCustomerDialog)
                    MENU_ORDERS -> viewModel.selectTab(CustomerProfileTab.ORDERS)
                }
                true
            }
            show()
        }
    }

    private fun callCustomer(customer: CustomerEntity) {
        val digits = customer.phoneNumber.filter(Char::isDigit)
        if (digits.length < MIN_PHONE_DIGITS) {
            Toast.makeText(requireContext(), R.string.customer_phone_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(digits)}"))) }
            .onFailure { Toast.makeText(requireContext(), R.string.customer_phone_unavailable, Toast.LENGTH_SHORT).show() }
    }

    private fun openWhatsApp(customer: CustomerEntity) {
        val number = (customer.whatsAppNumber.ifBlank { customer.phoneNumber }).filter(Char::isDigit)
        if (number.length < MIN_PHONE_DIGITS) {
            Toast.makeText(requireContext(), R.string.customer_phone_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, "https://wa.me/$number".toUri())) }
            .onFailure { Toast.makeText(requireContext(), R.string.customer_phone_unavailable, Toast.LENGTH_SHORT).show() }
    }

    private fun handleEvent(event: CustomerProfileEvent) {
        when (event) {
            CustomerProfileEvent.CustomerUpdated -> {
                editDialog?.dismiss()
                Toast.makeText(requireContext(), R.string.customer_profile_updated, Toast.LENGTH_SHORT).show()
            }
            CustomerProfileEvent.MeasurementSaved -> {
                measurementDialog?.dismiss()
                Toast.makeText(requireContext(), R.string.customer_measurement_saved, Toast.LENGTH_SHORT).show()
            }
            CustomerProfileEvent.MeasurementInvalid -> {
                measurementDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
                Toast.makeText(requireContext(), R.string.customer_measurement_save_failed, Toast.LENGTH_SHORT).show()
            }
            CustomerProfileEvent.SaveFailed -> {
                editDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
                measurementDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
                Toast.makeText(requireContext(), R.string.customer_profile_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun measurementValues(record: MeasurementEntity): CustomerMeasurements? = runCatching {
        val json = JSONObject(record.measurementsJson)
        CustomerMeasurements(
            chest = json.optString("chest"),
            waist = json.optString("waist"),
            hip = json.optString("hip"),
            shoulder = json.optString("shoulder"),
            sleeve = json.optString("sleeve"),
            length = json.optString("length"),
            updatedAt = record.capturedAt
        )
    }.getOrNull()

    private fun measurementUnit(): String {
        val storedUnit = (viewModel.state.value as? CustomerProfileState.Ready)
            ?.profile?.measurements?.firstOrNull()?.measurementUnit
            ?.takeIf(String::isNotBlank)
        if (storedUnit != null) return storedUnit
        return SetupBackupStore.savedSetup(requireContext())
            ?.optString("measurementUnit")
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it == "inches" || it == "centimeters" }
            ?: DEFAULT_MEASUREMENT_UNIT
    }

    private fun methodLabel(method: String): String = getString(
        when (method) {
            LocalOrderStore.PAYMENT_JAZZCASH -> R.string.payment_method_jazzcash
            LocalOrderStore.PAYMENT_EASYPAISA -> R.string.payment_method_easypaisa
            LocalOrderStore.PAYMENT_BANK -> R.string.payment_method_bank
            else -> R.string.payment_method_cash
        }
    )

    private fun orderStatusLabel(status: String): Int = when (status) {
        "CUTTING" -> R.string.order_stage_cutting
        LocalOrderStore.STATUS_IN_PROGRESS, "STITCHING" -> R.string.order_stage_stitching
        LocalOrderStore.STATUS_READY -> R.string.order_stage_ready
        LocalOrderStore.STATUS_DELIVERED -> R.string.order_stage_delivered
        else -> R.string.order_stage_pending
    }

    private fun orderStatusBackground(status: String): Int = when (status) {
        LocalOrderStore.STATUS_IN_PROGRESS, "CUTTING", "STITCHING" -> R.drawable.bg_order_status_progress
        LocalOrderStore.STATUS_READY -> R.drawable.bg_order_status_ready
        LocalOrderStore.STATUS_DELIVERED -> R.drawable.bg_order_status_delivered
        LocalOrderStore.STATUS_OVERDUE -> R.drawable.bg_order_status_overdue
        else -> R.drawable.bg_order_status_pending
    }

    private fun orderStatusColor(status: String): Int = when (status) {
        LocalOrderStore.STATUS_IN_PROGRESS, "CUTTING", "STITCHING" -> R.color.feature_delivery_icon
        LocalOrderStore.STATUS_READY -> R.color.dashboard_ready_icon
        LocalOrderStore.STATUS_DELIVERED -> R.color.welcome_secondary_text
        LocalOrderStore.STATUS_OVERDUE -> R.color.dashboard_payment_icon
        else -> R.color.feature_payments_icon
    }

    private fun garmentLabel(type: String): String {
        if (type == LEGACY_GENERAL_TYPE || type.isBlank()) return getString(R.string.customer_measurement_generic)
        val builtInLabel = when (type.uppercase(Locale.ROOT)) {
            "SHALWAR_KAMEEZ" -> R.string.garment_shalwar_kameez
            "PANT_SHIRT" -> R.string.garment_pant_shirt
            "KURTA" -> R.string.garment_kurta
            "WAISTCOAT" -> R.string.garment_waistcoat
            "SHIRT" -> R.string.garment_shirt
            "TROUSER" -> R.string.garment_trouser
            "COAT_BLAZER" -> R.string.garment_coat_blazer
            "SHERWANI" -> R.string.garment_sherwani
            else -> null
        }
        if (builtInLabel != null) return getString(builtInLabel)
        return type.replace('_', ' ').lowercase(Locale.getDefault()).split(Regex("\\s+")).joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase(Locale.getDefault()) }
        }
    }

    private fun localNumber(phone: String): String {
        var digits = phone.filter(Char::isDigit)
        if (digits.startsWith(COUNTRY_CODE)) digits = digits.removePrefix(COUNTRY_CODE)
        if (digits.startsWith('0')) digits = digits.drop(1)
        return digits
    }

    private fun nationalDigits(value: String): String {
        var digits = value.filter(Char::isDigit)
        if (digits.startsWith(COUNTRY_CODE)) digits = digits.removePrefix(COUNTRY_CODE)
        if (digits.startsWith('0') && digits.length > MIN_PHONE_DIGITS) digits = digits.drop(1)
        return digits
    }

    private fun currency(amount: Long): String = getString(R.string.order_currency_amount, formatAmount(amount))
    private fun formatAmount(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount.coerceAtLeast(0L))
    private fun displayDate(value: String): String = if (value.isBlank()) "—" else runCatching {
        val parsed = isoDateFormat.parse(value) ?: return value
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(parsed)
    }.getOrDefault(value)
    private fun initials(name: String) = name.trim().split(Regex("\\s+")).filter(String::isNotBlank)
        .take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifBlank { "?" }

    override fun onDestroyView() {
        editDialog?.setOnDismissListener(null)
        editDialog?.dismiss()
        measurementDialog?.setOnDismissListener(null)
        measurementDialog?.dismiss()
        editDialog = null
        measurementDialog = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_CUSTOMER_ID = "customer_profile_customer_id"
        private const val MIN_PHONE_DIGITS = 7
        private const val MAX_PHONE_DIGITS = 15
        private const val COUNTRY_CODE = "92"
        private const val LEGACY_GENERAL_TYPE = "LEGACY_GENERAL"
        private const val DEFAULT_MEASUREMENT_UNIT = "inches"
        private const val MENU_EDIT = 71
        private const val MENU_ORDERS = 72
        private val FINISHED_ORDER_STATUSES = setOf(LocalOrderStore.STATUS_DELIVERED, "CANCELLED")
        private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)

        fun newInstance(customerId: String): CustomerProfileFragment = CustomerProfileFragment().apply {
            arguments = Bundle().apply { putString(ARG_CUSTOMER_ID, customerId) }
        }
    }
}
