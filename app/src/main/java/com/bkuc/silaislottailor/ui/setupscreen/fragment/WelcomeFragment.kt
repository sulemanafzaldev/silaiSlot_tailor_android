package com.bkuc.silaislottailor.ui.setupscreen.fragment

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.FragmentWelcomeBinding

class WelcomeFragment : Fragment() {
    private var _binding: FragmentWelcomeBinding? = null
    private val binding get() = checkNotNull(_binding)

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) restoreBackup(uri)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWelcomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.getStartedButton.setOnClickListener {
            SetupBackupStore.markWelcomeComplete(requireContext())
            parentFragmentManager.beginTransaction()
                .replace(R.id.setup_container, LanguageFragment())
                .addToBackStack("language_setup")
                .commit()
        }

        binding.restoreBackupButton.setOnClickListener {
            restoreBackupLauncher.launch(arrayOf("application/json", "text/json"))
        }
    }

    private fun restoreBackup(uri: Uri) {
        if (!isAdded) return
        val context = context ?: return
        runCatching { SetupBackupStore.restore(context, uri) }
            .onSuccess { shopName ->
                Toast.makeText(
                    context,
                    getString(R.string.backup_restore_success, shopName),
                    Toast.LENGTH_LONG
                ).show()
                startActivity(Intent(context, MainActivity::class.java))
                requireActivity().finish()
            }
            .onFailure {
                Toast.makeText(
                    context,
                    R.string.backup_restore_failed,
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
