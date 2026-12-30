package com.bkuc.silaislottailor.data.database

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Stored setup JSON is kept intact so existing setup fields survive migration. */
@Entity(tableName = "shop_settings")
data class ShopSettingsEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val setupJson: String,
    val welcomeComplete: Boolean,
    val languageComplete: Boolean,
    val shopComplete: Boolean,
    val workingHoursComplete: Boolean,
    val setupCompleted: Boolean
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phoneNumber: String,
    // These retain totals from the legacy store until Room-backed aggregates replace them.
    val legacyOrderCount: Int,
    val legacyBalanceDue: Long,
    val archived: Boolean = false,
    @ColumnInfo(defaultValue = "''") val whatsAppNumber: String = "",
    @ColumnInfo(defaultValue = "''") val city: String = "",
    @ColumnInfo(defaultValue = "''") val address: String = "",
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "''") val photoUri: String = ""
)

@Entity(
    tableName = "orders",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("customerId"), Index("deliveryDate"), Index("status")]
)
data class OrderEntity(
    @PrimaryKey val id: String,
    val customerId: String?,
    /** Keeps a legacy customer ID when its customer row was absent from old preferences. */
    val legacyCustomerId: String?,
    val customerNameSnapshot: String,
    val phoneNumberSnapshot: String,
    val itemDescription: String,
    val status: String,
    val requestedDeliveryDate: String,
    val deliveryDate: String,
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
    val currencyCode: String
)

@Entity(
    tableName = "order_garments",
    foreignKeys = [
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("orderId")]
)
data class OrderGarmentEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val orderId: String,
    val name: String,
    val quantity: Int,
    val unitPrice: Long,
    val minutesPerPiece: Int
)

@Entity(
    tableName = "measurement_records",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("customerId"), Index("capturedAt")]
)
data class MeasurementEntity(
    @PrimaryKey val id: String,
    val customerId: String?,
    val legacyCustomerId: String,
    val garmentType: String,
    val measurementUnit: String,
    val measurementsJson: String,
    val fitNotes: String,
    val capturedAt: String
)

@Entity(
    tableName = "payment_transactions",
    foreignKeys = [
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("orderId"), Index("recordedAt")]
)
data class PaymentEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val amount: Long,
    val method: String,
    val recordedAt: String,
    val transactionReference: String = "",
    val paymentNote: String = "",
    /** True means the row represents the old aggregate, not a reconstructable payment event. */
    val legacyAggregate: Boolean
)

@Entity(tableName = "legacy_migrations")
data class LegacyMigrationEntity(
    @PrimaryKey val migrationKey: String,
    val completedAtEpochMillis: Long,
    val importedCustomers: Int,
    val importedOrders: Int,
    val importedGarments: Int,
    val importedMeasurements: Int,
    val importedPayments: Int,
    val importedShopSettings: Boolean
)

data class OrderWithGarments(
    @androidx.room.Embedded val order: OrderEntity,
    @androidx.room.Relation(parentColumn = "id", entityColumn = "orderId")
    val garments: List<OrderGarmentEntity>
)
