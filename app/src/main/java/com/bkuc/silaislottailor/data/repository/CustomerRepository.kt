package com.bkuc.silaislottailor.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.bkuc.silaislottailor.data.CustomerMeasurements
import com.bkuc.silaislottailor.data.LocalCustomerStore
import com.bkuc.silaislottailor.data.LocalMeasurementStore
import com.bkuc.silaislottailor.data.TailorCustomer
import com.bkuc.silaislottailor.data.database.CustomerEntity
import com.bkuc.silaislottailor.data.database.LegacySharedPreferencesMigration
import com.bkuc.silaislottailor.data.database.MeasurementEntity
import com.bkuc.silaislottailor.data.database.SilaiSlotDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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

/** Room is authoritative for customer details and measurements. */
class CustomerRepository(context: Context) {
    private val appContext = context.applicationContext
    private val database = SilaiSlotDatabase.getInstance(appContext)
    private val dao = database.silaiSlotDao()

    fun observeCustomers(): Flow<List<CustomerEntity>> = flow {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        emitAll(dao.observeActiveCustomers())
    }.flowOn(Dispatchers.IO)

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

        LegacySharedPreferencesMigration.migrate(appContext, database)
        val customer = database.withTransaction {
            val newCustomer = CustomerEntity(
                id = nextId(dao.getAllCustomers().map(CustomerEntity::id)),
                name = name,
                phoneNumber = phone,
                legacyOrderCount = 0,
                legacyBalanceDue = 0L,
                archived = false,
                whatsAppNumber = whatsApp,
                city = details.city.trim().take(MAX_CITY_LENGTH),
                address = details.address.trim().take(MAX_ADDRESS_LENGTH),
                notes = details.notes.trim().take(MAX_NOTES_LENGTH),
                photoUri = details.photoUri.take(MAX_PHOTO_URI_LENGTH)
            )
            dao.insertCustomer(newCustomer)
            newCustomer
        }

        LocalCustomerStore.synchronizeCustomer(
            appContext,
            TailorCustomer(
                id = customer.id,
                name = customer.name,
                phoneNumber = customer.phoneNumber,
                orderCount = customer.legacyOrderCount,
                balanceDue = customer.legacyBalanceDue,
                whatsAppNumber = customer.whatsAppNumber,
                city = customer.city,
                address = customer.address,
                notes = customer.notes,
                photoUri = customer.photoUri
            )
        )
        return customer
    }

    suspend fun saveInitialMeasurements(
        customerId: String,
        measurements: CustomerMeasurements,
        measurementUnit: String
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
                        garmentType = GARMENT_TYPE,
                        measurementUnit = measurementUnit,
                        measurementsJson = normalized.toSnapshotJson(),
                        fitNotes = "",
                        capturedAt = capturedAt
                    )
                )
            )
        }
        LocalMeasurementStore.save(appContext, customerId, normalized)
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

    private companion object {
        const val DEFAULT_COUNTRY_CODE = "92"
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
