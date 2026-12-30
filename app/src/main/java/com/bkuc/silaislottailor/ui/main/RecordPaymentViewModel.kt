package com.bkuc.silaislottailor.ui.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.database.OrderEntity
import com.bkuc.silaislottailor.data.repository.PaymentRecordResult
import com.bkuc.silaislottailor.data.repository.PaymentRepository
import com.bkuc.silaislottailor.data.repository.PaymentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class RecordPaymentFormState(
    val amountText: String,
    val method: String,
    val paymentDate: String,
    val transactionReference: String,
    val note: String,
    val isSaving: Boolean
)

sealed interface RecordPaymentOrderState {
    data object Loading : RecordPaymentOrderState
    data object NotFound : RecordPaymentOrderState
    data object Failed : RecordPaymentOrderState
    data class Ready(val order: OrderEntity) : RecordPaymentOrderState
}

enum class RecordPaymentError {
    INVALID_AMOUNT,
    AMOUNT_EXCEEDS_BALANCE,
    ORDER_NOT_FOUND,
    INVALID_METHOD,
    INVALID_DATE,
    SAVE_FAILED
}

sealed interface RecordPaymentEvent {
    data class Saved(val remainingBalance: Long) : RecordPaymentEvent
    data class Failed(val reason: RecordPaymentError) : RecordPaymentEvent
}

class RecordPaymentViewModel(
    private val orderId: String,
    private val repository: PaymentRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val paymentId = savedStateHandle.get<String>(KEY_PAYMENT_ID)
        ?: UUID.randomUUID().toString().also { savedStateHandle[KEY_PAYMENT_ID] = it }

    private val amountText = savedStateHandle.getStateFlow(KEY_AMOUNT, "")
    private val paymentMethod = savedStateHandle.getStateFlow(KEY_METHOD, LocalOrderStore.PAYMENT_CASH)
    private val paymentDate = savedStateHandle.getStateFlow(KEY_DATE, todayIsoDate())
    private val transactionReference = savedStateHandle.getStateFlow(KEY_REFERENCE, "")
    private val paymentNote = savedStateHandle.getStateFlow(KEY_NOTE, "")
    private val isSaving = MutableStateFlow(false)

    private val _orderState = MutableStateFlow<RecordPaymentOrderState>(RecordPaymentOrderState.Loading)
    val orderState = _orderState.asStateFlow()

    val formState = combine(amountText, paymentMethod, paymentDate, transactionReference, paymentNote) {
            amount, method, date, reference, note ->
        RecordPaymentFormState(amount, method, date, reference, note, isSaving = false)
    }.combine(isSaving) { form, saving ->
        form.copy(isSaving = saving)
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), initialFormState())

    private val eventChannel = Channel<RecordPaymentEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    init {
        viewModelScope.launch {
            try {
                repository.observeOrder(orderId).collect { order ->
                    _orderState.value = order?.let(RecordPaymentOrderState::Ready) ?: RecordPaymentOrderState.NotFound
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _orderState.value = RecordPaymentOrderState.Failed
            }
        }
    }

    fun updateAmount(value: String) {
        savedStateHandle[KEY_AMOUNT] = value.filter(Char::isDigit).take(MAX_AMOUNT_DIGITS)
    }

    fun updateMethod(value: String) {
        savedStateHandle[KEY_METHOD] = value
    }

    fun updatePaymentDate(value: String) {
        savedStateHandle[KEY_DATE] = value
    }

    fun updateReference(value: String) {
        savedStateHandle[KEY_REFERENCE] = value.take(MAX_REFERENCE_LENGTH)
    }

    fun updateNote(value: String) {
        savedStateHandle[KEY_NOTE] = value.take(MAX_NOTE_LENGTH)
    }

    fun useQuickAmount(amount: Long, balance: Long) {
        updateAmount(amount.coerceAtMost(balance.coerceAtLeast(0L)).toString())
    }

    fun save() {
        if (isSaving.value) return
        val currentOrder = (orderState.value as? RecordPaymentOrderState.Ready)?.order ?: run {
            viewModelScope.launch { eventChannel.send(RecordPaymentEvent.Failed(RecordPaymentError.ORDER_NOT_FOUND)) }
            return
        }
        val amount = amountText.value.toLongOrNull()
        if (amount == null || amount <= 0L) {
            viewModelScope.launch { eventChannel.send(RecordPaymentEvent.Failed(RecordPaymentError.INVALID_AMOUNT)) }
            return
        }
        if (amount > currentOrder.dueAmount.coerceAtLeast(0L)) {
            viewModelScope.launch { eventChannel.send(RecordPaymentEvent.Failed(RecordPaymentError.AMOUNT_EXCEEDS_BALANCE)) }
            return
        }

        isSaving.value = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    repository.recordPayment(
                        PaymentRequest(
                            paymentId = paymentId,
                            orderId = orderId,
                            amount = amount,
                            method = paymentMethod.value,
                            paymentDate = paymentDate.value,
                            transactionReference = transactionReference.value,
                            note = paymentNote.value
                        )
                    )
                }
                eventChannel.send(
                    when (result) {
                        is PaymentRecordResult.Saved -> RecordPaymentEvent.Saved(result.order.dueAmount)
                        PaymentRecordResult.AmountExceedsBalance -> RecordPaymentEvent.Failed(RecordPaymentError.AMOUNT_EXCEEDS_BALANCE)
                        PaymentRecordResult.InvalidAmount -> RecordPaymentEvent.Failed(RecordPaymentError.INVALID_AMOUNT)
                        PaymentRecordResult.InvalidDate -> RecordPaymentEvent.Failed(RecordPaymentError.INVALID_DATE)
                        PaymentRecordResult.InvalidMethod -> RecordPaymentEvent.Failed(RecordPaymentError.INVALID_METHOD)
                        PaymentRecordResult.OrderNotFound -> RecordPaymentEvent.Failed(RecordPaymentError.ORDER_NOT_FOUND)
                    }
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                eventChannel.send(RecordPaymentEvent.Failed(RecordPaymentError.SAVE_FAILED))
            } finally {
                isSaving.value = false
            }
        }
    }

    private fun initialFormState() = RecordPaymentFormState(
        amountText = amountText.value,
        method = paymentMethod.value,
        paymentDate = paymentDate.value,
        transactionReference = transactionReference.value,
        note = paymentNote.value,
        isSaving = false
    )

    private fun todayIsoDate(): String = SimpleDateFormat(ISO_DATE_PATTERN, Locale.ROOT)
        .format(Calendar.getInstance().time)

    class Factory(
        private val orderId: String,
        private val repository: PaymentRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(
            modelClass: Class<T>,
            extras: CreationExtras
        ): T {
            require(modelClass.isAssignableFrom(RecordPaymentViewModel::class.java))
            return RecordPaymentViewModel(orderId, repository, extras.createSavedStateHandle()) as T
        }
    }

    private companion object {
        const val KEY_PAYMENT_ID = "record_payment_id"
        const val KEY_AMOUNT = "record_payment_amount"
        const val KEY_METHOD = "record_payment_method"
        const val KEY_DATE = "record_payment_date"
        const val KEY_REFERENCE = "record_payment_reference"
        const val KEY_NOTE = "record_payment_note"
        const val MAX_AMOUNT_DIGITS = 15
        const val MAX_REFERENCE_LENGTH = 100
        const val MAX_NOTE_LENGTH = 500
        const val ISO_DATE_PATTERN = "yyyy-MM-dd"
    }
}
