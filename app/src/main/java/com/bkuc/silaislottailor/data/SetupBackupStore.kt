package com.bkuc.silaislottailor.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

enum class SetupRoute {
    WELCOME,
    LANGUAGE,
    SHOP,
    WORKING_HOURS,
    COMPLETE,
    FINISHED
}

object SetupBackupStore {
    const val SCHEMA = "silaislot.setup-backup"
    const val VERSION = 1

    private const val PREFERENCES_NAME = "silaislot_setup"
    private const val KEY_SETUP_JSON = "setup_json"
    private const val KEY_WELCOME_COMPLETE = "welcome_complete"
    private const val KEY_LANGUAGE_COMPLETE = "language_complete"
    private const val KEY_SHOP_COMPLETE = "shop_complete"
    private const val KEY_WORKING_HOURS_COMPLETE = "working_hours_complete"
    private const val KEY_SETUP_COMPLETED = "setup_completed"

    fun nextRoute(context: Context): SetupRoute {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (preferences.getBoolean(KEY_SETUP_COMPLETED, false)) return SetupRoute.FINISHED
        if (!preferences.getBoolean(KEY_WELCOME_COMPLETE, false)) return SetupRoute.WELCOME
        if (!preferences.getBoolean(KEY_LANGUAGE_COMPLETE, false)) return SetupRoute.LANGUAGE
        if (!preferences.getBoolean(KEY_SHOP_COMPLETE, false)) return SetupRoute.SHOP
        if (!preferences.getBoolean(KEY_WORKING_HOURS_COMPLETE, false)) return SetupRoute.WORKING_HOURS
        return SetupRoute.COMPLETE
    }

    fun markWelcomeComplete(context: Context) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WELCOME_COMPLETE, true)
            .putBoolean(KEY_SETUP_COMPLETED, false)
            .apply()
    }

    fun createBackupJson(context: Context): String? {
        if (!isSetupComplete(context)) return null
        val setup = savedSetup(context) ?: return null
        val exportableSetup = JSONObject(setup.toString()).apply { remove("shopLogoUri") }
        return JSONObject()
            .put("schema", SCHEMA)
            .put("version", VERSION)
            .put("setup", exportableSetup)
            .toString(2)
    }

    fun selectedLanguageCode(context: Context): String =
        if (savedSetup(context)?.optString("languageCode") == "ur") "ur" else "en"

    fun saveLanguageCode(context: Context, languageCode: String) {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val setup = preferences.getString(KEY_SETUP_JSON, null)
            ?.let(::JSONObject)
            ?: JSONObject()
        setup.put("languageCode", languageCode)
        preferences.edit()
            .putString(KEY_SETUP_JSON, setup.toString())
            .putBoolean(KEY_LANGUAGE_COMPLETE, true)
            .putBoolean(KEY_SETUP_COMPLETED, false)
            .apply()
    }

    fun saveShopSetup(
        context: Context,
        shopName: String,
        ownerName: String,
        phoneCountryCode: String,
        phoneNumber: String,
        address: String,
        currencyCode: String,
        measurementUnit: String,
        timeZone: String,
        shopLogoUri: String?
    ) {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val setup = preferences.getString(KEY_SETUP_JSON, null)
            ?.let(::JSONObject)
            ?: JSONObject()
        setup.put("shopName", shopName.trim())
            .put("ownerName", ownerName.trim())
            .put("phoneCountryCode", phoneCountryCode.trim())
            .put("phoneNumber", phoneNumber.trim())
            .put("address", address.trim())
            .put("currencyCode", currencyCode)
            .put("measurementUnit", measurementUnit)
            .put("timeZone", timeZone)
            .put("workingHours", setup.optJSONArray("workingHours") ?: JSONArray())
        if (shopLogoUri != null) {
            setup.put("shopLogoUri", shopLogoUri)
        } else {
            setup.remove("shopLogoUri")
        }
        preferences.edit()
            .putString(KEY_SETUP_JSON, setup.toString())
            .putBoolean(KEY_SHOP_COMPLETE, true)
            .putBoolean(KEY_SETUP_COMPLETED, false)
            .apply()
    }

    fun saveWorkingHours(
        context: Context,
        openingTime: String,
        closingTime: String,
        breakMinutes: Int,
        workingDays: Set<String>,
        customHours: Map<String, Pair<String, String>> = emptyMap()
    ) {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val setup = preferences.getString(KEY_SETUP_JSON, null)
            ?.let(::JSONObject)
            ?: JSONObject()
        val allDays = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")
        val enabledDays = allDays.filter { it in workingDays }
        val durationMinutes = (timeToMinutes(closingTime) - timeToMinutes(openingTime)).coerceAtLeast(0)
        val dailyCapacityMinutes = (durationMinutes - breakMinutes).coerceAtLeast(0)
        val dailyCapacityHours = dailyCapacityMinutes / 60.0
        val workingHours = JSONArray()
        var weeklyCapacityMinutes = 0
        allDays.forEach { day ->
            val dayHours = customHours[day]
                ?.takeIf { day in workingDays }
                ?: (openingTime to closingTime)
            val dayCapacity = (timeToMinutes(dayHours.second) - timeToMinutes(dayHours.first) - breakMinutes)
                .coerceAtLeast(0)
            if (day in workingDays) weeklyCapacityMinutes += dayCapacity
            workingHours.put(
                JSONObject()
                    .put("day", day)
                    .put("enabled", day in workingDays)
                    .put("opensAt", dayHours.first)
                    .put("closesAt", dayHours.second)
            )
        }
        val customHoursJson = JSONObject().apply {
            customHours.forEach { (day, hours) ->
                if (day in allDays) put(day, JSONObject().put("opensAt", hours.first).put("closesAt", hours.second))
            }
        }
        val enabledDaysJson = JSONArray().apply { enabledDays.forEach { put(it) } }
        val weeklyHoliday = allDays.filterNot { it in workingDays }.joinToString(",")

        setup.put("openingTime", openingTime)
            .put("closingTime", closingTime)
            .put("breakMinutes", breakMinutes)
            .put("workingHours", workingHours)
            .put("customHours", customHoursJson)
            .put("workingDayNames", enabledDaysJson)
            .put("weeklyHoliday", weeklyHoliday)
            .put("dailyCapacityMinutes", dailyCapacityMinutes)
            .put("dailyCapacityHours", dailyCapacityHours)
            .put("weeklyCapacityMinutes", weeklyCapacityMinutes)

        preferences.edit()
            .putString(KEY_SETUP_JSON, setup.toString())
            .putBoolean(KEY_WORKING_HOURS_COMPLETE, true)
            .putBoolean(KEY_SETUP_COMPLETED, false)
            .apply()
    }

    fun completeSetup(context: Context) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SETUP_COMPLETED, true)
            .apply()
    }

    fun restore(context: Context, uri: Uri): String {
        val jsonText = context.contentResolver.openInputStream(uri)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() }
            ?: error("Could not open the selected backup file")

        val backup = JSONObject(jsonText)
        require(backup.optString("schema") == SCHEMA) { "Unsupported backup schema" }
        require(backup.optInt("version") == VERSION) { "Unsupported backup version" }

        val setup = backup.optJSONObject("setup") ?: error("Missing setup data")
        val shopName = setup.optString("shopName").trim()
        require(shopName.isNotEmpty()) { "Shop name is required" }

        val normalizedSetup = JSONObject()
            .put("shopName", shopName)
            .put("ownerName", setup.optString("ownerName").trim())
            .put("phoneCountryCode", setup.optString("phoneCountryCode", "+92"))
            .put("phoneNumber", setup.optString("phoneNumber").trim())
            .put("address", setup.optString("address").trim())
            .put("languageCode", setup.optString("languageCode", "en").ifBlank { "en" })
            .put("currencyCode", setup.optString("currencyCode", "PKR"))
            .put("measurementUnit", setup.optString("measurementUnit", "inches"))
            .put("timeZone", setup.optString("timeZone", "Asia/Karachi"))
            .put("openingTime", setup.optString("openingTime", "09:00"))
            .put("closingTime", setup.optString("closingTime", "18:00"))
            .put("breakMinutes", setup.optInt("breakMinutes", 60))
            .put("workingHours", setup.optJSONArray("workingHours") ?: JSONArray())
            .put("customHours", setup.optJSONObject("customHours") ?: JSONObject())
            .put("workingDayNames", setup.optJSONArray("workingDayNames") ?: JSONArray())
            .put("weeklyHoliday", setup.optString("weeklyHoliday", "SUNDAY"))
            .put("dailyCapacityMinutes", setup.optInt("dailyCapacityMinutes", 480))
            .put("dailyCapacityHours", setup.optDouble("dailyCapacityHours", 8.0))
            .put("weeklyCapacityMinutes", setup.optInt("weeklyCapacityMinutes", 2880))

        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SETUP_JSON, normalizedSetup.toString())
            .putBoolean(KEY_WELCOME_COMPLETE, true)
            .putBoolean(KEY_LANGUAGE_COMPLETE, true)
            .putBoolean(KEY_SHOP_COMPLETE, true)
            .putBoolean(KEY_WORKING_HOURS_COMPLETE, true)
            .putBoolean(KEY_SETUP_COMPLETED, true)
            .apply()

        return shopName
    }

    fun savedSetup(context: Context): JSONObject? {
        val json = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SETUP_JSON, null)
            ?: return null
        return JSONObject(json)
    }

    fun isSetupComplete(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SETUP_COMPLETED, false)

    private fun timeToMinutes(time: String): Int {
        val parts = time.split(":")
        if (parts.size != 2) return 0
        return (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
    }
}
