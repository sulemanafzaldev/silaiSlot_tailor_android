package com.bkuc.silaislottailor.ui.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.bkuc.silaislottailor.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class GarmentOption(
    val type: String,
    val labelResource: Int?,
    val customLabel: String?,
    val iconResource: Int,
    val isCustom: Boolean
)

data class SelectGarmentState(
    val customerName: String,
    val customerId: String,
    val customerIsActive: Boolean,
    val options: List<GarmentOption>,
    val selectedGarmentType: String?
)

enum class AddCustomGarmentResult { ADDED, EMPTY, TOO_LONG, ALREADY_EXISTS }

class SelectGarmentViewModel(private val savedStateHandle: SavedStateHandle) : ViewModel() {
    private val builtInOptions = listOf(
        GarmentOption(TYPE_SHALWAR_KAMEEZ, R.string.garment_shalwar_kameez, null, R.drawable.ic_garment_kurta, false),
        GarmentOption(TYPE_PANT_SHIRT, R.string.garment_pant_shirt, null, R.drawable.ic_garment_shirt, false),
        GarmentOption(TYPE_KURTA, R.string.garment_kurta, null, R.drawable.ic_garment_kurta, false),
        GarmentOption(TYPE_WAISTCOAT, R.string.garment_waistcoat, null, R.drawable.ic_garment_vest, false),
        GarmentOption(TYPE_SHIRT, R.string.garment_shirt, null, R.drawable.ic_garment_shirt, false),
        GarmentOption(TYPE_TROUSER, R.string.garment_trouser, null, R.drawable.ic_garment_trouser, false),
        GarmentOption(TYPE_COAT_BLAZER, R.string.garment_coat_blazer, null, R.drawable.ic_garment_shirt, false),
        GarmentOption(TYPE_SHERWANI, R.string.garment_sherwani, null, R.drawable.ic_garment_kurta, false)
    )

    private val mutableState = MutableStateFlow(createInitialState())
    val state = mutableState.asStateFlow()

    fun selectGarment(type: String) {
        if (mutableState.value.options.none { it.type == type }) return
        savedStateHandle[KEY_SELECTED_GARMENT] = type
        mutableState.value = mutableState.value.copy(selectedGarmentType = type)
    }

    fun addCustomGarment(rawName: String): AddCustomGarmentResult {
        val name = rawName.trim().replace(WHITESPACE, " ")
        if (name.isBlank()) return AddCustomGarmentResult.EMPTY
        if (name.length > MAX_CUSTOM_GARMENT_LENGTH) return AddCustomGarmentResult.TOO_LONG
        if (mutableState.value.options.any { normalize(it.type) == normalize(name) }) {
            return AddCustomGarmentResult.ALREADY_EXISTS
        }

        val option = GarmentOption(
            type = name,
            labelResource = null,
            customLabel = name,
            iconResource = R.drawable.ic_garment_shirt,
            isCustom = true
        )
        mutableState.value = mutableState.value.copy(
            options = mutableState.value.options + option,
            selectedGarmentType = option.type
        )
        savedStateHandle[KEY_SELECTED_GARMENT] = option.type
        savedStateHandle[KEY_CUSTOM_GARMENT_TYPES] = ArrayList(
            mutableState.value.options.filter(GarmentOption::isCustom).map(GarmentOption::type)
        )
        return AddCustomGarmentResult.ADDED
    }

    private fun createInitialState(): SelectGarmentState {
        val savedTypes = savedStateHandle.get<ArrayList<String>>(ARG_SAVED_GARMENT_TYPES).orEmpty() +
            savedStateHandle.get<ArrayList<String>>(KEY_CUSTOM_GARMENT_TYPES).orEmpty()
        val customTypes = savedTypes
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(::normalize)
            .filter { saved -> builtInOptions.none { normalize(it.type) == normalize(saved) } }
            .map { name ->
                GarmentOption(name, null, name, R.drawable.ic_garment_shirt, isCustom = true)
            }
        val options = builtInOptions + customTypes
        val requestedType = savedStateHandle.get<String>(KEY_SELECTED_GARMENT)
            ?: savedStateHandle.get<String>(ARG_INITIAL_GARMENT_TYPE)
        val selectedType = options.firstOrNull { it.type == requestedType }?.type ?: builtInOptions.first().type
        return SelectGarmentState(
            customerName = savedStateHandle.get<String>(ARG_CUSTOMER_NAME).orEmpty(),
            customerId = savedStateHandle.get<String>(ARG_CUSTOMER_ID).orEmpty(),
            customerIsActive = savedStateHandle.get<Boolean>(ARG_CUSTOMER_ACTIVE) ?: true,
            options = options,
            selectedGarmentType = selectedType
        )
    }

    private fun normalize(value: String): String = value
        .uppercase(Locale.ROOT)
        .replace(NON_ALPHANUMERIC, "_")
        .trim('_')

    class Factory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass.isAssignableFrom(SelectGarmentViewModel::class.java))
            return SelectGarmentViewModel(extras.createSavedStateHandle()) as T
        }
    }

    companion object {
        const val ARG_CUSTOMER_NAME = "select_garment_customer_name"
        const val ARG_CUSTOMER_ID = "select_garment_customer_id"
        const val ARG_CUSTOMER_ACTIVE = "select_garment_customer_active"
        const val ARG_SAVED_GARMENT_TYPES = "select_garment_saved_types"
        const val ARG_INITIAL_GARMENT_TYPE = "select_garment_initial_type"
        private const val KEY_SELECTED_GARMENT = "select_garment_selected_type"
        private const val KEY_CUSTOM_GARMENT_TYPES = "select_garment_custom_types"
        private const val MAX_CUSTOM_GARMENT_LENGTH = 40
        private val WHITESPACE = Regex("\\s+")
        private val NON_ALPHANUMERIC = Regex("[^A-Z0-9]+")
        private const val TYPE_SHALWAR_KAMEEZ = "SHALWAR_KAMEEZ"
        private const val TYPE_PANT_SHIRT = "PANT_SHIRT"
        private const val TYPE_KURTA = "KURTA"
        private const val TYPE_WAISTCOAT = "WAISTCOAT"
        private const val TYPE_SHIRT = "SHIRT"
        private const val TYPE_TROUSER = "TROUSER"
        private const val TYPE_COAT_BLAZER = "COAT_BLAZER"
        private const val TYPE_SHERWANI = "SHERWANI"
    }
}
