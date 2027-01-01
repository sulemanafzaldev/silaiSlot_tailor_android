package com.bkuc.silaislottailor.ui.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.database.MeasurementEntity
import com.bkuc.silaislottailor.data.repository.CustomerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

data class MeasurementFieldSpec(
    val key: String,
    val labelResource: Int,
    val tagResource: Int
)

data class MeasurementSectionSpec(
    val key: String,
    val titleResource: Int?,
    val customTitle: String?,
    val diagramResource: Int?,
    val fields: List<MeasurementFieldSpec>
)

data class MeasurementPreferenceSpec(
    val key: String,
    val titleResource: Int,
    val optionResources: List<Int>
)

data class MeasurementEntryState(
    val customerId: String,
    val customerName: String = "",
    val garmentType: String,
    val garmentName: String,
    val unit: String,
    val sections: List<MeasurementSectionSpec>,
    val preferences: List<MeasurementPreferenceSpec>,
    val values: Map<String, String> = emptyMap(),
    val selectedPreferences: Map<String, String> = emptyMap(),
    val specialInstructions: String = "",
    val hasPreviousMeasurements: Boolean = false,
    val isSaving: Boolean = false
)

sealed interface MeasurementEntryEvent {
    data class Saved(val createOrder: Boolean) : MeasurementEntryEvent
    data class Invalid(val fields: List<String>) : MeasurementEntryEvent
    data object PreviousMeasurementsUnavailable : MeasurementEntryEvent
    data object PreviousMeasurementsLoaded : MeasurementEntryEvent
    data object SaveFailed : MeasurementEntryEvent
}

class MeasurementEntryViewModel(
    private val customerId: String,
    private val garmentType: String,
    private val garmentName: String,
    private val isEditing: Boolean,
    private val defaultUnit: String,
    private val repository: CustomerRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val sections = measurementSections(garmentType)
    private val preferences = measurementPreferences()
    private val savedValues = savedStateHandle.get<HashMap<String, String>>(KEY_VALUES).orEmpty()
    private val savedPreferences = savedStateHandle.get<HashMap<String, String>>(KEY_PREFERENCES).orEmpty()
    private val savedUnit = savedStateHandle.get<String>(KEY_UNIT) ?: defaultUnit
    private val mutableState = MutableStateFlow(
        MeasurementEntryState(
            customerId = customerId,
            garmentType = garmentType,
            garmentName = garmentName,
            unit = savedUnit,
            sections = sections,
            preferences = preferences,
            values = savedValues,
            selectedPreferences = savedPreferences,
            specialInstructions = savedStateHandle.get<String>(KEY_NOTES).orEmpty()
        )
    )
    private val eventChannel = Channel<MeasurementEntryEvent>(Channel.BUFFERED)
    private var latestPrevious: MeasurementEntity? = null
    val state = mutableState.asStateFlow()
    val events = eventChannel.receiveAsFlow()

    init {
        viewModelScope.launch {
            try {
                repository.observeProfile(customerId).collect { profile ->
                    val record = profile.measurements
                        .filter { it.garmentType.equals(garmentType, ignoreCase = true) }
                        .maxByOrNull(MeasurementEntity::capturedAt)
                    latestPrevious = record
                    mutableState.value = mutableState.value.copy(
                        customerName = profile.customer?.name.orEmpty(),
                        hasPreviousMeasurements = record != null
                    )
                    if (isEditing && record != null && !savedStateHandle.get<Boolean>(KEY_EDIT_PREFILLED).orFalse()) {
                        val values = parseValues(record)
                        val sourceUnit = record.measurementUnit
                        val convertedValues = convertValues(values, sourceUnit, mutableState.value.unit)
                        val selectedPreferences = parsePreferences(record)
                        val notes = record.fitNotes.ifBlank {
                            runCatching { JSONObject(record.measurementsJson).optString("specialInstructions") }.getOrDefault("")
                        }
                        updateState(
                            mutableState.value.copy(
                                values = convertedValues,
                                selectedPreferences = selectedPreferences,
                                specialInstructions = notes
                            )
                        )
                        savedStateHandle[KEY_EDIT_PREFILLED] = true
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // The form remains editable; Room errors are reported when saving.
            }
        }
    }

    fun updateMeasurement(key: String, value: String) {
        updateState(mutableState.value.copy(values = mutableState.value.values + (key to value)))
    }

    fun updateSpecialInstructions(value: String) {
        updateState(mutableState.value.copy(specialInstructions = value.take(MAX_INSTRUCTIONS_LENGTH)))
    }

    fun selectUnit(unit: String) {
        val current = mutableState.value
        if (current.unit.equals(unit, ignoreCase = true)) return
        updateState(current.copy(unit = unit, values = convertValues(current.values, current.unit, unit)))
    }

    fun selectPreference(key: String, value: String) {
        val current = mutableState.value
        val selected = if (current.selectedPreferences[key] == value) {
            current.selectedPreferences - key
        } else {
            current.selectedPreferences + (key to value)
        }
        updateState(current.copy(selectedPreferences = selected))
    }

    fun usePreviousMeasurements() {
        val record = latestPrevious
        if (record == null) {
            viewModelScope.launch { eventChannel.send(MeasurementEntryEvent.PreviousMeasurementsUnavailable) }
            return
        }
        val current = mutableState.value
        updateState(
            current.copy(
                values = convertValues(parseValues(record), record.measurementUnit, current.unit),
                selectedPreferences = parsePreferences(record),
                specialInstructions = record.fitNotes.ifBlank {
                    runCatching { JSONObject(record.measurementsJson).optString("specialInstructions") }.getOrDefault("")
                }
            )
        )
        viewModelScope.launch { eventChannel.send(MeasurementEntryEvent.PreviousMeasurementsLoaded) }
    }

    fun save(createOrder: Boolean) {
        val current = mutableState.value
        if (current.isSaving) return
        val invalidKeys = current.sections.flatMap(MeasurementSectionSpec::fields)
            .map(MeasurementFieldSpec::key)
            .filter { key -> current.values[key]?.toDoubleOrNull()?.let { it.isFinite() && it > 0.0 && it <= MAX_MEASUREMENT_VALUE } != true }
        if (invalidKeys.isNotEmpty()) {
            viewModelScope.launch { eventChannel.send(MeasurementEntryEvent.Invalid(invalidKeys)) }
            return
        }

        updateState(current.copy(isSaving = true))
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    repository.saveGarmentMeasurements(
                        customerId = customerId,
                        garmentType = garmentType,
                        measurementUnit = current.unit,
                        values = current.values,
                        preferences = current.selectedPreferences,
                        fitNotes = current.specialInstructions.trim()
                    )
                }
                eventChannel.send(MeasurementEntryEvent.Saved(createOrder))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                eventChannel.send(MeasurementEntryEvent.SaveFailed)
            } finally {
                updateState(mutableState.value.copy(isSaving = false))
            }
        }
    }

    private fun updateState(next: MeasurementEntryState) {
        mutableState.value = next
        savedStateHandle[KEY_VALUES] = HashMap(next.values)
        savedStateHandle[KEY_PREFERENCES] = HashMap(next.selectedPreferences)
        savedStateHandle[KEY_UNIT] = next.unit
        savedStateHandle[KEY_NOTES] = next.specialInstructions
    }

    private fun parseValues(record: MeasurementEntity): Map<String, String> = runCatching {
        val root = JSONObject(record.measurementsJson)
        val storedValues = root.optJSONObject("values") ?: root
        sections.flatMap(MeasurementSectionSpec::fields).mapNotNull { field ->
            val legacyKey = when (field.key) {
                "kameez_length", "shirt_length", "kurta_length" -> "length"
                "kameez_shoulder", "shirt_shoulder" -> "shoulder"
                "kameez_chest", "shirt_chest" -> "chest"
                "kameez_waist", "shirt_waist" -> "waist"
                "kameez_hip" -> "hip"
                "kameez_sleeve", "shirt_sleeve" -> "sleeve"
                else -> field.key.removePrefix("pant_").removePrefix("trouser_")
            }
            val value = storedValues.optString(field.key).ifBlank { storedValues.optString(legacyKey) }
            value.takeIf(String::isNotBlank)?.let { field.key to it }
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun parsePreferences(record: MeasurementEntity): Map<String, String> = runCatching {
        val stored = JSONObject(record.measurementsJson).optJSONObject("preferences") ?: return@runCatching emptyMap()
        preferences.mapNotNull { preference ->
            stored.optString(preference.key).takeIf(String::isNotBlank)?.let { preference.key to it }
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun convertValues(values: Map<String, String>, from: String, to: String): Map<String, String> {
        if (from.equals(to, ignoreCase = true)) return values
        val multiply = from.isInchesUnit() && to.isCentimetersUnit()
        val divide = from.isCentimetersUnit() && to.isInchesUnit()
        if (!multiply && !divide) return values
        return values.mapValues { (_, raw) ->
            val amount = raw.toBigDecimalOrNull() ?: return@mapValues raw
            val converted = if (multiply) amount.multiply(INCH_TO_CM) else amount.divide(INCH_TO_CM, 4, RoundingMode.HALF_UP)
            converted.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        }
    }

    class Factory(
        private val customerId: String,
        private val garmentType: String,
        private val garmentName: String,
        private val isEditing: Boolean,
        private val defaultUnit: String,
        private val repository: CustomerRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            require(modelClass.isAssignableFrom(MeasurementEntryViewModel::class.java))
            return MeasurementEntryViewModel(
                customerId,
                garmentType,
                garmentName,
                isEditing,
                defaultUnit,
                repository,
                extras.createSavedStateHandle()
            ) as T
        }
    }

    private fun Boolean?.orFalse() = this == true

    private fun String.isInchesUnit() = contains("inch", ignoreCase = true) || equals("in", ignoreCase = true)
    private fun String.isCentimetersUnit() = contains("cent", ignoreCase = true) || equals("cm", ignoreCase = true)

    companion object {
        const val UNIT_INCHES = "Inches"
        const val UNIT_CENTIMETERS = "Centimeters"
        private const val KEY_VALUES = "measurement_entry_values"
        private const val KEY_PREFERENCES = "measurement_entry_preferences"
        private const val KEY_UNIT = "measurement_entry_unit"
        private const val KEY_NOTES = "measurement_entry_notes"
        private const val KEY_EDIT_PREFILLED = "measurement_entry_edit_prefilled"
        private const val MAX_MEASUREMENT_VALUE = 1000.0
        private const val MAX_INSTRUCTIONS_LENGTH = 500
        private val INCH_TO_CM = BigDecimal("2.54")

        fun measurementSections(garmentType: String): List<MeasurementSectionSpec> {
            val flat = R.string.measurement_tag_flat
            val full = R.string.measurement_tag_full
            fun field(key: String, label: Int, tag: Int = full) = MeasurementFieldSpec(key, label, tag)
            fun section(key: String, title: Int, diagram: Int?, fields: List<MeasurementFieldSpec>) =
                MeasurementSectionSpec(key, title, null, diagram, fields)

            val kameez = section(
                "kameez", R.string.measurement_kameez_section, R.drawable.ic_measurement_kameez_guide,
                listOf(
                    field("kameez_length", R.string.length_measurement, flat),
                    field("kameez_shoulder", R.string.shoulder_measurement, flat),
                    field("kameez_chest", R.string.chest_measurement),
                    field("kameez_waist", R.string.waist_measurement),
                    field("kameez_hip", R.string.hip_measurement),
                    field("kameez_sleeve", R.string.sleeve_measurement, flat),
                    field("kameez_neck", R.string.neck_measurement),
                    field("kameez_cuff", R.string.cuff_measurement),
                    field("kameez_armhole", R.string.armhole_measurement),
                    field("kameez_width", R.string.measurement_width_label, flat)
                )
            )
            val shalwar = section(
                "shalwar", R.string.measurement_shalwar_section, R.drawable.ic_measurement_shalwar_guide,
                listOf(
                    field("shalwar_length", R.string.length_measurement, flat),
                    field("shalwar_waist", R.string.waist_measurement),
                    field("shalwar_hip", R.string.hip_measurement),
                    field("shalwar_pauncha", R.string.measurement_pauncha_label, flat),
                    field("shalwar_thigh", R.string.measurement_thigh_label),
                    field("shalwar_rise", R.string.measurement_rise_label, flat)
                )
            )
            val shirtFields = listOf(
                field("shirt_length", R.string.length_measurement, flat),
                field("shirt_shoulder", R.string.shoulder_measurement, flat),
                field("shirt_chest", R.string.chest_measurement),
                field("shirt_waist", R.string.waist_measurement),
                field("shirt_sleeve", R.string.sleeve_measurement, flat),
                field("shirt_cuff", R.string.cuff_measurement),
                field("shirt_neck", R.string.neck_measurement),
                field("shirt_armhole", R.string.armhole_measurement)
            )
            val pantFields = listOf(
                field("pant_length", R.string.length_measurement, flat),
                field("pant_waist", R.string.waist_measurement),
                field("pant_hip", R.string.hip_measurement),
                field("pant_thigh", R.string.measurement_thigh_label),
                field("pant_rise", R.string.measurement_rise_label, flat),
                field("pant_knee", R.string.measurement_knee_label),
                field("pant_bottom", R.string.measurement_bottom_label, flat)
            )
            return when (garmentType.uppercase(Locale.ROOT)) {
                "SHALWAR_KAMEEZ" -> listOf(kameez, shalwar)
                "PANT_SHIRT" -> listOf(
                    section("shirt", R.string.measurement_shirt_section, null, shirtFields),
                    section("pant", R.string.measurement_pant_section, R.drawable.ic_measurement_shalwar_guide, pantFields)
                )
                "TROUSER" -> listOf(section("trouser", R.string.measurement_pant_section, R.drawable.ic_measurement_shalwar_guide, pantFields.map { it.copy(key = it.key.replace("pant_", "trouser_")) }))
                "SHIRT" -> listOf(section("shirt", R.string.measurement_shirt_section, null, shirtFields))
                "KURTA" -> listOf(section("upper", R.string.measurement_kurta_section, R.drawable.ic_measurement_kameez_guide, shirtFields))
                "SHERWANI" -> listOf(section("upper", R.string.measurement_sherwani_section, R.drawable.ic_measurement_kameez_guide, shirtFields))
                else -> listOf(
                    MeasurementSectionSpec(
                        key = "garment",
                        titleResource = null,
                        customTitle = garmentNameForTitle(garmentType),
                        diagramResource = if (garmentType.contains("waistcoat", true) || garmentType.contains("coat", true)) R.drawable.ic_measurement_kameez_guide else null,
                        fields = listOf(
                            field("length", R.string.length_measurement, flat),
                            field("shoulder", R.string.shoulder_measurement, flat),
                            field("chest", R.string.chest_measurement),
                            field("waist", R.string.waist_measurement),
                            field("hip", R.string.hip_measurement),
                            field("sleeve", R.string.sleeve_measurement, flat)
                        )
                    )
                )
            }
        }

        private fun measurementPreferences() = listOf(
            MeasurementPreferenceSpec("collar", R.string.measurement_collar_style, listOf(R.string.measurement_band_collar, R.string.measurement_shirt_collar, R.string.measurement_round_neck)),
            MeasurementPreferenceSpec("sleeveStyle", R.string.measurement_sleeve_style, listOf(R.string.measurement_full_sleeve, R.string.measurement_half_sleeve)),
            MeasurementPreferenceSpec("fitting", R.string.measurement_fitting, listOf(R.string.measurement_slim_fit, R.string.measurement_regular_fit, R.string.measurement_loose_fit)),
            MeasurementPreferenceSpec("pocket", R.string.measurement_pocket_options, listOf(R.string.measurement_front_pocket, R.string.measurement_side_pockets, R.string.measurement_no_pocket))
        )

        private fun garmentNameForTitle(type: String): String = type
            .replace('_', ' ')
            .lowercase(Locale.getDefault())
            .split(Regex("\\s+"))
            .joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
    }
}
