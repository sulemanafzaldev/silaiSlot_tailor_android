package com.bkuc.silaislottailor.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.bkuc.silaislottailor.MainActivity
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.databinding.ActivitySplashScreenBinding
import com.bkuc.silaislottailor.ui.setupscreen.SetupActivity

class SplashScreen : AppCompatActivity() {
    private lateinit var binding: ActivitySplashScreenBinding
    private var splashAnimator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySplashScreenBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        startSplashProgress()
    }

    private fun startSplashProgress() {
        var wasCancelled = false
        splashAnimator = ValueAnimator.ofInt(0, 100).apply {
            duration = SPLASH_DURATION_MS
            addUpdateListener { animator ->
                binding.splashProgress.progress = animator.animatedValue as Int
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    wasCancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (wasCancelled || isFinishing || isChangingConfigurations) return

                    splashAnimator = null
                    val destination = if (SetupBackupStore.isSetupComplete(this@SplashScreen)) {
                        MainActivity::class.java
                    } else {
                        SetupActivity::class.java
                    }
                    startActivity(Intent(this@SplashScreen, destination))
                    finish()
                }
            })
            start()
        }
    }

    override fun onDestroy() {
        splashAnimator?.cancel()
        splashAnimator = null
        super.onDestroy()
    }

    private companion object {
        const val SPLASH_DURATION_MS = 3_000L
    }
}
