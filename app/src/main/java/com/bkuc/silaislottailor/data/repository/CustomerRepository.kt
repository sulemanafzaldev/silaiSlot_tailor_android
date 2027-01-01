package com.bkuc.silaislottailor.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.bkuc.silaislottailor.data.CustomerMeasurements
import com.bkuc.silaislottailor.data.LocalCustomerStore
import com.bkuc.silaislottailor.data.LocalMeasurementStore
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.SetupBackupStore
import com.bkuc.silaislottailor.data.TailorOrder
import com.bkuc.silaislottailor.data.TailorCustomer
import com.bkuc.silaislottailor.data.database.CustomerEntity
import com.bkuc.silaislottailor.data.database.LegacySharedPreferencesMigration
import com.bkuc.silaislottailor.data.database.MeasurementEntity
import com.bkuc.silaislottailor.data.database.OrderEntity
import com.bkuc.silaislottailor.data.database.OrderGarmentEntity
import com.bkuc.silaislottailor.data.database.PaymentEntity
import com.bkuc.silaislottailor.data.database.SilaiSlotDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class NewCustomerDetails(
    val name: String,
    val countryCode: String,
    val mobileNumber: String,
    val whatsAppNumber: String,
    val sameWhatsAppNumber: Boolean,
    val city: String,
    val address: String,
    val notes: String,
    val photoUri: String
)

data class CustomerProfileData(
    val customer: CustomerEntity?,
    val orders: List<com.bkuc.silaislottailor.data.database.OrderEntity>,
    val measurements: List<MeasurementEntity>,
    val payments: List<com.bkuc.silaislottailor.data.database.PaymentEntity>
)

/** Room is authoritative for customer details and measurements. */
class CustomerRepository(context: Context) {
    private val appContext = context.applicationContext
    private val database = SilaiSlotDatabase.getInstance(appContext)
    private val dao = database.silaiSlotDao()

    fun observeCustomers(): Flow<List<CustomerEntity>> = flow {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        emitAll(dao.observeActiveCustomers())
    }.flowOn(Dispatchers.IO)

    fun observeProfile(customerId: String): Flow<CustomerProfileData> = flow {
        refreshLegacyOrderState(customerId)
        emitAll(
            combine(
                dao.observeCustomer(customerId),
                dao.observeCustomerOrders(customerId),
                dao.observeMeasurements(customerId),
                dao.observeCustomerPayments(customerId)
            ) { customer, orders, measurements, payments ->
                CustomerProfileData(customer, orders, measurements, payments)
            }
        )
    }.flowOn(Dispatchers.IO)

    suspend fun refreshLegacyOrderState(customerId: String) {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        synchronizeLegacyOrders(customerId)
    }

    suspend fun nextCustomerId(): String {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        return nextId(dao.getAllCustomers().map(CustomerEntity::id))
    }

    suspend fun findPotentialDuplicate(countryCode: String, mobileNumber: String): CustomerEntity? {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        val normalized = normalizedPhone(countryCode, mobileNumber)
        if (normalized.isBlank()) return null
        return dao.getAllCustomers().firstOrNull { !it.archived && normalizedStoredPhone(it.phoneNumber) == normalized }
    }

    suspend fun createCustomer(details: NewCustomerDetails): CustomerEntity {
        val normalized = normalizeDetails(details)

        LegacySharedPreferencesMigration.migrate(appContext, database)
        val customer = database.withTransaction {
            val newCustomer = CustomerEntity(
                id = nextId(dao.getAllCustomers().map(CustomerEntity::id)),
                name = normalized.name,
                phoneNumber = normalized.phone,
                legacyOrderCount = 0,
                legacyBalanceDue = 0L,
                archived = false,
                whatsAppNumber = normalized.whatsApp,
                city = normalized.city,
                address = normalized.address,
                notes = normalized.notes,
                photoUri = normalized.photoUri
            )
            dao.insertCustomer(newCustomer)
            newCustomer
        }

        customer.synchronizeLegacyStore()
        return customer
    }

    suspend fun updateCustomerDetails(customerId: String, details: NewCustomerDetails): CustomerEntity {
        val normalized = normalizeDetails(details)
        LegacySharedPreferencesMigration.migrate(appContext, database)
        val updated = database.withTransaction {
            val current = requireNotNull(dao.getCustomer(customerId)) { "Customer no longer exists" }
            current.copy(
                name = normalized.name,
                phoneNumber = normalized.phone,
                whatsAppNumber = normalized.whatsApp,
                city = normalized.city,
                address = normalized.address,
                notes = normalized.notes,
                photoUri = normalized.photoUri
            ).also { check(dao.updateCustomer(it) == 1) { "Customer update did not affect one row" } }
        }
        updated.synchronizeLegacyStore()
        return updated
    }

    suspend fun saveInitialMeasurements(
        customerId: String,
        measurements: CustomerMeasurements,
        measurementUnit: String,
        garmentType: String = GARMENT_TYPE,
        fitNotes: String = ""
    ) {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        val capturedAt = SimpleDateFormat(ISO_DATE_PATTERN, Locale.ROOT).format(Date())
        val normalized = measurements.copy(updatedAt = capturedAt)
        database.withTransaction {
            requireNotNull(dao.getCustomer(customerId)) { "Customer no longer exists" }
            dao.insertMeasurements(
                listOf(
                    MeasurementEntity(
                        id = UUID.randomUUID().toString(),
                        customerId = customerId,
                        legacyCustomerId = customerId,
                        garmentType = garmentType,
                        measurementUnit = measurementUnit,
                        measurementsJson = normalized.toSnapshotJson(),
                        fitNotes = fitNotes,
                        capturedAt = capturedAt
                    )
                )
            )
        }
        LocalMeasurementStore.save(appContext, customerId, normalized)
    }

    suspend fun saveGarmentMeasurements(
        customerId: String,
        garmentType: String,
        measurementUnit: String,
        values: Map<String, String>,
        preferences: Map<String, String>,
        fitNotes: String
    ) {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        val capturedAt = SimpleDateFormat(ISO_DATE_PATTERN, Locale.ROOT).format(Date())
        val legacyValues = CustomerMeasurements(
            chest = values.firstValue("kameez_chest", "shirt_chest", "chest"),
            waist = values.firstValue("kameez_waist", "pant_waist", "trouser_waist", "waist"),
            hip = values.firstValue("kameez_hip", "pant_hip", "trouser_hip", "hip"),
            shoulder = values.firstValue("kameez_shoulder", "shirt_shoulder", "shoulder"),
            sleeve = values.firstValue("kameez_sleeve", "shirt_sleeve", "sleeve"),
            length = values.firstValue("kameez_length", "shirt_length", "kurta_length", "length"),
            updatedAt = capturedAt
        )
        val snapshot = JSONObject()
            .put("schemaVersion", 1)
            .put("values", JSONObject(values))
            .put("preferences", JSONObject(preferences))
            .put("specialInstructions", fitNotes)
            .put("chest", legacyValues.chest)
            .put("waist", legacyValues.waist)
            .put("hip", legacyValues.hip)
            .put("shoulder", legacyValues.shoulder)
            .put("sleeve", legacyValues.sleeve)
            .put("length", legacyValues.length)
            .put("updatedAt", capturedAt)
            .toString()

        database.withTransaction {
            requireNotNull(dao.getCustomer(customerId)) { "Customer no longer exists" }
            dao.insertMeasurements(
                listOf(
                    MeasurementEntity(
                        id = UUID.randomUUID().toString(),
                        customerId = customerId,
                        legacyCustomerId = customerId,
                        garmentType = garmentType,
                        measurementUnit = measurementUnit,
                        measurementsJson = snapshot,
                        fitNotes = fitNotes,
                        capturedAt = capturedAt
                    )
                )
            )
        }
        val reusableValues = listOf(
            legacyValues.chest,
            legacyValues.waist,
            legacyValues.hip,
            legacyValues.shoulder,
            legacyValues.sleeve,
            legacyValues.length
        )
        if (reusableValues.all { it.toDoubleOrNull()?.let { value -> value > 0.0 } == true }) {
            LocalMeasurementStore.save(appContext, customerId, legacyValues)
        }
    }

    private fun Map<String, String>.firstValue(vararg keys: String): String =
        keys.firstNotNullOfOrNull { key -> get(key)?.takeIf(String::isNotBlank) }.orEmpty()

    private fun normalizeDetails(details: NewCustomerDetails): NormalizedCustomerDetails {
        val name = details.name.trim().take(MAX_NAME_LENGTH)
        require(name.isNotEmpty()) { "Customer name is required" }
        val phone = formatPhone(details.countryCode, details.mobileNumber)
        require(phone.isNotBlank()) { "A valid mobile number is required" }
        val whatsApp = if (details.sameWhatsAppNumber) phone else {
            details.whatsAppNumber.trim().take(MAX_PHONE_LENGTH).let { value ->
                if (value.isBlank()) "" else formatPhone(details.countryCode, value).also {
                    require(it.isNotBlank()) { "A valid WhatsApp number is required" }
                }
            }
        }
        return NormalizedCustomerDetails(
            name = name,
            phone = phone,
            whatsApp = whatsApp,
            city = details.city.trim().take(MAX_CITY_LENGTH),
            address = details.address.trim().take(MAX_ADDRESS_LENGTH),
            notes = details.notes.trim().take(MAX_NOTES_LENGTH),
            photoUri = details.photoUri.take(MAX_PHOTO_URI_LENGTH)
        )
    }

    private fun CustomerEntity.synchronizeLegacyStore() {
        LocalCustomerStore.synchronizeCustomer(
            appContext,
            TailorCustomer(
                id = id,
                name = name,
                phoneNumber = phoneNumber,
                orderCount = legacyOrderCount,
                balanceDue = legacyBalanceDue,
                whatsAppNumber = whatsAppNumber,
                city = city,
                address = address,
                notes = notes,
                photoUri = photoUri
            )
        )
    }

    private suspend fun synchronizeLegacyOrders(customerId: String) {
        val customer = dao.getCustomer(customerId) ?: return
        val legacyOrders = LocalOrderStore.getStoredOrders(appContext).filter { order ->
            order.customerId == customerId ||
                (order.customerId.isBlank() && order.customerName.equals(customer.name, ignoreCase = true))
        }
        if (legacyOrders.isEmpty()) return
        val currencyCode = SetupBackupStore.savedSetup(appContext)?.optString("currencyCode")
            ?.takeIf(String::isNotBlank) ?: DEFAULT_CURRENCY_CODE

        database.withTransaction {
            legacyOrders.forEach { legacy ->
                val existing = dao.getOrder(legacy.id)
                val order = legacy.toEntity(customerId, currencyCode)
                if (existing == null) {
                    dao.insertOrders(listOf(order))
                    legacy.toGarments().takeIf { it.isNotEmpty() }?.let { dao.insertGarments(it) }
                    legacy.toLegacyAdvance()?.let { dao.insertPayments(listOf(it)) }
                } else {
                    check(dao.updateOrder(order.copy(customerId = existing.customerId ?: customerId)) == 1) {
                        "Customer order update did not affect one row"
                    }
                    dao.deleteGarmentsForOrder(legacy.id)
                    legacy.toGarments().takeIf { it.isNotEmpty() }?.let { dao.insertGarments(it) }
                }
            }
            val current = dao.getCustomer(customerId) ?: return@withTransaction
            val customerOrders = dao.getCustomerOrders(customerId)
            if (customerOrders.isNotEmpty()) {
                val updatedCustomer = current.copy(
                    legacyOrderCount = maxOf(current.legacyOrderCount, customerOrders.size),
                    legacyBalanceDue = customerOrders.sumOf { it.dueAmount.coerceAtLeast(0L) }
                )
                check(dao.updateCustomer(updatedCustomer) == 1) { "Customer summary update did not affect one row" }
            }
        }
    }

    private fun TailorOrder.toEntity(customerId: String, currencyCode: String) = OrderEntity(
        id = id,
        customerId = customerId,
        legacyCustomerId = customerId,
        customerNameSnapshot = customerName,
        phoneNumberSnapshot = phoneNumber,
        itemDescription = itemDescription,
        status = status,
        requestedDeliveryDate = dueDate,
        deliveryDate = dueDate,
        totalAmount = totalAmount.coerceAtLeast(0L),
        dueAmount = dueAmount.coerceAtLeast(0L),
        subtotalAmount = subtotalAmount.coerceAtLeast(0L),
        discountAmount = discountAmount.coerceAtLeast(0L),
        advancePayment = advancePayment.coerceAtLeast(0L),
        paymentMethod = paymentMethod,
        priority = priority,
        manualSlipNumber = manualSlipNumber,
        fabricDesignDetails = fabricDesignDetails,
        estimatedWorkloadMinutes = estimatedWorkloadMinutes.coerceAtLeast(0),
        measurementSnapshot = measurementSnapshot,
        createdAt = createdAt,
        currencyCode = currencyCode
    )

    private fun TailorOrder.toGarments() = garments.map { garment ->
        val minutesPerPiece = (garment.hoursPerPiece.coerceAtLeast(0).toLong() * 60L)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        OrderGarmentEntity(
            orderId = id,
            name = garment.name,
            quantity = garment.quantity.coerceAtLeast(0),
            unitPrice = garment.unitPrice.coerceAtLeast(0L),
            minutesPerPiece = minutesPerPiece
        )
    }

    private fun TailorOrder.toLegacyAdvance(): PaymentEntity? = advancePayment
        .takeIf { it > 0L }
        ?.let { amount ->
            PaymentEntity(
                id = "legacy-aggregate-$id",
                orderId = id,
                amount = amount,
                method = paymentMethod,
                recordedAt = createdAt.ifBlank { dueDate },
                legacyAggregate = true
            )
        }

    private fun nextId(ids: List<String>): String {
        val next = ids.mapNotNull { it.substringAfterLast('-').toIntOrNull() }.maxOrNull()?.plus(1) ?: 1
        return "CUS-${next.toString().padStart(3, '0')}"
    }

    private fun formatPhone(countryCode: String, value: String): String {
        val country = countryCode.filter(Char::isDigit).take(MAX_COUNTRY_CODE_DIGITS)
        var national = value.filter(Char::isDigit).take(MAX_PHONE_LENGTH)
        if (national.startsWith('0') && national.length > MIN_PHONE_DIGITS) national = national.drop(1)
        if (country.isBlank() || national.length !in MIN_PHONE_DIGITS..MAX_PHONE_LENGTH) return ""
        val grouped = if (national.length > 7) "${national.take(3)} ${national.drop(3)}" else national
        return "+$country $grouped"
    }

    private fun normalizedPhone(countryCode: String, value: String): String {
        val country = countryCode.filter(Char::isDigit).take(MAX_COUNTRY_CODE_DIGITS)
        var national = value.filter(Char::isDigit).take(MAX_PHONE_LENGTH)
        if (national.startsWith(country) && country.isNotBlank()) national = national.removePrefix(country)
        if (national.startsWith('0') && national.length > MIN_PHONE_DIGITS) national = national.drop(1)
        return if (country.isBlank() || national.length !in MIN_PHONE_DIGITS..MAX_PHONE_LENGTH) "" else country + national
    }

    private fun normalizedStoredPhone(value: String): String {
        val digits = value.filter(Char::isDigit)
        if (digits.isBlank()) return ""
        return when {
            digits.startsWith(DEFAULT_COUNTRY_CODE) -> digits
            digits.startsWith('0') -> DEFAULT_COUNTRY_CODE + digits.drop(1)
            else -> DEFAULT_COUNTRY_CODE + digits
        }
    }

    private data class NormalizedCustomerDetails(
        val name: String,
        val phone: String,
        val whatsApp: String,
        val city: String,
        val address: String,
        val notes: String,
        val photoUri: String
    )

    private companion object {
        const val DEFAULT_COUNTRY_CODE = "92"
        const val DEFAULT_CURRENCY_CODE = "PKR"
        const val GARMENT_TYPE = "SHALWAR_KAMEEZ"
        const val ISO_DATE_PATTERN = "yyyy-MM-dd"
        const val MIN_PHONE_DIGITS = 7
        const val MAX_PHONE_LENGTH = 15
        const val MAX_COUNTRY_CODE_DIGITS = 4
        const val MAX_NAME_LENGTH = 80
        const val MAX_CITY_LENGTH = 80
        const val MAX_ADDRESS_LENGTH = 240
        const val MAX_NOTES_LENGTH = 500
        const val MAX_PHOTO_URI_LENGTH = 2000
    }
}
