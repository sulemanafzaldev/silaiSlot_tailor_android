package com.bkuc.silaislottailor.ui.setupscreen

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.data.SetupRoute
import com.bkuc.silaislottailor.databinding.ActivitySetupBinding
import com.bkuc.silaislottailor.ui.setupscreen.fragment.LanguageFragment
import com.bkuc.silaislottailor.ui.setupscreen.fragment.SetupCompleteFragment
import com.bkuc.silaislottailor.ui.setupscreen.fragment.ShopSetupFragment
import com.bkuc.silaislottailor.ui.setupscreen.fragment.WelcomeFragment
import com.bkuc.silaislottailor.ui.setupscreen.fragment.WorkingHoursFragment

class SetupActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySetupBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (SetupBackupStore.nextRoute(this) == SetupRoute.FINISHED) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        enableEdgeToEdge()
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        if (savedInstanceState == null) {
            val firstFragment = when (SetupBackupStore.nextRoute(this)) {
                SetupRoute.WELCOME -> WelcomeFragment()
                SetupRoute.LANGUAGE -> LanguageFragment()
                SetupRoute.SHOP -> ShopSetupFragment()
                SetupRoute.WORKING_HOURS -> WorkingHoursFragment()
                SetupRoute.COMPLETE -> SetupCompleteFragment()
                SetupRoute.FINISHED -> return
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.setup_container, firstFragment)
                .commit()
        }
    }
}
