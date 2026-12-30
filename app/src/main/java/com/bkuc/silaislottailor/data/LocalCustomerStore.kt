package com.bkuc.silaislottailor.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class TailorCustomer(
    val id: String,
    val name: String,
    val phoneNumber: String,
    val orderCount: Int,
    val balanceDue: Long,
    val whatsAppNumber: String = "",
    val city: String = "",
    val address: String = "",
    val notes: String = "",
    val photoUri: String = ""
)

object LocalCustomerStore {
    private const val PREFERENCES_NAME = "silaislot_customers"
    private const val KEY_CUSTOMERS_JSON = "customers_json"

    fun getCustomers(context: Context): List<TailorCustomer> {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val stored = preferences.getString(KEY_CUSTOMERS_JSON, null)
        if (stored == null) return sampleCustomers().also { saveCustomers(context, it) }
        return runCatching {
            val json = JSONArray(stored)
            (0 until json.length()).mapNotNull { index -> json.optJSONObject(index)?.toCustomer() }
        }.getOrElse { emptyList() }
    }

    fun addCustomer(context: Context, name: String, phoneNumber: String): TailorCustomer {
        val current = getCustomers(context)
        val nextNumber = current.mapNotNull { it.id.substringAfterLast('-').toIntOrNull() }.maxOrNull()?.plus(1) ?: 1
        val customer = TailorCustomer(
            id = "CUSTOMER-${nextNumber.toString().padStart(3, '0')}",
            name = name.trim(),
            phoneNumber = phoneNumber.trim(),
            orderCount = 0,
            balanceDue = 0
        )
        saveCustomers(context, listOf(customer) + current)
        return customer
    }

    fun recordOrder(context: Context, customerId: String, balanceDue: Long) {
        saveCustomers(context, getCustomers(context).map { customer ->
            if (customer.id == customerId) {
                customer.copy(
                    orderCount = customer.orderCount + 1,
                    balanceDue = (customer.balanceDue + balanceDue).coerceAtLeast(0)
                )
            } else customer
        })
    }

    /** Mirrors the Room-backed balance while legacy customer screens are still in use. */
    fun synchronizeBalanceDue(context: Context, customerId: String, balanceDue: Long) {
        if (customerId.isBlank()) return
        saveCustomers(context, getCustomers(context).map { customer ->
            if (customer.id == customerId) customer.copy(balanceDue = balanceDue.coerceAtLeast(0L)) else customer
        })
    }

    /** Mirrors a Room-created customer for screens that are still reading the legacy store. */
    fun synchronizeCustomer(context: Context, customer: TailorCustomer) {
        if (customer.id.isBlank()) return
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val current = preferences.getString(KEY_CUSTOMERS_JSON, null)?.let { stored ->
            runCatching {
                val json = JSONArray(stored)
                (0 until json.length()).mapNotNull { index -> json.optJSONObject(index)?.toCustomer() }
            }.getOrDefault(emptyList())
        }.orEmpty()
        saveCustomers(context, listOf(customer) + current.filterNot { it.id == customer.id })
    }

    private fun saveCustomers(context: Context, customers: List<TailorCustomer>) {
        val json = JSONArray().apply {
            customers.forEach { customer ->
                put(JSONObject()
                    .put("id", customer.id)
                    .put("name", customer.name)
                    .put("phoneNumber", customer.phoneNumber)
                    .put("orderCount", customer.orderCount)
                    .put("balanceDue", customer.balanceDue)
                    .put("whatsAppNumber", customer.whatsAppNumber)
                    .put("city", customer.city)
                    .put("address", customer.address)
                    .put("notes", customer.notes)
                    .put("photoUri", customer.photoUri))
            }
        }
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOMERS_JSON, json.toString())
            .apply()
    }

    private fun JSONObject.toCustomer() = TailorCustomer(
        id = optString("id"),
        name = optString("name"),
        phoneNumber = optString("phoneNumber"),
        orderCount = optInt("orderCount"),
        balanceDue = optLong("balanceDue"),
        whatsAppNumber = optString("whatsAppNumber"),
        city = optString("city"),
        address = optString("address"),
        notes = optString("notes"),
        photoUri = optString("photoUri")
    )

    private fun sampleCustomers() = listOf(
        TailorCustomer("CUSTOMER-001", "Ahmed Khan", "0300-XXXXXXX", 12, 1500),
        TailorCustomer("CUSTOMER-002", "Bilal Ahmed", "0312-XXXXXXX", 8, 0),
        TailorCustomer("CUSTOMER-003", "Kamran Ali", "0333-XXXXXXX", 15, 2000),
        TailorCustomer("CUSTOMER-004", "Usman Khan", "0345-XXXXXXX", 6, 0)
    )
}
