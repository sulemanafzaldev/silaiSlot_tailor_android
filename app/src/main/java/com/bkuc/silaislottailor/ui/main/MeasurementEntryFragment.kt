package com.bkuc.silaislottailor.ui.main

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.data.repository.CustomerRepository
import com.bkuc.silaislottailor.databinding.FragmentMeasurementEntryBinding
import com.bkuc.silaislottailor.databinding.ItemMeasurementInputBinding
import com.bkuc.silaislottailor.databinding.ItemMeasurementSectionBinding
import com.intuit.sdp.R as SdpR
import com.intuit.ssp.R as SspR
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MeasurementEntryFragment : Fragment() {
    private var _binding: FragmentMeasurementEntryBinding? = null
    private val binding get() = checkNotNull(_binding)
    private lateinit var viewModel: MeasurementEntryViewModel
    private val measurementInputs = linkedMapOf<String, ItemMeasurementInputBinding>()
    private val preferenceChips = linkedMapOf<String, TextView>()
    private var specialInstructionsWatcher: TextWatcher? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = requireArguments()
        val customerId = args.getString(ARG_CUSTOMER_ID).orEmpty()
        val garmentType = args.getString(ARG_GARMENT_TYPE).orEmpty()
        val garmentName = garmentDisplayName(garmentType)
        val defaultUnit = configuredMeasurementUnit()
        viewModel = ViewModelProvider(
            this,
            MeasurementEntryViewModel.Factory(
                customerId = customerId,
                garmentType = garmentType,
                garmentName = garmentName,
                isEditing = args.getBoolean(ARG_IS_EDITING),
                defaultUnit = defaultUnit,
                repository = CustomerRepository(requireContext())
            )
        )[MeasurementEntryViewModel::class.java]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMeasurementEntryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.backButton.setOnClickListener { (activity as? MainActivity)?.returnFromMeasurementEntry() }
        binding.usePreviousIconButton.setOnClickListener { viewModel.usePreviousMeasurements() }
        binding.usePreviousButton.setOnClickListener { viewModel.usePreviousMeasurements() }
        binding.unitInches.setOnClickListener { viewModel.selectUnit(MeasurementEntryViewModel.UNIT_INCHES) }
        binding.unitCentimeters.setOnClickListener { viewModel.selectUnit(MeasurementEntryViewModel.UNIT_CENTIMETERS) }
        binding.saveMeasurementsButton.setOnClickListener { viewModel.save(createOrder = false) }
        binding.saveAndCreateOrderButton.setOnClickListener { viewModel.save(createOrder = true) }
        buildMeasurementSections()
        buildPreferenceGroups()
        bindNotesInput()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::render) }
                launch { viewModel.events.collect(::handleEvent) }
            }
        }
    }

    private fun buildMeasurementSections() {
        binding.measurementSections.removeAllViews()
        viewModel.state.value.sections.forEach { section ->
            val sectionBinding = ItemMeasurementSectionBinding.inflate(layoutInflater, binding.measurementSections, false)
            val sectionTitle = section.titleResource?.let(::getString)
                ?: getString(R.string.measurement_garment_section, section.customTitle.orEmpty())
            sectionBinding.sectionTitle.text = sectionTitle
            section.diagramResource?.let { image ->
                sectionBinding.measurementDiagram.setImageResource(image)
                sectionBinding.measurementDiagram.visibility = View.VISIBLE
                sectionBinding.measurementDiagramLegend.visibility = View.VISIBLE
            }
            sectionBinding.sectionHeader.setOnClickListener {
                val expanded = sectionBinding.sectionContent.visibility != View.VISIBLE
                sectionBinding.sectionContent.visibility = if (expanded) View.VISIBLE else View.GONE
                sectionBinding.sectionChevron.rotation = if (expanded) 0f else 180f
            }

            val fields = section.fields
            fields.chunked(FIELDS_PER_ROW).forEachIndexed { rowIndex, rowFields ->
                val row = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.HORIZONTAL
                    weightSum = FIELDS_PER_ROW.toFloat()
                }
                rowFields.forEachIndexed { fieldIndex, field ->
                    val item = ItemMeasurementInputBinding.inflate(layoutInflater, row, false)
                    val index = rowIndex * FIELDS_PER_ROW + fieldIndex + 1
                    val groupName = section.customTitle
                        ?: sectionTitle.substringBeforeLast(" Measurements")
                    item.measurementLabel.text = getString(
                        R.string.measurement_field_label,
                        index,
                        getString(field.labelResource),
                        groupName
                    )
                    item.measurementValue.id = View.generateViewId()
                    item.measurementLabel.labelFor = item.measurementValue.id
                    item.measurementFitTag.setText(field.tagResource)
                    item.measurementValue.setOnFocusChangeListener { _, hasFocus ->
                        if (hasFocus) item.measurementValue.error = null
                    }
                    item.measurementValue.addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            viewModel.updateMeasurement(field.key, s?.toString().orEmpty())
                        }
                        override fun afterTextChanged(s: Editable?) = Unit
                    })
                    item.root.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (fieldIndex == 0) marginEnd = resources.getDimensionPixelSize(SdpR.dimen._3sdp)
                        else marginStart = resources.getDimensionPixelSize(SdpR.dimen._3sdp)
                    }
                    measurementInputs[field.key] = item
                    row.addView(item.root)
                }
                if (rowFields.size < FIELDS_PER_ROW) {
                    row.addView(View(requireContext()), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
                sectionBinding.measurementFieldGrid.addView(
                    row,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (rowIndex > 0) topMargin = resources.getDimensionPixelSize(SdpR.dimen._5sdp)
                    }
                )
            }
            binding.measurementSections.addView(sectionBinding.root)
        }
    }

    private fun buildPreferenceGroups() {
        binding.stitchingPreferences.removeAllViews()
        viewModel.state.value.preferences.forEachIndexed { groupIndex, group ->
            val groupContainer = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
            val title = TextView(requireContext()).apply {
                text = getString(group.titleResource)
                setTextColor(ContextCompat.getColor(requireContext(), R.color.welcome_heading))
                setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(SspR.dimen._9ssp))
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            }
            groupContainer.addView(title)
            val scroll = HorizontalScrollView(requireContext()).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(0, resources.getDimensionPixelSize(SdpR.dimen._2sdp), 0, 0)
            }
            val chipRow = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
            group.optionResources.forEachIndexed { optionIndex, optionResource ->
                val optionText = getString(optionResource)
                val chip = TextView(requireContext()).apply {
                    text = optionText
                    gravity = android.view.Gravity.CENTER
                    minHeight = resources.getDimensionPixelSize(SdpR.dimen._48sdp)
                    setPadding(
                        resources.getDimensionPixelSize(SdpR.dimen._8sdp),
                        resources.getDimensionPixelSize(SdpR.dimen._3sdp),
                        resources.getDimensionPixelSize(SdpR.dimen._8sdp),
                        resources.getDimensionPixelSize(SdpR.dimen._3sdp)
                    )
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(SspR.dimen._9ssp))
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.welcome_heading))
                    isClickable = true
                    isFocusable = true
                    background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_measurement_unselected)
                    contentDescription = getString(R.string.measurement_preference_choice, getString(group.titleResource), optionText)
                    setOnClickListener { viewModel.selectPreference(group.key, optionText) }
                }
                val chipParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (optionIndex > 0) marginStart = resources.getDimensionPixelSize(SdpR.dimen._4sdp)
                }
                chipRow.addView(chip, chipParams)
                preferenceChips[preferenceChipKey(group.key, optionText)] = chip
            }
            scroll.addView(chipRow)
            groupContainer.addView(scroll)
            binding.stitchingPreferences.addView(
                groupContainer,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (groupIndex > 0) topMargin = resources.getDimensionPixelSize(SdpR.dimen._5sdp)
                }
            )
        }
    }

    private fun bindNotesInput() {
        specialInstructionsWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                viewModel.updateSpecialInstructions(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }.also(binding.specialInstructionsInput::addTextChangedListener)
    }

    private fun render(state: MeasurementEntryState) {
        binding.screenTitle.text = state.garmentName
        binding.customerName.text = state.customerName
        binding.customerId.text = getString(R.string.select_garment_customer_id, state.customerId)
        binding.customerInitials.text = initials(state.customerName)
        binding.versionDate.text = SimpleDateFormat(DATE_FORMAT, Locale.getDefault()).format(Date())
        renderUnit(state.unit)
        state.values.forEach { (key, value) ->
            val input = measurementInputs[key]?.measurementValue ?: return@forEach
            if (input.text?.toString() != value) input.setText(value)
        }
        measurementInputs.forEach { (key, field) ->
            field.measurementUnit.text = if (state.unit == MeasurementEntryViewModel.UNIT_CENTIMETERS) "cm" else "in"
            if (key !in state.values && field.measurementValue.text?.isNotEmpty() == true) field.measurementValue.setText("")
        }
        state.preferences.forEach { group ->
            group.optionResources.forEach { resource ->
                val text = getString(resource)
                val selected = state.selectedPreferences[group.key] == text
                preferenceChips[preferenceChipKey(group.key, text)]?.apply {
                    setBackgroundResource(if (selected) R.drawable.bg_measurement_selected else R.drawable.bg_measurement_unselected)
                    setTextColor(ContextCompat.getColor(requireContext(), if (selected) R.color.white else R.color.welcome_heading))
                }
            }
        }
        if (binding.specialInstructionsInput.text?.toString() != state.specialInstructions) {
            binding.specialInstructionsInput.setText(state.specialInstructions)
        }
        binding.usePreviousButton.isEnabled = state.hasPreviousMeasurements && !state.isSaving
        binding.usePreviousIconButton.isEnabled = state.hasPreviousMeasurements && !state.isSaving
        binding.usePreviousButton.alpha = if (state.hasPreviousMeasurements) 1f else 0.65f
        binding.usePreviousIconButton.alpha = if (state.hasPreviousMeasurements) 1f else 0.65f
        binding.saveMeasurementsButton.isEnabled = !state.isSaving
        binding.saveAndCreateOrderButton.isEnabled = !state.isSaving
        binding.saveMeasurementsButton.text = if (state.isSaving) getString(R.string.saving) else getString(R.string.save_measurements)
        binding.saveAndCreateOrderButton.isEnabled = !state.isSaving
    }

    private fun renderUnit(unit: String) {
        val inchesSelected = unit == MeasurementEntryViewModel.UNIT_INCHES
        binding.unitInches.setBackgroundResource(if (inchesSelected) R.drawable.bg_measurement_selected else R.drawable.bg_measurement_unselected)
        binding.unitCentimeters.setBackgroundResource(if (inchesSelected) R.drawable.bg_measurement_unselected else R.drawable.bg_measurement_selected)
        binding.unitInches.setTextColor(ContextCompat.getColor(requireContext(), if (inchesSelected) R.color.white else R.color.welcome_heading))
        binding.unitCentimeters.setTextColor(ContextCompat.getColor(requireContext(), if (inchesSelected) R.color.welcome_heading else R.color.white))
    }

    private fun handleEvent(event: MeasurementEntryEvent) {
        when (event) {
            is MeasurementEntryEvent.Invalid -> {
                measurementInputs.values.forEach { it.measurementValue.error = null }
                event.fields.forEach { key -> measurementInputs[key]?.measurementValue?.error = getString(R.string.measurement_values_required) }
                measurementInputs[event.fields.firstOrNull()]?.measurementValue?.requestFocus()
                Toast.makeText(requireContext(), R.string.measurement_values_required, Toast.LENGTH_SHORT).show()
            }
            MeasurementEntryEvent.PreviousMeasurementsUnavailable ->
                Toast.makeText(requireContext(), R.string.measurement_previous_unavailable, Toast.LENGTH_SHORT).show()
            MeasurementEntryEvent.PreviousMeasurementsLoaded ->
                Toast.makeText(requireContext(), R.string.measurement_previous_copied, Toast.LENGTH_SHORT).show()
            MeasurementEntryEvent.SaveFailed ->
                Toast.makeText(requireContext(), R.string.measurement_save_failed, Toast.LENGTH_LONG).show()
            is MeasurementEntryEvent.Saved -> {
                val activity = activity as? MainActivity ?: return
                Toast.makeText(requireContext(), R.string.measurement_save_success, Toast.LENGTH_SHORT).show()
                if (event.createOrder) activity.createOrderFromMeasurement(requireArguments().getString(ARG_CUSTOMER_ID).orEmpty())
                else activity.returnFromMeasurementEntry()
            }
        }
    }

    private fun configuredMeasurementUnit(): String {
        val value = SetupBackupStore.savedSetup(requireContext())?.optString("measurementUnit").orEmpty()
        return if (value.contains("cent", ignoreCase = true) || value.equals("cm", ignoreCase = true)) {
            MeasurementEntryViewModel.UNIT_CENTIMETERS
        } else MeasurementEntryViewModel.UNIT_INCHES
    }

    private fun garmentDisplayName(type: String): String {
        val resource = when (type.uppercase(Locale.ROOT)) {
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
        return resource?.let(::getString) ?: type
            .replace('_', ' ')
            .lowercase(Locale.getDefault())
            .split(Regex("\\s+"))
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase(Locale.getDefault()) } }
    }

    private fun initials(name: String) = name.trim().split(Regex("\\s+"))
        .filter(String::isNotBlank)
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

    private fun preferenceChipKey(groupKey: String, value: String) = "$groupKey|$value"

    override fun onDestroyView() {
        specialInstructionsWatcher?.let(binding.specialInstructionsInput::removeTextChangedListener)
        specialInstructionsWatcher = null
        measurementInputs.clear()
        preferenceChips.clear()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_CUSTOMER_ID = "measurement_customer_id"
        private const val ARG_GARMENT_TYPE = "measurement_garment_type"
        private const val ARG_IS_EDITING = "measurement_is_editing"
        private const val DATE_FORMAT = "dd MMM yyyy"
        private const val FIELDS_PER_ROW = 2

        fun newInstance(customerId: String, garmentType: String, isEditing: Boolean) = MeasurementEntryFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_CUSTOMER_ID, customerId)
                putString(ARG_GARMENT_TYPE, garmentType)
                putBoolean(ARG_IS_EDITING, isEditing)
            }
        }
    }
}
