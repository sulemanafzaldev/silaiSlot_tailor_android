package com.bkuc.silaislottailor

import android.app.Application
import android.util.Log
import com.bkuc.silaislottailor.data.database.LegacySharedPreferencesMigration
import com.bkuc.silaislottailor.data.database.SilaiSlotDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SilaiSlotApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var migrationJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        requestLegacyDataMigration()
    }

    @Synchronized
    fun requestLegacyDataMigration() {
        if (migrationJob?.isActive == true) return

        migrationJob = applicationScope.launch {
            try {
                LegacySharedPreferencesMigration.migrate(
                    context = this@SilaiSlotApplication,
                    database = SilaiSlotDatabase.getInstance(this@SilaiSlotApplication)
                )
            } catch (_: Exception) {
                // Do not include local customer or order data in logs. The migration marker is
                // written only on success, so the next launch or setup completion retries it.
                Log.e(TAG, "Local database migration did not finish; it will be retried")
            }
        }
    }

    private companion object {
        const val TAG = "SilaiSlotDatabase"
    }
}
