package com.bkuc.silaislottailor.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.bkuc.silaislottailor.data.LocalCustomerStore
import com.bkuc.silaislottailor.data.LocalOrderStore
import com.bkuc.silaislottailor.data.database.CustomerEntity
import com.bkuc.silaislottailor.data.database.LegacySharedPreferencesMigration
import com.bkuc.silaislottailor.data.database.OrderEntity
import com.bkuc.silaislottailor.data.database.PaymentEntity
import com.bkuc.silaislottailor.data.database.SilaiSlotDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.text.SimpleDateFormat
import java.util.Locale

data class PaymentRequest(
    val paymentId: String,
    val orderId: String,
    val amount: Long,
    val method: String,
    val paymentDate: String,
    val transactionReference: String,
    val note: String
)

sealed interface PaymentRecordResult {
    data class Saved(
        val order: OrderEntity,
        val customer: CustomerEntity?,
        val wasAlreadySaved: Boolean
    ) : PaymentRecordResult

    data object OrderNotFound : PaymentRecordResult
    data object InvalidAmount : PaymentRecordResult
    data object AmountExceedsBalance : PaymentRecordResult
    data object InvalidMethod : PaymentRecordResult
    data object InvalidDate : PaymentRecordResult
}

/** Room is authoritative for this payment; legacy stores are mirrored for screens not migrated yet. */
class PaymentRepository(context: Context) {
    private val appContext = context.applicationContext
    private val database = SilaiSlotDatabase.getInstance(appContext)
    private val dao = database.silaiSlotDao()

    fun observeOrder(orderId: String): Flow<OrderEntity?> = flow {
        LegacySharedPreferencesMigration.migrate(appContext, database)
        emitAll(dao.observeOrder(orderId))
    }.flowOn(Dispatchers.IO)

    suspend fun recordPayment(request: PaymentRequest): PaymentRecordResult {
        if (request.paymentId.isBlank() || request.amount <= 0L) return PaymentRecordResult.InvalidAmount
        if (request.method !in PAYMENT_METHODS) return PaymentRecordResult.InvalidMethod
        if (!request.paymentDate.isValidIsoDate()) return PaymentRecordResult.InvalidDate

        LegacySharedPreferencesMigration.migrate(appContext, database)
        val result = database.withTransaction {
            val existingPayment = dao.findPayment(request.paymentId)
            if (existingPayment != null) {
                val existingOrder = dao.getOrder(existingPayment.orderId) ?: return@withTransaction PaymentRecordResult.OrderNotFound
                val customer = existingOrder.customerId?.let { dao.getCustomer(it) }
                return@withTransaction PaymentRecordResult.Saved(existingOrder, customer, wasAlreadySaved = true)
            }

            val order = dao.getOrder(request.orderId) ?: return@withTransaction PaymentRecordResult.OrderNotFound
            if (request.amount > order.dueAmount.coerceAtLeast(0L)) {
                return@withTransaction PaymentRecordResult.AmountExceedsBalance
            }
            val updatedAdvance = try {
                Math.addExact(order.advancePayment, request.amount).coerceAtMost(order.totalAmount)
            } catch (_: ArithmeticException) {
                return@withTransaction PaymentRecordResult.InvalidAmount
            }

            val updatedOrder = order.copy(
                advancePayment = updatedAdvance,
                dueAmount = (order.dueAmount - request.amount).coerceAtLeast(0L),
                paymentMethod = request.method
            )
            val currentCustomer = order.customerId?.let { dao.getCustomer(it) }
            val updatedCustomer = currentCustomer?.copy(
                legacyBalanceDue = (currentCustomer.legacyBalanceDue - request.amount).coerceAtLeast(0L)
            )

            dao.insertPayment(
                PaymentEntity(
                    id = request.paymentId,
                    orderId = request.orderId,
                    amount = request.amount,
                    method = request.method,
                    recordedAt = request.paymentDate,
                    transactionReference = request.transactionReference.trim().take(MAX_REFERENCE_LENGTH),
                    paymentNote = request.note.trim().take(MAX_NOTE_LENGTH),
                    legacyAggregate = false
                )
            )
            check(dao.updateOrder(updatedOrder) == 1) { "Order update did not affect one row" }
            updatedCustomer?.let { check(dao.updateCustomer(it) == 1) { "Customer update did not affect one row" } }

            PaymentRecordResult.Saved(updatedOrder, updatedCustomer, wasAlreadySaved = false)
        }

        if (result is PaymentRecordResult.Saved) {
            LocalOrderStore.synchronizePaymentState(
                context = appContext,
                orderId = result.order.id,
                advancePayment = result.order.advancePayment,
                dueAmount = result.order.dueAmount,
                paymentMethod = result.order.paymentMethod
            )
            result.customer?.let { customer ->
                LocalCustomerStore.synchronizeBalanceDue(appContext, customer.id, customer.legacyBalanceDue)
            }
        }
        return result
    }

    private fun String.isValidIsoDate(): Boolean = runCatching {
        SimpleDateFormat(ISO_DATE_PATTERN, Locale.ROOT).apply { isLenient = false }.parse(this) != null
    }.getOrDefault(false)

    private companion object {
        const val ISO_DATE_PATTERN = "yyyy-MM-dd"
        const val MAX_REFERENCE_LENGTH = 100
        const val MAX_NOTE_LENGTH = 500
        val PAYMENT_METHODS = setOf(
            LocalOrderStore.PAYMENT_CASH,
            LocalOrderStore.PAYMENT_JAZZCASH,
            LocalOrderStore.PAYMENT_EASYPAISA,
            LocalOrderStore.PAYMENT_BANK
        )
    }
}
