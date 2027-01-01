package com.bkuc.silaislottailor.ui.main

import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.databinding.FragmentSelectGarmentBinding
import com.bkuc.silaislottailor.databinding.ItemSelectGarmentBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.intuit.sdp.R as SdpR
import kotlinx.coroutines.launch

class SelectGarmentFragment : Fragment() {
    private var _binding: FragmentSelectGarmentBinding? = null
    private val binding get() = checkNotNull(_binding)
    private lateinit var viewModel: SelectGarmentViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel = ViewModelProvider(this, SelectGarmentViewModel.Factory())[
            SelectGarmentViewModel::class.java
        ]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSelectGarmentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.backButton.setOnClickListener { (activity as? MainActivity)?.returnFromGarmentSelection() }
        binding.addCustomGarmentButton.setOnClickListener { showAddCustomGarmentDialog() }
        binding.continueButton.setOnClickListener {
            val selectedType = viewModel.state.value.selectedGarmentType
            if (selectedType.isNullOrBlank()) {
                Toast.makeText(requireContext(), R.string.garment_option_required, Toast.LENGTH_SHORT).show()
            } else {
                val isEditing = requireArguments()
                    .getString(SelectGarmentViewModel.ARG_INITIAL_GARMENT_TYPE)
                    .orEmpty()
                    .isNotBlank()
                (activity as? MainActivity)?.completeGarmentSelection(selectedType, isEditing)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect(::render)
            }
        }
    }

    private fun render(state: SelectGarmentState) {
        binding.customerName.text = state.customerName
        binding.customerId.text = getString(R.string.select_garment_customer_id, state.customerId)
        binding.customerStatus.setText(if (state.customerIsActive) R.string.customer_active else R.string.customer_archived)
        binding.customerStatus.alpha = if (state.customerIsActive) 1f else 0.75f
        binding.customerInitials.text = initials(state.customerName)
        binding.garmentOptionsGrid.removeAllViews()

        state.options.chunked(COLUMN_COUNT).forEach { rowOptions ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = COLUMN_COUNT.toFloat()
            }
            rowOptions.forEachIndexed { index, option ->
                val item = ItemSelectGarmentBinding.inflate(layoutInflater, row, false)
                item.garmentOptionTitle.text = option.labelResource?.let(::getString) ?: option.customLabel.orEmpty()
                item.garmentOptionIcon.setImageResource(option.iconResource)
                val selected = option.type == state.selectedGarmentType
                item.garmentOptionCard.strokeColor = ContextCompat.getColor(
                    requireContext(),
                    if (selected) R.color.language_selected_border else R.color.welcome_border
                )
                item.garmentOptionCard.strokeWidth = resources.getDimensionPixelSize(SdpR.dimen._1sdp)
                item.garmentOptionCard.setCardBackgroundColor(
                    ContextCompat.getColor(
                        requireContext(),
                        if (selected) R.color.language_selected_background else R.color.welcome_card_background
                    )
                )
                item.garmentOptionSelected.visibility = if (selected) View.VISIBLE else View.GONE
                item.garmentOptionCard.setOnClickListener { viewModel.selectGarment(option.type) }
                val params = item.root.layoutParams as LinearLayout.LayoutParams
                params.width = 0
                params.weight = 1f
                params.apply {
                    if (index == 0) marginEnd = resources.getDimensionPixelSize(SdpR.dimen._2sdp)
                    else marginStart = resources.getDimensionPixelSize(SdpR.dimen._2sdp)
                }
                row.addView(item.root, params)
            }
            if (rowOptions.size == 1) {
                row.addView(View(requireContext()), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            binding.garmentOptionsGrid.addView(row)
        }
    }

    private fun showAddCustomGarmentDialog() {
        val input = EditText(requireContext()).apply {
            hint = getString(R.string.custom_garment_name_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            filters = arrayOf(InputFilter.LengthFilter(MAX_CUSTOM_GARMENT_LENGTH))
            setSingleLine(true)
        }
        val padding = resources.getDimensionPixelSize(SdpR.dimen._8sdp)
        val holder = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, 0)
            addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.add_custom_garment)
            .setView(holder)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val result = viewModel.addCustomGarment(input.text?.toString().orEmpty())
                when (result) {
                    AddCustomGarmentResult.ADDED -> dialog.dismiss()
                    AddCustomGarmentResult.EMPTY -> input.error = getString(R.string.custom_garment_name_required)
                    AddCustomGarmentResult.TOO_LONG -> input.error = getString(R.string.custom_garment_name_too_long)
                    AddCustomGarmentResult.ALREADY_EXISTS -> input.error = getString(R.string.custom_garment_duplicate)
                }
            }
        }
        dialog.show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun initials(name: String) = name.trim().split(Regex("\\s+"))
        .filter(String::isNotBlank)
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

    companion object {
        const val RESULT_KEY = "select_garment_result"
        const val RESULT_SELECTED_TYPE = "select_garment_result_type"
        const val RESULT_IS_EDITING = "select_garment_result_is_editing"
        private const val COLUMN_COUNT = 2
        private const val MAX_CUSTOM_GARMENT_LENGTH = 40

        fun newInstance(
            customerName: String,
            customerId: String,
            customerIsActive: Boolean,
            savedGarmentTypes: List<String>,
            initialGarmentType: String?
        ) = SelectGarmentFragment().apply {
            arguments = Bundle().apply {
                putString(SelectGarmentViewModel.ARG_CUSTOMER_NAME, customerName)
                putString(SelectGarmentViewModel.ARG_CUSTOMER_ID, customerId)
                putBoolean(SelectGarmentViewModel.ARG_CUSTOMER_ACTIVE, customerIsActive)
                putStringArrayList(SelectGarmentViewModel.ARG_SAVED_GARMENT_TYPES, ArrayList(savedGarmentTypes))
                putString(SelectGarmentViewModel.ARG_INITIAL_GARMENT_TYPE, initialGarmentType)
            }
        }
    }
}
