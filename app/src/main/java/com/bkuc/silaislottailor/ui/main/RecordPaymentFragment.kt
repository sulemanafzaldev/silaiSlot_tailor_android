package com.bkuc.silaislottailor.ui.main

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.database.OrderEntity
import com.bkuc.silaislottailor.data.repository.PaymentRepository
import com.bkuc.silaislottailor.databinding.FragmentRecordPaymentBinding
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RecordPaymentFragment : Fragment() {
    private var _binding: FragmentRecordPaymentBinding? = null
    private val binding get() = checkNotNull(_binding)
    private lateinit var viewModel: RecordPaymentViewModel
    private val isoDateFormat = SimpleDateFormat(ISO_DATE_PATTERN, Locale.ROOT)
    private val displayedDateFormat = SimpleDateFormat("MM/dd/yyyy", Locale.US)
    private var missingOrderHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val orderId = requireArguments().getString(ARG_ORDER_ID).orEmpty()
        viewModel = ViewModelProvider(
            this,
            RecordPaymentViewModel.Factory(
                orderId = orderId,
                repository = PaymentRepository(requireContext().applicationContext)
            )
        )[RecordPaymentViewModel::class.java]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentRecordPaymentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bindListeners()
        collectState()
    }

    private fun bindListeners() {
        binding.backButton.setOnClickListener { returnToOrderDetails() }
        binding.paymentAmountInput.doAfterTextChanged { text ->
            binding.amountErrorText.visibility = View.GONE
            viewModel.updateAmount(text?.toString().orEmpty())
        }
        binding.transactionReferenceInput.doAfterTextChanged { text -> viewModel.updateReference(text?.toString().orEmpty()) }
        binding.paymentNoteInput.doAfterTextChanged { text -> viewModel.updateNote(text?.toString().orEmpty()) }

        binding.quickAmount500.setOnClickListener { viewModel.useQuickAmount(500L, currentBalance()) }
        binding.quickAmount1000.setOnClickListener { viewModel.useQuickAmount(1_000L, currentBalance()) }
        binding.quickAmountFull.setOnClickListener { viewModel.useQuickAmount(currentBalance(), currentBalance()) }

        binding.cashMethodOption.setOnClickListener { viewModel.updateMethod(LocalOrderStore.PAYMENT_CASH) }
        binding.jazzcashMethodOption.setOnClickListener { viewModel.updateMethod(LocalOrderStore.PAYMENT_JAZZCASH) }
        binding.easypaisaMethodOption.setOnClickListener { viewModel.updateMethod(LocalOrderStore.PAYMENT_EASYPAISA) }
        binding.bankMethodOption.setOnClickListener { viewModel.updateMethod(LocalOrderStore.PAYMENT_BANK) }
        binding.paymentDateButton.setOnClickListener { showPaymentDatePicker() }
        binding.savePaymentButton.setOnClickListener { viewModel.save() }
    }

    private fun collectState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.orderState.collect { state ->
                        when (state) {
                            RecordPaymentOrderState.Loading -> {
                                binding.savePaymentButton.isEnabled = false
                                binding.customerName.text = getString(R.string.loading_order)
                            }
                            RecordPaymentOrderState.NotFound -> handleMissingOrder()
                            RecordPaymentOrderState.Failed -> showLoadFailure()
                            is RecordPaymentOrderState.Ready -> renderOrder(state.order)
                        }
                    }
                }
                launch {
                    viewModel.formState.collect(::renderForm)
                }
                launch {
                    viewModel.events.collect(::handleEvent)
                }
            }
        }
    }

    private fun renderOrder(order: OrderEntity) {
        binding.customerName.text = order.customerNameSnapshot.ifBlank { getString(R.string.order_customer_unknown) }
        binding.customerPhone.text = order.phoneNumberSnapshot.ifBlank { "—" }
        binding.customerInitials.text = initials(order.customerNameSnapshot)
        binding.orderSummary.text = getString(
            R.string.record_payment_order_line,
            order.id,
            order.itemDescription.ifBlank { getString(R.string.order_garment_details) }
        )
        binding.totalAmountValue.text = currency(order.totalAmount)
        binding.alreadyPaidValue.text = currency(order.advancePayment)
        binding.outstandingBalanceValue.text = currency(order.dueAmount)
        binding.paymentCurrencyPrefix.text = currencyPrefix(order.currencyCode)
        binding.savePaymentButton.isEnabled = order.dueAmount > 0L && !viewModel.formState.value.isSaving
        binding.savePaymentButton.alpha = if (binding.savePaymentButton.isEnabled) 1f else 0.55f
        renderPreview(order, viewModel.formState.value)
    }

    private fun renderForm(state: RecordPaymentFormState) {
        if (binding.paymentAmountInput.text?.toString() != state.amountText) {
            binding.paymentAmountInput.setText(state.amountText)
            binding.paymentAmountInput.setSelection(binding.paymentAmountInput.text?.length ?: 0)
        }
        if (binding.transactionReferenceInput.text?.toString() != state.transactionReference) {
            binding.transactionReferenceInput.setText(state.transactionReference)
        }
        if (binding.paymentNoteInput.text?.toString() != state.note) {
            binding.paymentNoteInput.setText(state.note)
        }
        binding.paymentDateButton.text = displayDate(state.paymentDate)
        setSelectedMethod(binding.cashMethodOption, state.method == LocalOrderStore.PAYMENT_CASH)
        setSelectedMethod(binding.jazzcashMethodOption, state.method == LocalOrderStore.PAYMENT_JAZZCASH)
        setSelectedMethod(binding.easypaisaMethodOption, state.method == LocalOrderStore.PAYMENT_EASYPAISA)
        setSelectedMethod(binding.bankMethodOption, state.method == LocalOrderStore.PAYMENT_BANK)
        binding.savePaymentButton.isEnabled = !state.isSaving && currentBalance() > 0L
        binding.savePaymentButton.text = getString(R.string.record_payment_save)
        binding.savePaymentButton.alpha = if (binding.savePaymentButton.isEnabled) 1f else 0.55f
        (viewModel.orderState.value as? RecordPaymentOrderState.Ready)?.order?.let { renderPreview(it, state) }
    }

    private fun renderPreview(order: OrderEntity, state: RecordPaymentFormState) {
        val amount = state.amountText.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        binding.previewPreviousBalance.text = currency(order.dueAmount)
        binding.previewReceivedAmount.text = currency(amount)
        binding.previewRemainingBalance.text = currency((order.dueAmount - amount).coerceAtLeast(0L))
    }

    private fun setSelectedMethod(option: LinearLayout, selected: Boolean) {
        option.setBackgroundResource(if (selected) R.drawable.bg_measurement_selected else R.drawable.bg_setup_input)
        val tint = ContextCompat.getColor(
            requireContext(),
            if (selected) R.color.splash_teal else R.color.welcome_secondary_text
        )
        (option.getChildAt(0) as? ImageView)?.setColorFilter(tint)
        (option.getChildAt(1) as? TextView)?.setTextColor(
            ContextCompat.getColor(requireContext(), if (selected) R.color.splash_teal else R.color.welcome_heading)
        )
        option.isSelected = selected
    }

    private fun showPaymentDatePicker() {
        val selected = parseDate(viewModel.formState.value.paymentDate) ?: Calendar.getInstance()
        DatePickerDialog(
            requireContext(),
            { _, year, month, day ->
                val date = Calendar.getInstance().apply { set(year, month, day, 12, 0, 0) }
                viewModel.updatePaymentDate(isoDateFormat.format(date.time))
            },
            selected.get(Calendar.YEAR),
            selected.get(Calendar.MONTH),
            selected.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun handleEvent(event: RecordPaymentEvent) {
        when (event) {
            is RecordPaymentEvent.Saved -> {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.record_payment_saved_balance, currency(event.remainingBalance)),
                    Toast.LENGTH_SHORT
                ).show()
                returnToOrderDetails()
            }
            is RecordPaymentEvent.Failed -> {
                val message = when (event.reason) {
                    RecordPaymentError.INVALID_AMOUNT -> getString(R.string.order_payment_invalid)
                    RecordPaymentError.AMOUNT_EXCEEDS_BALANCE -> getString(R.string.order_payment_invalid)
                    RecordPaymentError.ORDER_NOT_FOUND -> getString(R.string.order_not_found)
                    RecordPaymentError.INVALID_METHOD -> getString(R.string.payment_method_label)
                    RecordPaymentError.INVALID_DATE -> getString(R.string.record_payment_invalid_date)
                    RecordPaymentError.SAVE_FAILED -> getString(R.string.record_payment_save_failed)
                }
                binding.amountErrorText.text = message
                binding.amountErrorText.visibility = View.VISIBLE
                if (event.reason == RecordPaymentError.ORDER_NOT_FOUND) returnToOrderDetails()
            }
        }
    }

    private fun handleMissingOrder() {
        if (missingOrderHandled) return
        missingOrderHandled = true
        Toast.makeText(requireContext(), R.string.order_not_found, Toast.LENGTH_SHORT).show()
        returnToOrderDetails()
    }

    private fun showLoadFailure() {
        binding.amountErrorText.setText(R.string.record_payment_save_failed)
        binding.amountErrorText.visibility = View.VISIBLE
        binding.savePaymentButton.isEnabled = false
    }

    private fun currentBalance(): Long =
        (viewModel.orderState.value as? RecordPaymentOrderState.Ready)?.order?.dueAmount?.coerceAtLeast(0L) ?: 0L

    private fun returnToOrderDetails() {
        (activity as? MainActivity)?.returnFromRecordPayment()
    }

    private fun currency(amount: Long): String {
        val prefix = currencyPrefix((viewModel.orderState.value as? RecordPaymentOrderState.Ready)?.order?.currencyCode)
        val formatted = formatAmount(amount)
        return if (prefix in CURRENCY_SYMBOLS) "$prefix$formatted" else "$prefix $formatted"
    }

    private fun currencyPrefix(code: String?): String = when (code?.uppercase(Locale.ROOT)) {
        null, "", "PKR" -> getString(R.string.order_currency_prefix)
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> code.uppercase(Locale.ROOT)
    }

    private fun formatAmount(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount)

    private fun displayDate(value: String): String = runCatching {
        displayedDateFormat.format(isoDateFormat.parse(value) ?: return value)
    }.getOrDefault(value)

    private fun parseDate(value: String): Calendar? = runCatching {
        val parsed = isoDateFormat.parse(value) ?: return null
        Calendar.getInstance().apply { time = parsed }
    }.getOrNull()

    private fun initials(name: String): String = name.trim().split(Regex("\\s+"))
        .filter(String::isNotBlank)
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val ARG_ORDER_ID = "record_payment_order_id"
        private const val ISO_DATE_PATTERN = "yyyy-MM-dd"
        private val CURRENCY_SYMBOLS = setOf("$", "€", "£")

        fun newInstance(orderId: String) = RecordPaymentFragment().apply {
            arguments = Bundle().apply { putString(ARG_ORDER_ID, orderId) }
        }
    }
}
