package com.bkuc.silaislottailor.data.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface SilaiSlotDao {
    @Query("SELECT * FROM shop_settings WHERE id = 1 LIMIT 1")
    fun observeShopSettings(): Flow<ShopSettingsEntity?>

    @Query("SELECT * FROM customers WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun observeActiveCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    fun observeCustomer(customerId: String): Flow<CustomerEntity?>

    @Query("SELECT * FROM orders ORDER BY deliveryDate, id")
    fun observeOrders(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    fun observeOrder(orderId: String): Flow<OrderEntity?>

    @Query("SELECT * FROM orders WHERE customerId = :customerId OR legacyCustomerId = :customerId ORDER BY deliveryDate DESC, id DESC")
    fun observeCustomerOrders(customerId: String): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE customerId = :customerId OR legacyCustomerId = :customerId ORDER BY deliveryDate DESC, id DESC")
    suspend fun getCustomerOrders(customerId: String): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrder(orderId: String): OrderEntity?

    @Update
    suspend fun updateOrder(order: OrderEntity): Int

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    suspend fun getCustomer(customerId: String): CustomerEntity?

    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE")
    suspend fun getAllCustomers(): List<CustomerEntity>

    @Update
    suspend fun updateCustomer(customer: CustomerEntity): Int

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    fun observeOrderWithGarments(orderId: String): Flow<OrderWithGarments?>

    @Query("SELECT * FROM measurement_records WHERE customerId = :customerId OR legacyCustomerId = :customerId ORDER BY capturedAt DESC")
    fun observeMeasurements(customerId: String): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM payment_transactions WHERE orderId = :orderId ORDER BY recordedAt, id")
    fun observePayments(orderId: String): Flow<List<PaymentEntity>>

    @Query(
        "SELECT payment_transactions.* FROM payment_transactions " +
            "INNER JOIN orders ON orders.id = payment_transactions.orderId " +
            "WHERE orders.customerId = :customerId OR orders.legacyCustomerId = :customerId " +
            "ORDER BY payment_transactions.recordedAt DESC, payment_transactions.id DESC"
    )
    fun observeCustomerPayments(customerId: String): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM legacy_migrations WHERE migrationKey = :migrationKey LIMIT 1")
    suspend fun findMigration(migrationKey: String): LegacyMigrationEntity?

    @Query("SELECT * FROM payment_transactions WHERE id = :paymentId LIMIT 1")
    suspend fun findPayment(paymentId: String): PaymentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertShopSettings(settings: ShopSettingsEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomers(customers: List<CustomerEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomer(customer: CustomerEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrders(orders: List<OrderEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGarments(garments: List<OrderGarmentEntity>)

    @Query("DELETE FROM order_garments WHERE orderId = :orderId")
    suspend fun deleteGarmentsForOrder(orderId: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMeasurements(measurements: List<MeasurementEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayments(payments: List<PaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: PaymentEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMigration(migration: LegacyMigrationEntity)
}

@Database(
    entities = [
        ShopSettingsEntity::class,
        CustomerEntity::class,
        OrderEntity::class,
        OrderGarmentEntity::class,
        MeasurementEntity::class,
        PaymentEntity::class,
        LegacyMigrationEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class SilaiSlotDatabase : RoomDatabase() {
    abstract fun silaiSlotDao(): SilaiSlotDao

    companion object {
        private const val DATABASE_NAME = "silaislot.db"

        @Volatile
        private var instance: SilaiSlotDatabase? = null

        fun getInstance(context: Context): SilaiSlotDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                SilaiSlotDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
                .also { instance = it }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE payment_transactions ADD COLUMN transactionReference TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE payment_transactions ADD COLUMN paymentNote TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN whatsAppNumber TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customers ADD COLUMN city TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customers ADD COLUMN address TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customers ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customers ADD COLUMN photoUri TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
