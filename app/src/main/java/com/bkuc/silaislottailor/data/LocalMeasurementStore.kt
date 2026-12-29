package com.bkuc.silaislottailor.data

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CustomerMeasurements(
    val chest: String,
    val waist: String,
    val hip: String,
    val shoulder: String,
    val sleeve: String,
    val length: String,
    val updatedAt: String
) {
    fun toSnapshotJson(): String = JSONObject()
        .put("chest", chest)
        .put("waist", waist)
        .put("hip", hip)
        .put("shoulder", shoulder)
        .put("sleeve", sleeve)
        .put("length", length)
        .put("updatedAt", updatedAt)
        .toString()
}

object LocalMeasurementStore {
    private const val PREFERENCES_NAME = "silaislot_measurements"

    fun get(context: Context, customerId: String): CustomerMeasurements? {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val key = keyFor(customerId)
        val stored = preferences.getString(key, null)
        if (stored != null) return parse(stored)
        if (customerId != SAMPLE_CUSTOMER_ID) return null
        return CustomerMeasurements("38", "34", "40", "16", "24", "40", "2026-12-12")
            .also { save(context, customerId, it) }
    }

    fun save(context: Context, customerId: String, measurements: CustomerMeasurements) {
        val normalized = measurements.copy(
            updatedAt = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        )
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(keyFor(customerId), normalized.toSnapshotJson())
            .apply()
    }

    private fun parse(json: String): CustomerMeasurements? = runCatching {
        val stored = JSONObject(json)
        CustomerMeasurements(
            chest = stored.optString("chest"),
            waist = stored.optString("waist"),
            hip = stored.optString("hip"),
            shoulder = stored.optString("shoulder"),
            sleeve = stored.optString("sleeve"),
            length = stored.optString("length"),
            updatedAt = stored.optString("updatedAt")
        )
    }.getOrNull()

    private fun keyFor(customerId: String) = "measurements_$customerId"

    private const val SAMPLE_CUSTOMER_ID = "CUSTOMER-001"
}
