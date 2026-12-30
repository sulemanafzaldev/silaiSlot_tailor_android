package com.bkuc.silaislottailor.data.database

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegacySharedPreferencesMigrationTest {
    @Test
    fun roomSchemaMigrationKeepsPaymentRowsAndAddsOptionalFields() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(instrumentation, SilaiSlotDatabase::class.java)
        val databaseName = "payment_schema_migration_${System.nanoTime()}.db"

        helper.createDatabase(databaseName, 1).use { oldDatabase ->
            oldDatabase.execSQL(
                "INSERT INTO customers (id, name, phoneNumber, legacyOrderCount, legacyBalanceDue, archived) " +
                    "VALUES ('CUSTOMER-912', 'Migration Customer', '03001234567', 1, 1800, 0)"
            )
            oldDatabase.execSQL(
                "INSERT INTO orders (id, customerId, legacyCustomerId, customerNameSnapshot, phoneNumberSnapshot, " +
                    "itemDescription, status, requestedDeliveryDate, deliveryDate, totalAmount, dueAmount, subtotalAmount, " +
                    "discountAmount, advancePayment, paymentMethod, priority, manualSlipNumber, fabricDesignDetails, " +
                    "estimatedWorkloadMinutes, measurementSnapshot, createdAt, currencyCode) VALUES " +
                    "('ORD-912', 'CUSTOMER-912', 'CUSTOMER-912', 'Migration Customer', '03001234567', 'Shalwar Kameez', " +
                    "'PENDING', '2026-12-30', '2026-12-30', 3000, 1800, 3000, 0, 1200, 'CASH', 'NORMAL', '', '', " +
                    "360, '', '2026-12-27', 'PKR')"
            )
            oldDatabase.execSQL(
                "INSERT INTO payment_transactions (id, orderId, amount, method, recordedAt, legacyAggregate) " +
                    "VALUES ('legacy-aggregate-ORD-912', 'ORD-912', 1200, 'CASH', '2026-12-27', 1)"
            )
        }

        helper.runMigrationsAndValidate(
            databaseName,
            3,
            true,
            SilaiSlotDatabase.MIGRATION_1_2,
            SilaiSlotDatabase.MIGRATION_2_3
        ).use { migratedDatabase ->
            migratedDatabase.query(
                "SELECT whatsAppNumber, city, address, notes, photoUri FROM customers WHERE id = 'CUSTOMER-912'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                repeat(5) { column -> assertEquals("", cursor.getString(column)) }
            }
            migratedDatabase.query(
                "SELECT amount, transactionReference, paymentNote, legacyAggregate FROM payment_transactions " +
                    "WHERE id = 'legacy-aggregate-ORD-912'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1200L, cursor.getLong(0))
                assertEquals("", cursor.getString(1))
                assertEquals("", cursor.getString(2))
                assertEquals(1, cursor.getInt(3))
            }
        }
        instrumentation.targetContext.deleteDatabase(databaseName)
    }

    @Test
    fun importsExistingDataOnceAndLeavesPreferencesIntact() = runBlocking {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val context = IsolatedPreferencesContext(targetContext)
        val setup = context.getSharedPreferences("silaislot_setup", Context.MODE_PRIVATE)
        val customers = context.getSharedPreferences("silaislot_customers", Context.MODE_PRIVATE)
        val orders = context.getSharedPreferences("silaislot_orders", Context.MODE_PRIVATE)
        val measurements = context.getSharedPreferences("silaislot_measurements", Context.MODE_PRIVATE)

        setup.edit()
            .putString("setup_json", """{"shopName":"Test Tailors","currencyCode":"PKR","measurementUnit":"inches"}""")
            .putBoolean("setup_completed", true)
            .apply()
        customers.edit()
            .putString("customers_json", """[{"id":"CUSTOMER-900","name":"Test Customer","phoneNumber":"03000000000","orderCount":2,"balanceDue":1800}]""")
            .apply()
        orders.edit()
            .putString(
                "orders_json",
                """[{"id":"ORD-900","customerId":"CUSTOMER-900","customerName":"Test Customer","phoneNumber":"03000000000","itemDescription":"2 Shalwar Kameez","status":"PENDING","dueDate":"2026-12-30","createdAt":"2026-12-27","totalAmount":3000,"dueAmount":1800,"subtotalAmount":3000,"discountAmount":0,"advancePayment":1200,"paymentMethod":"CASH","priority":"NORMAL","estimatedWorkloadMinutes":360,"garments":[{"name":"Shalwar Kameez","quantity":2,"unitPrice":1500,"hoursPerPiece":3}]}]"""
            )
            .apply()
        measurements.edit()
            .putString(
                "measurements_CUSTOMER-900",
                """{"chest":"38","waist":"34","hip":"40","shoulder":"16","sleeve":"24","length":"40","updatedAt":"2026-12-27"}"""
            )
            .apply()

        val database = Room.inMemoryDatabaseBuilder(context, SilaiSlotDatabase::class.java).build()
        try {
            LegacySharedPreferencesMigration.migrate(context, database)

            val dao = database.silaiSlotDao()
            assertEquals(1, dao.observeActiveCustomers().first().size)
            assertEquals("Test Tailors", dao.observeShopSettings().first()?.setupJson?.let { setupJson ->
                org.json.JSONObject(setupJson).optString("shopName")
            })

            val orderWithGarments = dao.observeOrderWithGarments("ORD-900").first()
            assertNotNull(orderWithGarments)
            assertEquals(1, dao.observeOrders().first().size)
            assertEquals(2, orderWithGarments?.garments?.single()?.quantity)
            assertEquals(180, orderWithGarments?.garments?.single()?.minutesPerPiece)
            assertEquals(1200L, dao.observePayments("ORD-900").first().single().amount)
            assertTrue(dao.observePayments("ORD-900").first().single().legacyAggregate)
            assertEquals("38", org.json.JSONObject(dao.observeMeasurements("CUSTOMER-900").first().single().measurementsJson).optString("chest"))

            // A second attempt must not duplicate imported rows, and source preferences remain
            // available for rollback or later migration recovery.
            orders.edit().putString("orders_json", "[]").apply()
            LegacySharedPreferencesMigration.migrate(context, database)

            assertEquals(1, dao.observeOrders().first().size)
            assertTrue(orders.contains("orders_json"))
            assertTrue(customers.contains("customers_json"))
            assertTrue(setup.contains("setup_json"))
            assertTrue(measurements.contains("measurements_CUSTOMER-900"))
            assertNotNull(dao.findMigration("shared_preferences_to_room_v1"))
        } finally {
            database.close()
            context.clearTestPreferences()
        }
    }

    private class IsolatedPreferencesContext(base: Context) : ContextWrapper(base) {
        private val prefix = "silaislot_room_migration_test_${System.nanoTime()}_"
        private val preferences = mutableListOf<android.content.SharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences {
            val sharedPreferences = baseContext.getSharedPreferences(prefix + name, mode)
            preferences += sharedPreferences
            return sharedPreferences
        }

        fun clearTestPreferences() {
            preferences.distinct().forEach { it.edit().clear().commit() }
        }
    }
}
