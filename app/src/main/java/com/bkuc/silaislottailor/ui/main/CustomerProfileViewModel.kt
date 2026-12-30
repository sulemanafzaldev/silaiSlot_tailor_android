package com.bkuc.silaislottailor.ui.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.bkuc.silaislottailor.data.CustomerMeasurements
import com.bkuc.silaislottailor.data.database.CustomerEntity
import com.bkuc.silaislottailor.data.repository.CustomerProfileData
import com.bkuc.silaislottailor.data.repository.CustomerRepository
import com.bkuc.silaislottailor.data.repository.NewCustomerDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CustomerProfileTab { MEASUREMENTS, ORDERS, PAYMENTS }

sealed interface CustomerProfileState {
    data object Loading : CustomerProfileState
    data object NotFound : CustomerProfileState
    data object Failed : CustomerProfileState
    data class Ready(
        val profile: CustomerProfileData,
        val selectedTab: CustomerProfileTab,
        val isSaving: Boolean
    ) : CustomerProfileState
}

sealed interface CustomerProfileEvent {
    data object CustomerUpdated : CustomerProfileEvent
    data object MeasurementSaved : CustomerProfileEvent
    data object MeasurementInvalid : CustomerProfileEvent
    data object SaveFailed : CustomerProfileEvent
}

class CustomerProfileViewModel(
    private val customerId: String,
    private val repository: CustomerRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val selectedTab = MutableStateFlow(
        savedStateHandle.get<String>(KEY_SELECTED_TAB)?.let { stored ->
            runCatching { CustomerProfileTab.valueOf(stored) }.getOrNull()
        } ?: CustomerProfileTab.MEASUREMENTS
    )
    private val isSaving = MutableStateFlow(false)
    private val profileState = MutableStateFlow<CustomerProfileState>(CustomerProfileState.Loading)
    private val eventChannel = Channel<CustomerProfileEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    val state = combine(profileState, selectedTab, isSaving) { profile, tab, saving ->
        when (profile) {
            CustomerProfileState.Loading -> CustomerProfileState.Loading
            CustomerProfileState.NotFound -> CustomerProfileState.NotFound
            CustomerProfileState.Failed -> CustomerProfileState.Failed
            is CustomerProfileState.Ready -> profile.copy(selectedTab = tab, isSaving = saving)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CustomerProfileState.Loading)

    init {
        viewModelScope.launch {
            try {
                repository.observeProfile(customerId).collect { data ->
                    profileState.value = data.customer?.let { CustomerProfileState.Ready(data, selectedTab.value, false) }
                        ?: CustomerProfileState.NotFound
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                profileState.value = CustomerProfileState.Failed
            }
        }
    }

    fun selectTab(tab: CustomerProfileTab) {
        selectedTab.value = tab
        savedStateHandle[KEY_SELECTED_TAB] = tab.name
    }

    fun refreshLegacyOrderState() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.refreshLegacyOrderState(customerId) }
        }
    }

    fun updateCustomer(details: NewCustomerDetails) {
        if (isSaving.value) return
        isSaving.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repository.updateCustomerDetails(customerId, details) }
                eventChannel.send(CustomerProfileEvent.CustomerUpdated)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                eventChannel.send(CustomerProfileEvent.SaveFailed)
            } finally {
                isSaving.value = false
            }
        }
    }

    fun saveMeasurementVersion(
        measurements: CustomerMeasurements,
        measurementUnit: String,
        garmentType: String,
        fitNotes: String = ""
    ) {
        val values = listOf(measurements.chest, measurements.waist, measurements.hip, measurements.shoulder, measurements.sleeve, measurements.length)
        if (values.any { it.toDoubleOrNull()?.let { value -> value > 0.0 } != true }) {
            viewModelScope.launch { eventChannel.send(CustomerProfileEvent.MeasurementInvalid) }
            return
        }
        if (isSaving.value) return
        isSaving.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    repository.saveInitialMeasurements(customerId, measurements, measurementUnit, garmentType, fitNotes)
                }
                eventChannel.send(CustomerProfileEvent.MeasurementSaved)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                eventChannel.send(CustomerProfileEvent.SaveFailed)
            } finally {
                isSaving.value = false
            }
        }
    }

    class Factory(
        private val customerId: String,
        private val repository: CustomerRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass.isAssignableFrom(CustomerProfileViewModel::class.java))
            return CustomerProfileViewModel(customerId, repository, extras.createSavedStateHandle()) as T
        }
    }

    private companion object {
        const val KEY_SELECTED_TAB = "customer_profile_selected_tab"
    }
}
