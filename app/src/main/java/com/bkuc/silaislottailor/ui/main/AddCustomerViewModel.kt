package com.bkuc.silaislottailor.ui.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.bkuc.silaislottailor.data.CustomerMeasurements
import com.bkuc.silaislottailor.data.database.CustomerEntity
import com.bkuc.silaislottailor.data.repository.CustomerRepository
import com.bkuc.silaislottailor.data.repository.NewCustomerDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AddCustomerUiState(
    val customerId: String = "",
    val name: String = "",
    val mobileNumber: String = "",
    val whatsAppNumber: String = "",
    val sameWhatsAppNumber: Boolean = true,
    val city: String = "",
    val address: String = "",
    val notes: String = "",
    val photoUri: String = "",
    val duplicateCustomer: CustomerEntity? = null,
    val savedCustomerId: String? = null,
    val savedCustomerNeedsMeasurements: Boolean = false,
    val isCheckingDuplicate: Boolean = false,
    val isSaving: Boolean = false,
    val error: AddCustomerError? = null
)

enum class AddCustomerError { NAME_REQUIRED, MOBILE_REQUIRED, MOBILE_INVALID, WHATSAPP_INVALID, SAVE_FAILED, MEASUREMENTS_INVALID }

sealed interface AddCustomerEvent {
    data object MeasurementsSaved : AddCustomerEvent
    data object Failed : AddCustomerEvent
}

class AddCustomerViewModel(
    private val repository: CustomerRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(
        AddCustomerUiState(
            customerId = savedStateHandle[KEY_CUSTOMER_ID] ?: "",
            name = savedStateHandle[KEY_NAME] ?: "",
            mobileNumber = savedStateHandle[KEY_MOBILE] ?: "",
            whatsAppNumber = savedStateHandle[KEY_WHATSAPP] ?: "",
            sameWhatsAppNumber = savedStateHandle[KEY_SAME_WHATSAPP] ?: true,
            city = savedStateHandle[KEY_CITY] ?: "",
            address = savedStateHandle[KEY_ADDRESS] ?: "",
            notes = savedStateHandle[KEY_NOTES] ?: "",
            photoUri = savedStateHandle[KEY_PHOTO_URI] ?: "",
            savedCustomerId = savedStateHandle[KEY_SAVED_CUSTOMER_ID],
            savedCustomerNeedsMeasurements = savedStateHandle[KEY_SAVED_NEEDS_MEASUREMENTS] ?: false
        )
    )
    val state = _state.asStateFlow()

    private val eventChannel = Channel<AddCustomerEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()
    private var duplicateJob: Job? = null

    init {
        if (_state.value.customerId.isBlank()) {
            viewModelScope.launch {
                runCatching { withContext(Dispatchers.IO) { repository.nextCustomerId() } }
                    .onSuccess { customerId -> updateState { it.copy(customerId = customerId) }; savedStateHandle[KEY_CUSTOMER_ID] = customerId }
            }
        }
        updateDuplicateCandidate(_state.value.mobileNumber)
    }

    fun updateName(value: String) = update(KEY_NAME, value.take(MAX_NAME_LENGTH)) { it.copy(name = value.take(MAX_NAME_LENGTH), error = null) }
    fun updateMobile(value: String) {
        val number = value.filter(Char::isDigit).take(MAX_PHONE_LENGTH)
        savedStateHandle[KEY_MOBILE] = number
        updateState {
            val whatsAppNumber = if (it.sameWhatsAppNumber) number else it.whatsAppNumber
            savedStateHandle[KEY_WHATSAPP] = whatsAppNumber
            it.copy(mobileNumber = number, whatsAppNumber = whatsAppNumber, duplicateCustomer = null, error = null)
        }
        updateDuplicateCandidate(number)
    }
    fun updateWhatsApp(value: String) = update(KEY_WHATSAPP, value.filter(Char::isDigit).take(MAX_PHONE_LENGTH)) {
        it.copy(whatsAppNumber = value.filter(Char::isDigit).take(MAX_PHONE_LENGTH), error = null)
    }
    fun updateSameWhatsApp(value: Boolean) {
        val whatsAppNumber = if (value) state.value.mobileNumber else state.value.whatsAppNumber.ifBlank { state.value.mobileNumber }
        savedStateHandle[KEY_SAME_WHATSAPP] = value
        savedStateHandle[KEY_WHATSAPP] = whatsAppNumber
        updateState { it.copy(sameWhatsAppNumber = value, whatsAppNumber = whatsAppNumber, error = null) }
    }
    fun updateCity(value: String) = update(KEY_CITY, value.take(MAX_CITY_LENGTH)) { it.copy(city = value.take(MAX_CITY_LENGTH)) }
    fun updateAddress(value: String) = update(KEY_ADDRESS, value.take(MAX_ADDRESS_LENGTH)) { it.copy(address = value.take(MAX_ADDRESS_LENGTH)) }
    fun updateNotes(value: String) = update(KEY_NOTES, value.take(MAX_NOTES_LENGTH)) { it.copy(notes = value.take(MAX_NOTES_LENGTH)) }
    fun updatePhotoUri(value: String) = update(KEY_PHOTO_URI, value.take(MAX_PHOTO_URI_LENGTH)) { it.copy(photoUri = value.take(MAX_PHOTO_URI_LENGTH)) }

    fun createCustomer(addMeasurements: Boolean) {
        val form = state.value
        if (form.isSaving || form.savedCustomerId != null) return
        val error = when {
            form.name.isBlank() -> AddCustomerError.NAME_REQUIRED
            form.mobileNumber.isBlank() -> AddCustomerError.MOBILE_REQUIRED
            form.mobileNumber.length !in MIN_PHONE_DIGITS..MAX_PHONE_LENGTH -> AddCustomerError.MOBILE_INVALID
            !form.sameWhatsAppNumber && form.whatsAppNumber.isNotBlank() &&
                form.whatsAppNumber.length !in MIN_PHONE_DIGITS..MAX_PHONE_LENGTH -> AddCustomerError.WHATSAPP_INVALID
            else -> null
        }
        if (error != null) {
            updateState { it.copy(error = error) }
            viewModelScope.launch { eventChannel.send(AddCustomerEvent.Failed) }
            return
        }

        updateState { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                val customer = withContext(Dispatchers.IO) {
                    repository.createCustomer(
                        NewCustomerDetails(
                            name = form.name,
                            countryCode = COUNTRY_CODE,
                            mobileNumber = form.mobileNumber,
                            whatsAppNumber = form.whatsAppNumber,
                            sameWhatsAppNumber = form.sameWhatsAppNumber,
                            city = form.city,
                            address = form.address,
                            notes = form.notes,
                            photoUri = form.photoUri
                        )
                    )
                }
                savedStateHandle[KEY_CUSTOMER_ID] = customer.id
                savedStateHandle[KEY_SAVED_CUSTOMER_ID] = customer.id
                savedStateHandle[KEY_SAVED_NEEDS_MEASUREMENTS] = addMeasurements
                updateState {
                    it.copy(
                        customerId = customer.id,
                        savedCustomerId = customer.id,
                        savedCustomerNeedsMeasurements = addMeasurements
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                updateState { it.copy(error = AddCustomerError.SAVE_FAILED) }
                eventChannel.send(AddCustomerEvent.Failed)
            } finally {
                updateState { it.copy(isSaving = false) }
            }
        }
    }

    fun saveMeasurements(customerId: String, measurements: CustomerMeasurements, unit: String) {
        val values = listOf(measurements.chest, measurements.waist, measurements.hip, measurements.shoulder, measurements.sleeve, measurements.length)
        if (values.any { it.toDoubleOrNull()?.let { parsed -> parsed > 0.0 } != true }) {
            updateState { it.copy(error = AddCustomerError.MEASUREMENTS_INVALID) }
            viewModelScope.launch { eventChannel.send(AddCustomerEvent.Failed) }
            return
        }
        updateState { it.copy(error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repository.saveInitialMeasurements(customerId, measurements, unit) }
                eventChannel.send(AddCustomerEvent.MeasurementsSaved)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                eventChannel.send(AddCustomerEvent.Failed)
            }
        }
    }

    fun clearSavedCustomer() {
        savedStateHandle[KEY_SAVED_CUSTOMER_ID] = null
        savedStateHandle[KEY_SAVED_NEEDS_MEASUREMENTS] = false
        updateState { it.copy(savedCustomerId = null, savedCustomerNeedsMeasurements = false) }
    }

    private fun updateDuplicateCandidate(number: String) {
        duplicateJob?.cancel()
        updateState { it.copy(duplicateCustomer = null, isCheckingDuplicate = number.length >= MIN_PHONE_DIGITS) }
        if (number.length < MIN_PHONE_DIGITS) return
        duplicateJob = viewModelScope.launch {
            delay(DUPLICATE_QUERY_DELAY_MS)
            val duplicate = runCatching {
                withContext(Dispatchers.IO) { repository.findPotentialDuplicate(COUNTRY_CODE, number) }
            }.getOrNull()
            if (_state.value.mobileNumber == number) {
                updateState { it.copy(duplicateCustomer = duplicate, isCheckingDuplicate = false) }
            }
        }
    }

    private fun <T> update(key: String, value: T, transform: (AddCustomerUiState) -> AddCustomerUiState) {
        savedStateHandle[key] = value
        updateState(transform)
    }

    private fun updateState(transform: (AddCustomerUiState) -> AddCustomerUiState) {
        _state.value = transform(_state.value)
    }

    class Factory(private val repository: CustomerRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass.isAssignableFrom(AddCustomerViewModel::class.java))
            return AddCustomerViewModel(repository, extras.createSavedStateHandle()) as T
        }
    }

    private companion object {
        const val COUNTRY_CODE = "92"
        const val MIN_PHONE_DIGITS = 7
        const val MAX_PHONE_LENGTH = 15
        const val MAX_NAME_LENGTH = 80
        const val MAX_CITY_LENGTH = 80
        const val MAX_ADDRESS_LENGTH = 240
        const val MAX_NOTES_LENGTH = 500
        const val MAX_PHOTO_URI_LENGTH = 2000
        const val DUPLICATE_QUERY_DELAY_MS = 250L
        const val KEY_CUSTOMER_ID = "add_customer_id"
        const val KEY_NAME = "add_customer_name"
        const val KEY_MOBILE = "add_customer_mobile"
        const val KEY_WHATSAPP = "add_customer_whatsapp"
        const val KEY_SAME_WHATSAPP = "add_customer_same_whatsapp"
        const val KEY_CITY = "add_customer_city"
        const val KEY_ADDRESS = "add_customer_address"
        const val KEY_NOTES = "add_customer_notes"
        const val KEY_PHOTO_URI = "add_customer_photo_uri"
        const val KEY_SAVED_CUSTOMER_ID = "add_customer_saved_id"
        const val KEY_SAVED_NEEDS_MEASUREMENTS = "add_customer_saved_needs_measurements"
    }
}
