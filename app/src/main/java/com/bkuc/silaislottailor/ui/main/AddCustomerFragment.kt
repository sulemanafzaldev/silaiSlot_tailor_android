package com.bkuc.silaislottailor.ui.main

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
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
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.data.repository.CustomerRepository
import com.bkuc.silaislottailor.databinding.DialogMeasurementsBinding
import com.bkuc.silaislottailor.databinding.FragmentAddCustomerBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class AddCustomerFragment : Fragment() {
    private var _binding: FragmentAddCustomerBinding? = null
    private val binding get() = checkNotNull(_binding)
    private lateinit var viewModel: AddCustomerViewModel
    private var pendingCustomerId: String? = null
    private var handledCreateId: String? = null
    private var measurementsDialog: androidx.appcompat.app.AlertDialog? = null
    private var measurementSaved = false

    private val photoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                requireContext().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.updatePhotoUri(uri.toString())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel = ViewModelProvider(
            this,
            AddCustomerViewModel.Factory(CustomerRepository(requireContext()))
        )[AddCustomerViewModel::class.java]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        handledCreateId = null
        _binding = FragmentAddCustomerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        bindListeners()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::render) }
                launch { viewModel.events.collect(::handleEvent) }
            }
        }
    }

    private fun bindListeners() {
        binding.backButton.setOnClickListener { (activity as? MainActivity)?.returnFromAddCustomer() }
        binding.photoButton.setOnClickListener { photoPicker.launch(arrayOf("image/*")) }
        binding.saveCustomerButton.setOnClickListener { viewModel.createCustomer(addMeasurements = false) }
        binding.saveAndMeasurementsButton.setOnClickListener { viewModel.createCustomer(addMeasurements = true) }
        binding.viewDuplicateButton.setOnClickListener { viewModel.state.value.duplicateCustomer?.let(::showDuplicateCustomer) }
        binding.sameWhatsappCheckbox.setOnCheckedChangeListener { _, checked -> viewModel.updateSameWhatsApp(checked) }
        binding.customerNameInput.addTextChangedListener(textWatcher(viewModel::updateName))
        binding.mobileInput.addTextChangedListener(textWatcher(viewModel::updateMobile))
        binding.whatsappInput.addTextChangedListener(textWatcher(viewModel::updateWhatsApp))
        binding.cityInput.addTextChangedListener(textWatcher(viewModel::updateCity))
        binding.addressInput.addTextChangedListener(textWatcher(viewModel::updateAddress))
        binding.customerNotesInput.addTextChangedListener(textWatcher(viewModel::updateNotes))
    }

    private fun render(state: AddCustomerUiState) {
        if (binding.customerNameInput.text?.toString() != state.name) binding.customerNameInput.setText(state.name)
        if (binding.mobileInput.text?.toString() != state.mobileNumber) binding.mobileInput.setText(state.mobileNumber)
        val displayedWhatsApp = if (state.sameWhatsAppNumber) state.mobileNumber else state.whatsAppNumber
        if (binding.whatsappInput.text?.toString() != displayedWhatsApp) binding.whatsappInput.setText(displayedWhatsApp)
        if (binding.cityInput.text?.toString() != state.city) binding.cityInput.setText(state.city)
        if (binding.addressInput.text?.toString() != state.address) binding.addressInput.setText(state.address)
        if (binding.customerNotesInput.text?.toString() != state.notes) binding.customerNotesInput.setText(state.notes)
        binding.sameWhatsappCheckbox.isChecked = state.sameWhatsAppNumber
        binding.whatsappInput.isEnabled = !state.sameWhatsAppNumber
        binding.whatsappLayout.alpha = if (state.sameWhatsAppNumber) 0.78f else 1f
        binding.customerIdValue.text = state.customerId.ifBlank { getString(R.string.loading) }
        binding.customerNameLayout.error = when (state.error) {
            AddCustomerError.NAME_REQUIRED -> getString(R.string.customer_name_required)
            else -> null
        }
        binding.mobileLayout.error = when (state.error) {
            AddCustomerError.MOBILE_REQUIRED -> getString(R.string.customer_mobile_required)
            AddCustomerError.MOBILE_INVALID -> getString(R.string.customer_mobile_invalid)
            else -> null
        }
        binding.whatsappLayout.error = if (state.error == AddCustomerError.WHATSAPP_INVALID) {
            getString(R.string.customer_whatsapp_invalid)
        } else null
        val duplicate = state.duplicateCustomer
        binding.duplicateWarningCard.visibility = if (duplicate == null) View.GONE else View.VISIBLE
        if (duplicate != null) {
            binding.duplicateWarningText.text = getString(
                R.string.customer_duplicate_details,
                duplicate.name,
                duplicate.phoneNumber
            )
        }
        binding.saveCustomerButton.isEnabled = !state.isSaving && state.customerId.isNotBlank()
        binding.saveAndMeasurementsButton.isEnabled = !state.isSaving && state.customerId.isNotBlank()
        binding.saveCustomerButton.alpha = if (state.isSaving) 0.65f else 1f
        binding.saveAndMeasurementsButton.alpha = if (state.isSaving) 0.65f else 1f
        renderPhoto(state.photoUri)
        val savedCustomerId = state.savedCustomerId
        if (!savedCustomerId.isNullOrBlank() && handledCreateId != savedCustomerId) {
            handledCreateId = savedCustomerId
            if (state.savedCustomerNeedsMeasurements) {
                pendingCustomerId = savedCustomerId
                measurementSaved = false
                showMeasurementsDialog(savedCustomerId)
            } else {
                Toast.makeText(requireContext(), R.string.customer_saved, Toast.LENGTH_SHORT).show()
                viewModel.clearSavedCustomer()
                finishAndReturn(savedCustomerId)
            }
        }
    }

    private fun renderPhoto(photoUri: String) {
        if (photoUri.isBlank()) {
            binding.customerPhoto.setImageResource(R.drawable.ic_shop_owner)
            ImageViewCompat.setImageTintList(
                binding.customerPhoto,
                ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.splash_teal))
            )
        } else {
            binding.customerPhoto.setImageURI(photoUri.toUri())
            ImageViewCompat.setImageTintList(binding.customerPhoto, null)
        }
    }

    private fun handleEvent(event: AddCustomerEvent) {
        when (event) {
            AddCustomerEvent.MeasurementsSaved -> {
                measurementSaved = true
                measurementsDialog?.dismiss()
                Toast.makeText(requireContext(), R.string.customer_measurements_saved, Toast.LENGTH_SHORT).show()
                viewModel.clearSavedCustomer()
                finishAndReturn(pendingCustomerId)
            }
            AddCustomerEvent.Failed -> {
                if (viewModel.state.value.error == AddCustomerError.MEASUREMENTS_INVALID) {
                    Toast.makeText(requireContext(), R.string.customer_measurement_save_failed, Toast.LENGTH_SHORT).show()
                } else if (viewModel.state.value.error == AddCustomerError.SAVE_FAILED) {
                    Toast.makeText(requireContext(), R.string.customer_save_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showMeasurementsDialog(customerId: String) {
        val form = DialogMeasurementsBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.measurements_dialog_title)
            .setView(form.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save_measurements, null)
            .create()
        measurementsDialog = dialog
        dialog.setOnDismissListener {
            if (pendingCustomerId != null && !measurementSaved && _binding != null) {
                val customerId = pendingCustomerId
                pendingCustomerId = null
                Toast.makeText(requireContext(), R.string.customer_saved_measurements_skipped, Toast.LENGTH_SHORT).show()
                viewModel.clearSavedCustomer()
                finishAndReturn(customerId)
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = listOf(
                    form.chestInput.text?.toString()?.trim().orEmpty(),
                    form.waistInput.text?.toString()?.trim().orEmpty(),
                    form.hipInput.text?.toString()?.trim().orEmpty(),
                    form.shoulderInput.text?.toString()?.trim().orEmpty(),
                    form.sleeveInput.text?.toString()?.trim().orEmpty(),
                    form.lengthInput.text?.toString()?.trim().orEmpty()
                )
                val measurements = CustomerMeasurements(
                    chest = values[0],
                    waist = values[1],
                    hip = values[2],
                    shoulder = values[3],
                    sleeve = values[4],
                    length = values[5],
                    updatedAt = ""
                )
                viewModel.saveMeasurements(customerId, measurements, measurementUnit())
            }
        }
        dialog.show()
    }

    private fun measurementUnit(): String = when (
        SetupBackupStore.savedSetup(requireContext())?.optString("measurementUnit")?.lowercase()
    ) {
        "centimeters", "cm" -> "cm"
        else -> "inches"
    }

    private fun finishAndReturn(customerId: String?) {
        if (arguments?.getBoolean(ARG_RETURN_TO_ORDER) == true && !customerId.isNullOrBlank()) {
            parentFragmentManager.setFragmentResult(
                RESULT_KEY,
                Bundle().putCustomerId(customerId)
            )
        }
        pendingCustomerId = null
        (activity as? MainActivity)?.returnFromAddCustomer()
    }

    private fun showDuplicateCustomer(customer: com.bkuc.silaislottailor.data.database.CustomerEntity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(customer.name)
            .setMessage(
                listOf(
                    getString(R.string.customer_details_phone, customer.phoneNumber),
                    customer.city.takeIf(String::isNotBlank)?.let { getString(R.string.customer_details_city, it) },
                    customer.address.takeIf(String::isNotBlank)?.let { getString(R.string.customer_details_address, it) }
                ).filterNotNull().joinToString("\n")
            )
            .setPositiveButton(R.string.cancel, null)
            .show()
    }

    private fun textWatcher(onChanged: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = onChanged(s?.toString().orEmpty())
        override fun afterTextChanged(s: Editable?) = Unit
    }

    override fun onDestroyView() {
        measurementsDialog?.setOnDismissListener(null)
        measurementsDialog?.dismiss()
        measurementsDialog = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val RESULT_KEY = "add_customer_result"
        const val RESULT_CUSTOMER_ID = "add_customer_result_id"
        private const val ARG_RETURN_TO_ORDER = "add_customer_return_to_order"

        fun newInstance(returnToOrder: Boolean): AddCustomerFragment = AddCustomerFragment().apply {
            arguments = Bundle().apply { putBoolean(ARG_RETURN_TO_ORDER, returnToOrder) }
        }

        private fun Bundle.putCustomerId(customerId: String): Bundle = apply {
            putString(RESULT_CUSTOMER_ID, customerId)
        }
    }
}
