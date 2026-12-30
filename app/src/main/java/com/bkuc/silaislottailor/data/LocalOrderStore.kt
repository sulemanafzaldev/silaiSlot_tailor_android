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
    val dueAmount: Long,
    val subtotalAmount: Long = totalAmount,
    val discountAmount: Long = 0,
    val advancePayment: Long = (totalAmount - dueAmount).coerceAtLeast(0),
    val paymentMethod: String = "CASH",
    val priority: String = "NORMAL",
    val manualSlipNumber: String = "",
    val fabricDesignDetails: String = "",
    val estimatedWorkloadMinutes: Int = 0,
    val customerId: String = "",
    val measurementSnapshot: String = "",
    val garments: List<OrderGarment> = emptyList(),
    val createdAt: String = dueDate
)

data class OrderGarment(
    val name: String,
    val quantity: Int,
    val unitPrice: Long,
    val hoursPerPiece: Int = 3
)

object LocalOrderStore {
    const val STATUS_PENDING = "PENDING"
    const val STATUS_IN_PROGRESS = "IN_PROGRESS"
    const val STATUS_READY = "READY"
    const val STATUS_OVERDUE = "OVERDUE"
    const val STATUS_DELIVERED = "DELIVERED"
    const val PAYMENT_CASH = "CASH"
    const val PAYMENT_JAZZCASH = "JAZZCASH"
    const val PAYMENT_EASYPAISA = "EASYPAISA"
    const val PAYMENT_BANK = "BANK_TRANSFER"

    private const val PREFERENCES_NAME = "silaislot_orders"
    private const val KEY_ORDERS_JSON = "orders_json"

    fun nextOrderId(context: Context): String {
        val nextNumber = getOrders(context)
            .mapNotNull { order -> order.id.substringAfterLast('-').toIntOrNull() }
            .maxOrNull()
            ?.plus(1) ?: 100
        return "ORD-${nextNumber.toString().padStart(3, '0')}"
    }

    fun getOrders(context: Context): List<TailorOrder> {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val stored = preferences.getString(KEY_ORDERS_JSON, null)
        if (stored == null) return sampleOrders().also { saveOrders(context, it) }

        return parseStoredOrders(context, stored)
    }

    /** Reads saved orders without generating demo rows for a new shop. */
    fun getStoredOrders(context: Context): List<TailorOrder> {
        val stored = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ORDERS_JSON, null) ?: return emptyList()
        return parseStoredOrders(context, stored)
    }

    private fun parseStoredOrders(context: Context, stored: String): List<TailorOrder> {
        val orders = runCatching {
            val json = JSONArray(stored)
            (0 until json.length()).mapNotNull { index ->
                json.optJSONObject(index)?.toOrder()
            }
        }.getOrElse { emptyList() }
        val upgraded = orders.map { order ->
            if (order.id == "ORD-101" && order.status == STATUS_IN_PROGRESS && order.estimatedWorkloadMinutes == 0) {
                order.copy(estimatedWorkloadMinutes = 300)
            } else order
        }
        if (upgraded != orders) saveOrders(context, upgraded)
        return upgraded
    }

    fun addOrder(
        context: Context,
        customerName: String,
        phoneNumber: String,
        itemDescription: String,
        dueDate: String,
        totalAmount: Long,
        dueAmount: Long,
        subtotalAmount: Long = totalAmount,
        discountAmount: Long = 0,
        advancePayment: Long = (totalAmount - dueAmount).coerceAtLeast(0),
        paymentMethod: String = "CASH",
        priority: String = "NORMAL",
        manualSlipNumber: String = "",
        fabricDesignDetails: String = "",
        estimatedWorkloadMinutes: Int = 0,
        customerId: String = "",
        measurementSnapshot: String = "",
        garments: List<OrderGarment> = emptyList()
    ): TailorOrder {
        val current = getOrders(context)
        val order = TailorOrder(
            id = nextOrderId(context),
            customerName = customerName.trim(),
            phoneNumber = phoneNumber.trim(),
            itemDescription = itemDescription.trim(),
            status = STATUS_PENDING,
            dueDate = dueDate,
            totalAmount = totalAmount,
            dueAmount = dueAmount,
            subtotalAmount = subtotalAmount,
            discountAmount = discountAmount,
            advancePayment = advancePayment,
            paymentMethod = paymentMethod,
            priority = priority,
            manualSlipNumber = manualSlipNumber.trim(),
            fabricDesignDetails = fabricDesignDetails.trim(),
            estimatedWorkloadMinutes = estimatedWorkloadMinutes.coerceAtLeast(0),
            customerId = customerId,
            measurementSnapshot = measurementSnapshot,
            garments = garments,
            createdAt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())
        )
        saveOrders(context, listOf(order) + current)
        return order
    }

    fun updateStatus(context: Context, orderId: String, status: String) {
        saveOrders(context, getOrders(context).map { order ->
            if (order.id == orderId) order.copy(status = status) else order
        })
    }

    fun updateDeliveryDate(context: Context, orderId: String, dueDate: String): Boolean {
        val orders = getOrders(context)
        if (orders.none { it.id == orderId }) return false
        saveOrders(context, orders.map { order ->
            if (order.id == orderId) order.copy(dueDate = dueDate) else order
        })
        return true
    }

    fun recordPayment(context: Context, orderId: String, amount: Long, paymentMethod: String): Boolean {
        if (amount <= 0) return false
        val orders = getOrders(context)
        val target = orders.firstOrNull { it.id == orderId } ?: return false
        val paidAmount = amount.coerceAtMost(target.dueAmount.coerceAtLeast(0L))
        if (paidAmount <= 0) return false
        saveOrders(context, orders.map { order ->
            if (order.id == orderId) order.copy(
                advancePayment = (order.advancePayment + paidAmount).coerceAtMost(order.totalAmount),
                dueAmount = (order.dueAmount - paidAmount).coerceAtLeast(0L),
                paymentMethod = paymentMethod
            ) else order
        })
        return true
    }

    /** Keeps legacy order screens in sync while they are being moved to Room. */
    fun synchronizePaymentState(
        context: Context,
        orderId: String,
        advancePayment: Long,
        dueAmount: Long,
        paymentMethod: String
    ): Boolean {
        val orders = getOrders(context)
        if (orders.none { it.id == orderId }) return false
        saveOrders(context, orders.map { order ->
            if (order.id == orderId) order.copy(
                advancePayment = advancePayment,
                dueAmount = dueAmount,
                paymentMethod = paymentMethod
            ) else order
        })
        return true
    }

    fun updateOrder(context: Context, updatedOrder: TailorOrder): Boolean {
        val orders = getOrders(context)
        if (orders.none { it.id == updatedOrder.id }) return false
        saveOrders(context, orders.map { order -> if (order.id == updatedOrder.id) updatedOrder else order })
        return true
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
                    .put("dueAmount", order.dueAmount)
                    .put("subtotalAmount", order.subtotalAmount)
                    .put("discountAmount", order.discountAmount)
                    .put("advancePayment", order.advancePayment)
                    .put("paymentMethod", order.paymentMethod)
                    .put("priority", order.priority)
                    .put("manualSlipNumber", order.manualSlipNumber)
                    .put("fabricDesignDetails", order.fabricDesignDetails)
                    .put("estimatedWorkloadMinutes", order.estimatedWorkloadMinutes)
                    .put("customerId", order.customerId)
                    .put("measurementSnapshot", order.measurementSnapshot)
                    .put("createdAt", order.createdAt)
                    .put("garments", JSONArray().apply {
                        order.garments.forEach { garment ->
                            put(JSONObject()
                                .put("name", garment.name)
                                .put("quantity", garment.quantity)
                                .put("unitPrice", garment.unitPrice)
                                .put("hoursPerPiece", garment.hoursPerPiece))
                        }
                    }))
            }
        }
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORDERS_JSON, json.toString())
            .apply()
    }

    private fun JSONObject.toOrder(): TailorOrder {
        val totalAmount = optLong("totalAmount")
        val dueAmount = optLong("dueAmount")
        val garmentArray = optJSONArray("garments") ?: JSONArray()
        val garments = (0 until garmentArray.length()).mapNotNull { index ->
            garmentArray.optJSONObject(index)?.let { json ->
                OrderGarment(
                    name = json.optString("name"),
                    quantity = json.optInt("quantity", 1),
                    unitPrice = json.optLong("unitPrice"),
                    hoursPerPiece = json.optInt("hoursPerPiece", 3)
                )
            }
        }
        return TailorOrder(
            id = optString("id"),
            customerName = optString("customerName"),
            phoneNumber = optString("phoneNumber"),
            itemDescription = optString("itemDescription"),
            status = optString("status", STATUS_PENDING),
            dueDate = optString("dueDate"),
            totalAmount = totalAmount,
            dueAmount = dueAmount,
            subtotalAmount = optLong("subtotalAmount", totalAmount),
            discountAmount = optLong("discountAmount"),
            advancePayment = optLong("advancePayment", (totalAmount - dueAmount).coerceAtLeast(0)),
            paymentMethod = optString("paymentMethod", "CASH"),
            priority = optString("priority", "NORMAL"),
            manualSlipNumber = optString("manualSlipNumber"),
            fabricDesignDetails = optString("fabricDesignDetails"),
            estimatedWorkloadMinutes = optInt("estimatedWorkloadMinutes"),
            customerId = optString("customerId"),
            measurementSnapshot = optString("measurementSnapshot"),
            garments = garments,
            createdAt = optString("createdAt", optString("dueDate"))
        )
    }

    private fun sampleOrders() = listOf(
        TailorOrder("ORD-101", "Ahmed Khan", "", "2 Shalwar Kameez", STATUS_IN_PROGRESS, "2026-12-28", 3000, 1500, estimatedWorkloadMinutes = 300),
        TailorOrder("ORD-102", "Bilal Ahmed", "", "1 Waistcoat", STATUS_READY, "2026-12-27", 2500, 500),
        TailorOrder("ORD-103", "Usman Ali", "", "3 Kurta", STATUS_PENDING, "2026-12-30", 4500, 2000),
        TailorOrder("ORD-100", "Tariq Mahmood", "", "1 Sherwani", STATUS_OVERDUE, "2026-12-25", 8500, 3000),
        TailorOrder("ORD-099", "Faisal Raza", "", "2 Dress Shirt", STATUS_DELIVERED, "2026-12-24", 2200, 0)
    )
}
