package com.bkuc.silaislottailor.ui.setupscreen.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.core.content.ContextCompat
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentLanguageBinding

class LanguageFragment : Fragment() {
    private var _binding: FragmentLanguageBinding? = null
    private val binding get() = checkNotNull(_binding)
    private var selectedLanguageCode = "en"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLanguageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        selectedLanguageCode = SetupBackupStore.selectedLanguageCode(requireContext())
        renderLanguageSelection()

        binding.englishCard.setOnClickListener {
            selectedLanguageCode = "en"
            renderLanguageSelection()
        }
        binding.urduCard.setOnClickListener {
            selectedLanguageCode = "ur"
            renderLanguageSelection()
        }
        binding.backButton.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.continueButton.setOnClickListener {
            SetupBackupStore.saveLanguageCode(requireContext(), selectedLanguageCode)
            parentFragmentManager.beginTransaction()
                .replace(R.id.setup_container, ShopSetupFragment())
                .addToBackStack("shop_setup")
                .commit()
        }
    }

    private fun renderLanguageSelection() {
        val englishSelected = selectedLanguageCode == "en"
        val selectedBackground = ContextCompat.getColor(requireContext(), R.color.language_selected_background)
        val cardBackground = ContextCompat.getColor(requireContext(), R.color.welcome_card_background)
        val selectedBorder = ContextCompat.getColor(requireContext(), R.color.language_selected_border)
        val unselectedBorder = ContextCompat.getColor(requireContext(), R.color.language_unselected_border)

        binding.englishCard.setCardBackgroundColor(if (englishSelected) selectedBackground else cardBackground)
        binding.englishCard.setStrokeColor(if (englishSelected) selectedBorder else unselectedBorder)
        binding.urduCard.setCardBackgroundColor(if (englishSelected) cardBackground else selectedBackground)
        binding.urduCard.setStrokeColor(if (englishSelected) unselectedBorder else selectedBorder)
        binding.englishSelectionIcon.setImageResource(
            if (englishSelected) R.drawable.ic_language_selected else R.drawable.ic_language_unselected
        )
        binding.urduSelectionIcon.setImageResource(
            if (englishSelected) R.drawable.ic_language_unselected else R.drawable.ic_language_selected
        )
        binding.englishSelectionIcon.contentDescription = getString(
            if (englishSelected) R.string.language_english_selected else R.string.language_english
        )
        binding.urduSelectionIcon.contentDescription = getString(
            if (englishSelected) R.string.language_urdu else R.string.language_urdu_selected
        )
        binding.englishCard.isSelected = englishSelected
        binding.urduCard.isSelected = !englishSelected
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
