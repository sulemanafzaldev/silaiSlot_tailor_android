package com.bkuc.silaislottailor.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class TailorOrder(
    val id: String,
    val customerName: String,
    val phoneNumber: String,
    val itemDescription: String,
    val status: String,
    val dueDate: String,
    val totalAmount: Long,
    val dueAmount: Long
)

object LocalOrderStore {
    const val STATUS_PENDING = "PENDING"
    const val STATUS_IN_PROGRESS = "IN_PROGRESS"
    const val STATUS_READY = "READY"
    const val STATUS_OVERDUE = "OVERDUE"
    const val STATUS_DELIVERED = "DELIVERED"

    private const val PREFERENCES_NAME = "silaislot_orders"
    private const val KEY_ORDERS_JSON = "orders_json"

    fun getOrders(context: Context): List<TailorOrder> {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val stored = preferences.getString(KEY_ORDERS_JSON, null)
        if (stored == null) return sampleOrders().also { saveOrders(context, it) }

        return runCatching {
            val json = JSONArray(stored)
            (0 until json.length()).mapNotNull { index ->
                json.optJSONObject(index)?.toOrder()
            }
        }.getOrElse { emptyList() }
    }

    fun addOrder(
        context: Context,
        customerName: String,
        phoneNumber: String,
        itemDescription: String,
        dueDate: String,
        totalAmount: Long,
        dueAmount: Long
    ): TailorOrder {
        val current = getOrders(context)
        val nextNumber = current.mapNotNull { order -> order.id.substringAfterLast('-').toIntOrNull() }.maxOrNull()?.plus(1) ?: 100
        val order = TailorOrder(
            id = "ORD-${nextNumber.toString().padStart(3, '0')}",
            customerName = customerName.trim(),
            phoneNumber = phoneNumber.trim(),
            itemDescription = itemDescription.trim(),
            status = STATUS_PENDING,
            dueDate = dueDate,
            totalAmount = totalAmount,
            dueAmount = dueAmount
        )
        saveOrders(context, listOf(order) + current)
        return order
    }

    fun updateStatus(context: Context, orderId: String, status: String) {
        saveOrders(context, getOrders(context).map { order ->
            if (order.id == orderId) order.copy(status = status) else order
        })
    }

    fun deleteOrder(context: Context, orderId: String) {
        saveOrders(context, getOrders(context).filterNot { it.id == orderId })
    }

    private fun saveOrders(context: Context, orders: List<TailorOrder>) {
        val json = JSONArray().apply {
            orders.forEach { order ->
                put(JSONObject()
                    .put("id", order.id)
                    .put("customerName", order.customerName)
                    .put("phoneNumber", order.phoneNumber)
                    .put("itemDescription", order.itemDescription)
                    .put("status", order.status)
                    .put("dueDate", order.dueDate)
                    .put("totalAmount", order.totalAmount)
                    .put("dueAmount", order.dueAmount))
            }
        }
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORDERS_JSON, json.toString())
            .apply()
    }

    private fun JSONObject.toOrder() = TailorOrder(
        id = optString("id"),
        customerName = optString("customerName"),
        phoneNumber = optString("phoneNumber"),
        itemDescription = optString("itemDescription"),
        status = optString("status", STATUS_PENDING),
        dueDate = optString("dueDate"),
        totalAmount = optLong("totalAmount"),
        dueAmount = optLong("dueAmount")
    )

    private fun sampleOrders() = listOf(
        TailorOrder("ORD-101", "Ahmed Khan", "", "2 Shalwar Kameez", STATUS_IN_PROGRESS, "2026-12-28", 3000, 1500),
        TailorOrder("ORD-102", "Bilal Ahmed", "", "1 Waistcoat", STATUS_READY, "2026-12-27", 2500, 500),
        TailorOrder("ORD-103", "Usman Ali", "", "3 Kurta", STATUS_PENDING, "2026-12-30", 4500, 2000),
        TailorOrder("ORD-100", "Tariq Mahmood", "", "1 Sherwani", STATUS_OVERDUE, "2026-12-25", 8500, 3000),
        TailorOrder("ORD-099", "Faisal Raza", "", "2 Dress Shirt", STATUS_DELIVERED, "2026-12-24", 2200, 0)
    )
}
