package com.bkuc.silaislottailor.ui.setupscreen.fragment

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.activity.result.contract.ActivityResultContracts
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentShopSetupBinding
import java.io.File
import java.io.FileOutputStream

class ShopSetupFragment : Fragment() {
    private var _binding: FragmentShopSetupBinding? = null
    private val binding get() = checkNotNull(_binding)
    private var selectedLogoUri: Uri? = null
    private var selectedMeasurementUnit = "inches"

    private val logoPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) importShopLogo(uri)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentShopSetupBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val savedSetup = SetupBackupStore.savedSetup(requireContext())
        bindSavedSetup(savedSetup)
        setupSpinners(savedSetup)
        renderMeasurementUnit()

        binding.backButton.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.shopLogoPicker.setOnClickListener {
            logoPicker.launch(arrayOf("image/*"))
        }
        binding.unitInchesButton.setOnClickListener {
            selectedMeasurementUnit = "inches"
            renderMeasurementUnit()
        }
        binding.unitCentimetersButton.setOnClickListener {
            selectedMeasurementUnit = "centimeters"
            renderMeasurementUnit()
        }
        binding.saveContinueButton.setOnClickListener {
            saveAndContinue()
        }
    }

    private fun bindSavedSetup(savedSetup: org.json.JSONObject?) {
        binding.shopNameInput.setText(savedSetup?.optString("shopName").orEmpty())
        binding.ownerNameInput.setText(savedSetup?.optString("ownerName").orEmpty())
        binding.phoneCountryCode.text = savedSetup?.optString("phoneCountryCode")
            ?.takeIf(String::isNotBlank)
            ?: "+92"
        binding.phoneNumberInput.setText(savedSetup?.optString("phoneNumber").orEmpty())
        binding.shopAddressInput.setText(savedSetup?.optString("address").orEmpty())
        selectedMeasurementUnit = savedSetup?.optString("measurementUnit")
            ?.takeIf { it == "centimeters" }
            ?: "inches"
        selectedLogoUri = savedSetup?.optString("shopLogoUri")
            ?.takeIf { it.isNotBlank() }
            ?.let { Uri.parse(it) }
        selectedLogoUri?.let { binding.shopLogoImage.setImageURI(it) }
    }

    private fun setupSpinners(savedSetup: org.json.JSONObject?) {
        val appContext = requireContext()
        val currencies = resources.getStringArray(R.array.setup_currencies).toList()
        val currencyAdapter = ArrayAdapter(appContext, R.layout.item_setup_spinner, currencies).apply {
            setDropDownViewResource(R.layout.item_setup_spinner)
        }
        binding.currencySpinner.adapter = currencyAdapter
        val savedCurrency = savedSetup?.optString("currencyCode", "PKR").orEmpty()
        val currencyIndex = currencies.indexOfFirst { it.substringBefore(" -") == savedCurrency }
        binding.currencySpinner.setSelection(currencyIndex.coerceAtLeast(0), false)

        val timeZones = resources.getStringArray(R.array.setup_time_zones).toList()
        val timeZoneAdapter = ArrayAdapter(appContext, R.layout.item_setup_spinner, timeZones).apply {
            setDropDownViewResource(R.layout.item_setup_spinner)
        }
        binding.timeZoneSpinner.adapter = timeZoneAdapter
        val savedTimeZone = savedSetup?.optString("timeZone", "Asia/Karachi").orEmpty()
        val timeZoneIndex = timeZones.indexOfFirst { it.startsWith(savedTimeZone) }
        binding.timeZoneSpinner.setSelection(timeZoneIndex.coerceAtLeast(0), false)
    }

    private fun renderMeasurementUnit() {
        val inchesSelected = selectedMeasurementUnit == "inches"
        binding.unitInchesButton.setBackgroundResource(
            if (inchesSelected) R.drawable.bg_measurement_selected else R.drawable.bg_measurement_unselected
        )
        binding.unitCentimetersButton.setBackgroundResource(
            if (inchesSelected) R.drawable.bg_measurement_unselected else R.drawable.bg_measurement_selected
        )
        binding.unitInchesButton.setTextColor(
            requireContext().getColor(if (inchesSelected) R.color.white else R.color.welcome_heading)
        )
        binding.unitCentimetersButton.setTextColor(
            requireContext().getColor(if (inchesSelected) R.color.welcome_heading else R.color.white)
        )
        binding.unitInchesButton.isSelected = inchesSelected
        binding.unitCentimetersButton.isSelected = !inchesSelected
    }

    private fun importShopLogo(uri: Uri) {
        if (!isAdded) return
        val context = context ?: return
        runCatching {
            val destination = File(context.filesDir, "shop_logo")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            } ?: error("Could not read the selected image")
            Uri.fromFile(destination)
        }.onSuccess { localUri ->
            val currentBinding = _binding ?: return@onSuccess
            selectedLogoUri = localUri
            currentBinding.shopLogoImage.setImageURI(localUri)
        }.onFailure {
            Toast.makeText(context, R.string.shop_logo_load_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveAndContinue() {
        val shopName = binding.shopNameInput.text?.toString()?.trim().orEmpty()
        val ownerName = binding.ownerNameInput.text?.toString()?.trim().orEmpty()
        if (shopName.isEmpty()) {
            binding.shopNameInput.error = getString(R.string.required_shop_name)
            binding.shopNameInput.requestFocus()
            return
        }
        if (ownerName.isEmpty()) {
            binding.ownerNameInput.error = getString(R.string.required_owner_name)
            binding.ownerNameInput.requestFocus()
            return
        }

        val currencyCode = binding.currencySpinner.selectedItem.toString().substringBefore(" -").trim()
        val timeZone = binding.timeZoneSpinner.selectedItem.toString().substringBefore(" (").trim()
        SetupBackupStore.saveShopSetup(
            context = requireContext(),
            shopName = shopName,
            ownerName = ownerName,
            phoneCountryCode = binding.phoneCountryCode.text.toString(),
            phoneNumber = binding.phoneNumberInput.text?.toString().orEmpty(),
            address = binding.shopAddressInput.text?.toString().orEmpty(),
            currencyCode = currencyCode,
            measurementUnit = selectedMeasurementUnit,
            timeZone = timeZone,
            shopLogoUri = selectedLogoUri?.toString()
        )
        parentFragmentManager.beginTransaction()
            .replace(R.id.setup_container, WorkingHoursFragment())
            .addToBackStack("working_hours")
            .commit()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
