package com.bkuc.silaislottailor.data.database

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Imports the existing JSON preferences once, without deleting or rewriting their source data. */
object LegacySharedPreferencesMigration {
    private const val MIGRATION_KEY = "shared_preferences_to_room_v1"

    private const val SETUP_PREFERENCES = "silaislot_setup"
    private const val ORDERS_PREFERENCES = "silaislot_orders"
    private const val CUSTOMERS_PREFERENCES = "silaislot_customers"
    private const val MEASUREMENTS_PREFERENCES = "silaislot_measurements"

    private const val SETUP_JSON_KEY = "setup_json"
    private const val SETUP_COMPLETED_KEY = "setup_completed"
    private const val ORDERS_JSON_KEY = "orders_json"
    private const val CUSTOMERS_JSON_KEY = "customers_json"
    private const val MEASUREMENTS_KEY_PREFIX = "measurements_"

    suspend fun migrate(context: Context, database: SilaiSlotDatabase) = withContext(Dispatchers.IO) {
        val snapshot = readSnapshot(context.applicationContext)
        if (!snapshot.shouldImport) return@withContext

        val dao = database.silaiSlotDao()
        database.withTransaction {
            if (dao.findMigration(MIGRATION_KEY) != null) return@withTransaction

            val customers = snapshot.customers.toEntities()
            val customerIdByLegacyId = customers.associateBy(
                keySelector = { it.legacySourceId },
                valueTransform = { it.entity.id }
            )
            val orders = snapshot.orders.toEntities(customerIdByLegacyId, snapshot.currencyCode)
            val validOrderIds = orders.mapTo(mutableSetOf()) { it.entity.id }
            val measurements = snapshot.measurements.mapNotNull { legacy ->
                legacy.toEntity(customerIdByLegacyId[legacy.customerId], snapshot.measurementUnit)
            }
            val garments = orders.flatMap { it.garments }
            val payments = orders.mapNotNull { row ->
                row.payment?.takeIf { it.orderId in validOrderIds }
            }

            snapshot.shopSettings?.let { settings -> dao.insertShopSettings(settings) }
            val customerEntities = customers.map { it.entity }
            val orderEntities = orders.map { it.entity }
            if (customerEntities.isNotEmpty()) dao.insertCustomers(customerEntities)
            if (orderEntities.isNotEmpty()) dao.insertOrders(orderEntities)
            if (garments.isNotEmpty()) dao.insertGarments(garments)
            if (measurements.isNotEmpty()) dao.insertMeasurements(measurements)
            if (payments.isNotEmpty()) dao.insertPayments(payments)

            dao.insertMigration(
                LegacyMigrationEntity(
                    migrationKey = MIGRATION_KEY,
                    completedAtEpochMillis = System.currentTimeMillis(),
                    importedCustomers = customers.size,
                    importedOrders = orders.size,
                    importedGarments = garments.size,
                    importedMeasurements = measurements.size,
                    importedPayments = payments.size,
                    importedShopSettings = snapshot.shopSettings != null
                )
            )
        }
    }

    private fun readSnapshot(context: Context): LegacySnapshot {
        val setupPreferences = context.getSharedPreferences(SETUP_PREFERENCES, Context.MODE_PRIVATE)
        val orderPreferences = context.getSharedPreferences(ORDERS_PREFERENCES, Context.MODE_PRIVATE)
        val customerPreferences = context.getSharedPreferences(CUSTOMERS_PREFERENCES, Context.MODE_PRIVATE)
        val measurementPreferences = context.getSharedPreferences(MEASUREMENTS_PREFERENCES, Context.MODE_PRIVATE)

        val setupJson = setupPreferences.getString(SETUP_JSON_KEY, null)
        val setupCompleted = setupPreferences.getBoolean(SETUP_COMPLETED_KEY, false)
        val storedOrders = orderPreferences.getString(ORDERS_JSON_KEY, null)
        val storedCustomers = customerPreferences.getString(CUSTOMERS_JSON_KEY, null)
        val storedMeasurements = measurementPreferences.all.mapNotNull { (key, value) ->
            if (!key.startsWith(MEASUREMENTS_KEY_PREFIX) || value !is String) return@mapNotNull null
            LegacyMeasurement(key.removePrefix(MEASUREMENTS_KEY_PREFIX), value)
        }

        // A brand-new, unfinished setup has nothing to migrate yet. Leave it eligible for a
        // later retry after setup is complete so its final settings are included.
        val shouldImport = setupCompleted || storedOrders != null || storedCustomers != null || storedMeasurements.isNotEmpty()
        val setupStateExists = setupJson != null || setupPreferences.all.keys.any { it.endsWith("_complete") }
        val setup = setupJson?.let { runCatching { JSONObject(it) }.getOrNull() }
        val settings = if (setupStateExists || setupCompleted) {
            ShopSettingsEntity(
                setupJson = setupJson.orEmpty(),
                welcomeComplete = setupPreferences.getBoolean("welcome_complete", false),
                languageComplete = setupPreferences.getBoolean("language_complete", false),
                shopComplete = setupPreferences.getBoolean("shop_complete", false),
                workingHoursComplete = setupPreferences.getBoolean("working_hours_complete", false),
                setupCompleted = setupCompleted
            )
        } else null

        return LegacySnapshot(
            shouldImport = shouldImport,
            shopSettings = settings,
            customers = parseCustomers(storedCustomers),
            orders = parseOrders(storedOrders),
            measurements = storedMeasurements,
            currencyCode = setup?.optString("currencyCode")?.takeIf(String::isNotBlank) ?: "PKR",
            measurementUnit = setup?.optString("measurementUnit")?.takeIf(String::isNotBlank) ?: "inches"
        )
    }

    private fun parseCustomers(jsonText: String?): List<LegacyCustomer> = parseArray(jsonText).mapIndexedNotNull { index, json ->
        json ?: return@mapIndexedNotNull null
        val originalId = json.optString("id")
        LegacyCustomer(
            sourceId = originalId,
            id = originalId.ifBlank { "LEGACY-CUSTOMER-${index + 1}" },
            name = json.optString("name"),
            phoneNumber = json.optString("phoneNumber"),
            orderCount = json.optInt("orderCount"),
            balanceDue = json.optLong("balanceDue")
        )
    }

    private fun parseOrders(jsonText: String?): List<LegacyOrder> = parseArray(jsonText).mapIndexedNotNull { index, json ->
        json ?: return@mapIndexedNotNull null
        val total = json.optLong("totalAmount")
        val due = json.optLong("dueAmount")
        val originalId = json.optString("id")
        val garmentArray = json.optJSONArray("garments") ?: JSONArray()
        val garments = (0 until garmentArray.length()).mapNotNull { garmentIndex ->
            val garment = garmentArray.optJSONObject(garmentIndex) ?: return@mapNotNull null
            val hours = garment.optInt("hoursPerPiece", 3).coerceAtLeast(0)
            OrderGarmentEntity(
                orderId = "", // Filled with the resolved order ID below.
                name = garment.optString("name"),
                quantity = garment.optInt("quantity", 1),
                unitPrice = garment.optLong("unitPrice"),
                minutesPerPiece = (hours.toLong() * 60L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            )
        }
        LegacyOrder(
            id = originalId.ifBlank { "LEGACY-ORDER-${index + 1}" },
            sourceCustomerId = json.optString("customerId").takeIf(String::isNotBlank),
            customerName = json.optString("customerName"),
            phoneNumber = json.optString("phoneNumber"),
            itemDescription = json.optString("itemDescription"),
            status = json.optString("status", "PENDING"),
            dueDate = json.optString("dueDate"),
            totalAmount = total,
            dueAmount = due,
            subtotalAmount = json.optLong("subtotalAmount", total),
            discountAmount = json.optLong("discountAmount"),
            advancePayment = json.optLong("advancePayment", (total - due).coerceAtLeast(0L)),
            paymentMethod = json.optString("paymentMethod", "CASH"),
            priority = json.optString("priority", "NORMAL"),
            manualSlipNumber = json.optString("manualSlipNumber"),
            fabricDesignDetails = json.optString("fabricDesignDetails"),
            estimatedWorkloadMinutes = json.optInt("estimatedWorkloadMinutes").coerceAtLeast(0),
            measurementSnapshot = json.optString("measurementSnapshot"),
            createdAt = json.optString("createdAt", json.optString("dueDate")),
            garments = garments
        )
    }

    private fun parseArray(jsonText: String?): List<JSONObject?> {
        if (jsonText.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(jsonText) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).map(array::optJSONObject)
    }

    private fun List<LegacyCustomer>.toEntities(): List<ResolvedCustomer> {
        val usedIds = mutableSetOf<String>()
        return mapIndexed { index, customer ->
            val uniqueId = uniqueId(customer.id, "LEGACY-CUSTOMER-${index + 1}", usedIds)
            ResolvedCustomer(
                legacySourceId = customer.sourceId.ifBlank { customer.id },
                entity = CustomerEntity(
                    id = uniqueId,
                    name = customer.name,
                    phoneNumber = customer.phoneNumber,
                    legacyOrderCount = customer.orderCount,
                    legacyBalanceDue = customer.balanceDue
                )
            )
        }
    }

    private fun List<LegacyOrder>.toEntities(
        customerIdByLegacyId: Map<String, String>,
        currencyCode: String
    ): List<ResolvedOrder> {
        val usedIds = mutableSetOf<String>()
        return mapIndexed { index, order ->
            val id = uniqueId(order.id, "LEGACY-ORDER-${index + 1}", usedIds)
            val customerId = order.sourceCustomerId?.let(customerIdByLegacyId::get)
            val orderEntity = OrderEntity(
                id = id,
                customerId = customerId,
                legacyCustomerId = order.sourceCustomerId,
                customerNameSnapshot = order.customerName,
                phoneNumberSnapshot = order.phoneNumber,
                itemDescription = order.itemDescription,
                status = order.status,
                requestedDeliveryDate = order.dueDate,
                deliveryDate = order.dueDate,
                totalAmount = order.totalAmount,
                dueAmount = order.dueAmount,
                subtotalAmount = order.subtotalAmount,
                discountAmount = order.discountAmount,
                advancePayment = order.advancePayment,
                paymentMethod = order.paymentMethod,
                priority = order.priority,
                manualSlipNumber = order.manualSlipNumber,
                fabricDesignDetails = order.fabricDesignDetails,
                estimatedWorkloadMinutes = order.estimatedWorkloadMinutes,
                measurementSnapshot = order.measurementSnapshot,
                createdAt = order.createdAt,
                currencyCode = currencyCode
            )
            val garmentEntities = order.garments.map { it.copy(orderId = id) }
            val positiveAdvance = order.advancePayment.takeIf { it > 0L }
            ResolvedOrder(
                entity = orderEntity,
                garments = garmentEntities,
                payment = positiveAdvance?.let { amount ->
                    PaymentEntity(
                        id = "legacy-aggregate-$id",
                        orderId = id,
                        amount = amount,
                        method = order.paymentMethod,
                        recordedAt = order.createdAt.ifBlank { order.dueDate },
                        legacyAggregate = true
                    )
                }
            )
        }
    }

    private fun LegacyMeasurement.toEntity(
        resolvedCustomerId: String?,
        measurementUnit: String
    ): MeasurementEntity? {
        val measurements = runCatching { JSONObject(json) }.getOrNull() ?: return null
        return MeasurementEntity(
            id = "legacy-measurements-${customerId.ifBlank { "unknown" }}",
            customerId = resolvedCustomerId,
            legacyCustomerId = customerId,
            garmentType = "LEGACY_GENERAL",
            measurementUnit = measurementUnit,
            measurementsJson = measurements.toString(),
            fitNotes = "",
            capturedAt = measurements.optString("updatedAt")
        )
    }

    private fun uniqueId(candidate: String, fallback: String, used: MutableSet<String>): String {
        val base = candidate.ifBlank { fallback }
        if (used.add(base)) return base
        var suffix = 2
        while (!used.add("$base-legacy-$suffix")) suffix++
        return "$base-legacy-$suffix"
    }

    private data class LegacySnapshot(
        val shouldImport: Boolean,
        val shopSettings: ShopSettingsEntity?,
        val customers: List<LegacyCustomer>,
        val orders: List<LegacyOrder>,
        val measurements: List<LegacyMeasurement>,
        val currencyCode: String,
        val measurementUnit: String
    )

    private data class LegacyCustomer(
        val sourceId: String,
        val id: String,
        val name: String,
        val phoneNumber: String,
        val orderCount: Int,
        val balanceDue: Long
    )

    private data class LegacyOrder(
        val id: String,
        val sourceCustomerId: String?,
        val customerName: String,
        val phoneNumber: String,
        val itemDescription: String,
        val status: String,
        val dueDate: String,
        val totalAmount: Long,
        val dueAmount: Long,
        val subtotalAmount: Long,
        val discountAmount: Long,
        val advancePayment: Long,
        val paymentMethod: String,
        val priority: String,
        val manualSlipNumber: String,
        val fabricDesignDetails: String,
        val estimatedWorkloadMinutes: Int,
        val measurementSnapshot: String,
        val createdAt: String,
        val garments: List<OrderGarmentEntity>
    )

    private data class LegacyMeasurement(val customerId: String, val json: String)

    private data class ResolvedCustomer(val legacySourceId: String, val entity: CustomerEntity)

    private data class ResolvedOrder(
        val entity: OrderEntity,
        val garments: List<OrderGarmentEntity>,
        val payment: PaymentEntity?
    )
}
