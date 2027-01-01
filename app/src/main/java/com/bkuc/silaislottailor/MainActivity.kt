package com.bkuc.silaislottailor

import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bkuc.silaislottailor.databinding.ActivityMainBinding
import com.bkuc.silaislottailor.ui.main.CalendarFragment
import com.bkuc.silaislottailor.ui.main.AddCustomerFragment
import com.bkuc.silaislottailor.ui.main.CustomersFragment
import com.bkuc.silaislottailor.ui.main.CustomerProfileFragment
import com.bkuc.silaislottailor.ui.main.DeliveryAvailabilityFragment
import com.bkuc.silaislottailor.ui.main.HomeFragment
import com.bkuc.silaislottailor.ui.main.MainTab
import com.bkuc.silaislottailor.ui.main.MeasurementEntryFragment
import com.bkuc.silaislottailor.ui.main.MoreFragment
import com.bkuc.silaislottailor.ui.main.NewOrderFragment
import com.bkuc.silaislottailor.ui.main.OrderDetailsFragment
import com.bkuc.silaislottailor.ui.main.OrderReviewFragment
import com.bkuc.silaislottailor.ui.main.OrdersFragment
import com.bkuc.silaislottailor.ui.main.RecordPaymentFragment
import com.bkuc.silaislottailor.ui.main.SelectGarmentFragment

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var selectedTab = MainTab.HOME
    private var isNewOrderScreen = false
    private var isAvailabilityScreen = false
    private var isOrderReviewScreen = false
    private var isOrderDetailsScreen = false
    private var isRecordPaymentScreen = false
    private var isAddCustomerScreen = false
    private var isCustomerProfileScreen = false
    private var isGarmentSelectionScreen = false
    private var isMeasurementEntryScreen = false
    private var profileOpenedFromDetails = false
    private var detailsOpenedFromProfile = false
    private var detailsOpenedFromList = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        selectedTab = savedInstanceState?.getString(STATE_SELECTED_TAB)
            ?.let { runCatching { MainTab.valueOf(it) }.getOrNull() }
            ?: MainTab.HOME
        isNewOrderScreen = savedInstanceState?.getBoolean(STATE_NEW_ORDER_SCREEN) ?: false
        isAvailabilityScreen = savedInstanceState?.getBoolean(STATE_AVAILABILITY_SCREEN) ?: false
        isOrderReviewScreen = savedInstanceState?.getBoolean(STATE_ORDER_REVIEW_SCREEN) ?: false
        isOrderDetailsScreen = savedInstanceState?.getBoolean(STATE_ORDER_DETAILS_SCREEN) ?: false
        isRecordPaymentScreen = savedInstanceState?.getBoolean(STATE_RECORD_PAYMENT_SCREEN) ?: false
        isAddCustomerScreen = savedInstanceState?.getBoolean(STATE_ADD_CUSTOMER_SCREEN) ?: false
        isCustomerProfileScreen = savedInstanceState?.getBoolean(STATE_CUSTOMER_PROFILE_SCREEN) ?: false
        isGarmentSelectionScreen = savedInstanceState?.getBoolean(STATE_GARMENT_SELECTION_SCREEN) ?: false
        isMeasurementEntryScreen = savedInstanceState?.getBoolean(STATE_MEASUREMENT_ENTRY_SCREEN) ?: false
        profileOpenedFromDetails = savedInstanceState?.getBoolean(STATE_PROFILE_FROM_DETAILS) ?: false
        detailsOpenedFromProfile = savedInstanceState?.getBoolean(STATE_DETAILS_FROM_PROFILE) ?: false
        detailsOpenedFromList = savedInstanceState?.getBoolean(STATE_DETAILS_FROM_LIST) ?: false

        binding.navHome.setOnClickListener { showTab(MainTab.HOME) }
        binding.navOrders.setOnClickListener { showTab(MainTab.ORDERS) }
        binding.navCustomers.setOnClickListener { showTab(MainTab.CUSTOMERS) }
        binding.navCalendar.setOnClickListener { showTab(MainTab.CALENDAR) }
        binding.navMore.setOnClickListener { showTab(MainTab.MORE) }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isMeasurementEntryScreen -> returnFromMeasurementEntry()
                    isGarmentSelectionScreen -> returnFromGarmentSelection()
                    isAddCustomerScreen -> returnFromAddCustomer()
                    isRecordPaymentScreen -> returnFromRecordPayment()
                    isOrderDetailsScreen -> returnFromOrderDetails()
                    isCustomerProfileScreen -> returnFromCustomerProfile()
                    isOrderReviewScreen -> returnToNewOrder()
                    isAvailabilityScreen -> returnToNewOrder()
                    isNewOrderScreen -> showTab(MainTab.ORDERS)
                    selectedTab != MainTab.HOME -> showTab(MainTab.HOME)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        binding.bottomNavigation.visibility = if (isNewOrderScreen || isAvailabilityScreen || isOrderReviewScreen || isOrderDetailsScreen || isRecordPaymentScreen || isAddCustomerScreen || isCustomerProfileScreen || isGarmentSelectionScreen || isMeasurementEntryScreen) {
            android.view.View.GONE
        } else android.view.View.VISIBLE
        renderSelectedTab()
        if (savedInstanceState == null) showTab(MainTab.HOME)
    }

    fun showTab(tab: MainTab) {
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        selectedTab = tab
        isNewOrderScreen = false
        isAvailabilityScreen = false
        isOrderReviewScreen = false
        isOrderDetailsScreen = false
        isRecordPaymentScreen = false
        isAddCustomerScreen = false
        isCustomerProfileScreen = false
        isGarmentSelectionScreen = false
        isMeasurementEntryScreen = false
        profileOpenedFromDetails = false
        detailsOpenedFromProfile = false
        detailsOpenedFromList = false
        binding.bottomNavigation.visibility = android.view.View.VISIBLE
        renderSelectedTab()
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.main_container, fragmentFor(tab), tab.name)
            .commit()
    }

    fun showCustomerOrders(customerName: String) {
        selectedTab = MainTab.ORDERS
        isNewOrderScreen = false
        isAvailabilityScreen = false
        isOrderReviewScreen = false
        isOrderDetailsScreen = false
        isRecordPaymentScreen = false
        isCustomerProfileScreen = false
        isGarmentSelectionScreen = false
        isMeasurementEntryScreen = false
        profileOpenedFromDetails = false
        detailsOpenedFromProfile = false
        detailsOpenedFromList = false
        binding.bottomNavigation.visibility = android.view.View.VISIBLE
        renderSelectedTab()
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.main_container, OrdersFragment.forCustomer(customerName), MainTab.ORDERS.name)
            .commit()
    }

    fun showAddCustomer(forOrder: Boolean = false) {
        if (isAddCustomerScreen) return
        isAddCustomerScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(R.id.main_container, AddCustomerFragment.newInstance(forOrder), ADD_CUSTOMER_TAG)
            .addToBackStack(ADD_CUSTOMER_TAG)
            .commit()
    }

    fun returnFromAddCustomer() {
        if (!isAddCustomerScreen) return
        isAddCustomerScreen = false
        supportFragmentManager.popBackStackImmediate(
            ADD_CUSTOMER_TAG,
            androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        binding.bottomNavigation.visibility = if (isNewOrderScreen || isOrderDetailsScreen || isCustomerProfileScreen) {
            android.view.View.GONE
        } else android.view.View.VISIBLE
        renderSelectedTab()
    }

    fun showNewOrder(customerId: String? = null) {
        selectedTab = MainTab.ORDERS
        isNewOrderScreen = true
        isAvailabilityScreen = false
        isOrderReviewScreen = false
        isOrderDetailsScreen = false
        isRecordPaymentScreen = false
        isCustomerProfileScreen = false
        isGarmentSelectionScreen = false
        isMeasurementEntryScreen = false
        profileOpenedFromDetails = false
        detailsOpenedFromProfile = false
        detailsOpenedFromList = false
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.main_container, NewOrderFragment.newInstance(customerId), NEW_ORDER_TAG)
            .commit()
    }

    fun showCustomerProfile(customerId: String) {
        if (customerId.isBlank() || isCustomerProfileScreen) return
        profileOpenedFromDetails = isOrderDetailsScreen
        if (profileOpenedFromDetails) {
            isOrderDetailsScreen = false
        }
        isCustomerProfileScreen = true
        isGarmentSelectionScreen = false
        isMeasurementEntryScreen = false
        isRecordPaymentScreen = false
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(R.id.main_container, CustomerProfileFragment.newInstance(customerId), CUSTOMER_PROFILE_TAG)
            .addToBackStack(CUSTOMER_PROFILE_TAG)
            .commit()
    }

    fun showGarmentSelection(
        customerName: String,
        customerId: String,
        customerIsActive: Boolean,
        savedGarmentTypes: List<String>,
        initialGarmentType: String? = null
    ) {
        if (!isCustomerProfileScreen || isGarmentSelectionScreen || customerId.isBlank()) return
        isGarmentSelectionScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(
                R.id.main_container,
                SelectGarmentFragment.newInstance(
                    customerName,
                    customerId,
                    customerIsActive,
                    savedGarmentTypes,
                    initialGarmentType
                ),
                GARMENT_SELECTION_TAG
            )
            .addToBackStack(GARMENT_SELECTION_TAG)
            .commit()
    }

    fun returnFromGarmentSelection() {
        if (!isGarmentSelectionScreen) return
        isGarmentSelectionScreen = false
        supportFragmentManager.popBackStackImmediate(
            GARMENT_SELECTION_TAG,
            androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        binding.bottomNavigation.visibility = android.view.View.GONE
    }

    fun completeGarmentSelection(garmentType: String, isEditing: Boolean = false) {
        if (garmentType.isBlank() || !isGarmentSelectionScreen) return
        returnFromGarmentSelection()
        supportFragmentManager.setFragmentResult(
            SelectGarmentFragment.RESULT_KEY,
            Bundle().apply {
                putString(SelectGarmentFragment.RESULT_SELECTED_TYPE, garmentType)
                putBoolean(SelectGarmentFragment.RESULT_IS_EDITING, isEditing)
            }
        )
    }

    fun showMeasurementEntry(customerId: String, garmentType: String, isEditing: Boolean) {
        if (!isCustomerProfileScreen || customerId.isBlank() || garmentType.isBlank() || isMeasurementEntryScreen) return
        isMeasurementEntryScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(
                R.id.main_container,
                MeasurementEntryFragment.newInstance(customerId, garmentType, isEditing),
                MEASUREMENT_ENTRY_TAG
            )
            .addToBackStack(MEASUREMENT_ENTRY_TAG)
            .commit()
    }

    fun returnFromMeasurementEntry() {
        if (!isMeasurementEntryScreen) return
        isMeasurementEntryScreen = false
        supportFragmentManager.popBackStackImmediate(
            MEASUREMENT_ENTRY_TAG,
            androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        binding.bottomNavigation.visibility = android.view.View.GONE
    }

    fun createOrderFromMeasurement(customerId: String) {
        if (!isMeasurementEntryScreen || customerId.isBlank()) return
        isMeasurementEntryScreen = false
        supportFragmentManager.popBackStackImmediate(
            MEASUREMENT_ENTRY_TAG,
            androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        showNewOrder(customerId)
    }

    fun showCustomerOrderDetails(orderId: String) {
        openCustomerOrderDetails(orderId, openPayment = false)
    }

    fun showCustomerPayment(orderId: String) {
        openCustomerOrderDetails(orderId, openPayment = true)
    }

    private fun openCustomerOrderDetails(orderId: String, openPayment: Boolean) {
        if (!isCustomerProfileScreen || orderId.isBlank()) return
        isOrderDetailsScreen = true
        isRecordPaymentScreen = false
        detailsOpenedFromProfile = true
        isNewOrderScreen = false
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(R.id.main_container, OrderDetailsFragment.newInstance(orderId), CUSTOMER_PROFILE_ORDER_DETAILS_TAG)
            .commitNow()
        if (openPayment) showRecordPayment(orderId)
    }

    fun returnFromCustomerProfile() {
        if (!isCustomerProfileScreen) return
        isCustomerProfileScreen = false
        isGarmentSelectionScreen = false
        isMeasurementEntryScreen = false
        supportFragmentManager.popBackStackImmediate(
            CUSTOMER_PROFILE_TAG,
            androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        if (profileOpenedFromDetails) {
            profileOpenedFromDetails = false
            isOrderDetailsScreen = true
            binding.bottomNavigation.visibility = android.view.View.GONE
        } else {
            binding.bottomNavigation.visibility = if (isNewOrderScreen || isOrderDetailsScreen) {
                android.view.View.GONE
            } else android.view.View.VISIBLE
        }
        renderSelectedTab()
    }

    fun showDeliveryAvailability(arguments: Bundle) {
        selectedTab = MainTab.ORDERS
        isNewOrderScreen = true
        isAvailabilityScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(R.id.main_container, DeliveryAvailabilityFragment.newInstance(arguments), AVAILABILITY_TAG)
            .addToBackStack(AVAILABILITY_TAG)
            .commit()
    }

    fun returnToNewOrder() {
        if (isOrderReviewScreen) {
            supportFragmentManager.findFragmentByTag(ORDER_REVIEW_TAG)?.let { review ->
                supportFragmentManager.beginTransaction().remove(review).commit()
            }
            isOrderReviewScreen = false
            isAvailabilityScreen = false
            isNewOrderScreen = true
            binding.bottomNavigation.visibility = android.view.View.GONE
            return
        }
        if (!isAvailabilityScreen) return
        isAvailabilityScreen = false
        isNewOrderScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.popBackStack()
    }

    fun showOrderReview(arguments: Bundle) {
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        isAvailabilityScreen = false
        isOrderReviewScreen = true
        isNewOrderScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.findFragmentByTag(ORDER_REVIEW_TAG)?.let { existing ->
            supportFragmentManager.beginTransaction().remove(existing).commitNow()
        }
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(R.id.main_container, OrderReviewFragment.newInstance(arguments), ORDER_REVIEW_TAG)
            .commit()
    }

    fun showOrderDetails(orderId: String) {
        val fromReview = isOrderReviewScreen
        selectedTab = MainTab.ORDERS
        isOrderReviewScreen = false
        isAvailabilityScreen = false
        isOrderDetailsScreen = true
        isRecordPaymentScreen = false
        isCustomerProfileScreen = false
        profileOpenedFromDetails = false
        detailsOpenedFromProfile = false
        detailsOpenedFromList = !fromReview
        isNewOrderScreen = false
        binding.bottomNavigation.visibility = android.view.View.GONE
        val transaction = supportFragmentManager.beginTransaction().setReorderingAllowed(true)
        if (fromReview) {
            transaction.replace(R.id.main_container, OrderDetailsFragment.newInstance(orderId), ORDER_DETAILS_TAG)
        } else {
            transaction.add(R.id.main_container, OrderDetailsFragment.newInstance(orderId), ORDER_DETAILS_TAG)
        }
        transaction.commit()
    }

    fun showRecordPayment(orderId: String) {
        if (!isOrderDetailsScreen || isRecordPaymentScreen) return
        isRecordPaymentScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .add(R.id.main_container, RecordPaymentFragment.newInstance(orderId), RECORD_PAYMENT_TAG)
            .addToBackStack(RECORD_PAYMENT_TAG)
            .commit()
    }

    fun returnFromRecordPayment() {
        if (!isRecordPaymentScreen) return
        isRecordPaymentScreen = false
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.popBackStackImmediate(
            RECORD_PAYMENT_TAG,
            androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
    }

    fun returnFromOrderDetails() {
        if (!isOrderDetailsScreen) return
        if (detailsOpenedFromProfile) {
            supportFragmentManager.findFragmentByTag(CUSTOMER_PROFILE_ORDER_DETAILS_TAG)?.let { details ->
                supportFragmentManager.beginTransaction().remove(details).commit()
            }
            isOrderDetailsScreen = false
            detailsOpenedFromProfile = false
            isCustomerProfileScreen = true
            binding.bottomNavigation.visibility = android.view.View.GONE
            return
        }
        if (detailsOpenedFromList) {
            supportFragmentManager.findFragmentByTag(ORDER_DETAILS_TAG)?.let { details ->
                supportFragmentManager.beginTransaction().remove(details).commit()
            }
            isOrderDetailsScreen = false
            detailsOpenedFromList = false
            isNewOrderScreen = false
            binding.bottomNavigation.visibility = android.view.View.VISIBLE
        } else {
            showTab(MainTab.ORDERS)
        }
    }

    private fun renderSelectedTab() {
        val tabs = listOf(
            TabViews(MainTab.HOME, binding.navHome, binding.navHomeIcon, binding.navHomeLabel),
            TabViews(MainTab.ORDERS, binding.navOrders, binding.navOrdersIcon, binding.navOrdersLabel),
            TabViews(MainTab.CUSTOMERS, binding.navCustomers, binding.navCustomersIcon, binding.navCustomersLabel),
            TabViews(MainTab.CALENDAR, binding.navCalendar, binding.navCalendarIcon, binding.navCalendarLabel),
            TabViews(MainTab.MORE, binding.navMore, binding.navMoreIcon, binding.navMoreLabel)
        )
        tabs.forEach { tabViews ->
            val active = tabViews.tab == selectedTab
            tabViews.container.setBackgroundResource(
                if (active) R.drawable.bg_dashboard_nav_selected else android.R.color.transparent
            )
            val color = ContextCompat.getColor(
                this,
                if (active) R.color.splash_teal else R.color.welcome_secondary_text
            )
            tabViews.icon.setColorFilter(color)
            tabViews.label.setTextColor(color)
            tabViews.label.setTypeface(null, if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun fragmentFor(tab: MainTab) = when (tab) {
        MainTab.HOME -> HomeFragment()
        MainTab.ORDERS -> OrdersFragment()
        MainTab.CUSTOMERS -> CustomersFragment()
        MainTab.CALENDAR -> CalendarFragment()
        MainTab.MORE -> MoreFragment()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_SELECTED_TAB, selectedTab.name)
        outState.putBoolean(STATE_NEW_ORDER_SCREEN, isNewOrderScreen)
        outState.putBoolean(STATE_AVAILABILITY_SCREEN, isAvailabilityScreen)
        outState.putBoolean(STATE_ORDER_REVIEW_SCREEN, isOrderReviewScreen)
        outState.putBoolean(STATE_ORDER_DETAILS_SCREEN, isOrderDetailsScreen)
        outState.putBoolean(STATE_RECORD_PAYMENT_SCREEN, isRecordPaymentScreen)
        outState.putBoolean(STATE_ADD_CUSTOMER_SCREEN, isAddCustomerScreen)
        outState.putBoolean(STATE_CUSTOMER_PROFILE_SCREEN, isCustomerProfileScreen)
        outState.putBoolean(STATE_GARMENT_SELECTION_SCREEN, isGarmentSelectionScreen)
        outState.putBoolean(STATE_MEASUREMENT_ENTRY_SCREEN, isMeasurementEntryScreen)
        outState.putBoolean(STATE_PROFILE_FROM_DETAILS, profileOpenedFromDetails)
        outState.putBoolean(STATE_DETAILS_FROM_PROFILE, detailsOpenedFromProfile)
        outState.putBoolean(STATE_DETAILS_FROM_LIST, detailsOpenedFromList)
        super.onSaveInstanceState(outState)
    }

    private data class TabViews(
        val tab: MainTab,
        val container: android.view.View,
        val icon: ImageView,
        val label: TextView
    )

    private companion object {
        const val STATE_SELECTED_TAB = "selected_tab"
        const val STATE_NEW_ORDER_SCREEN = "new_order_screen"
        const val STATE_AVAILABILITY_SCREEN = "availability_screen"
        const val STATE_ORDER_REVIEW_SCREEN = "order_review_screen"
        const val STATE_ORDER_DETAILS_SCREEN = "order_details_screen"
        const val STATE_RECORD_PAYMENT_SCREEN = "record_payment_screen"
        const val STATE_ADD_CUSTOMER_SCREEN = "add_customer_screen"
        const val STATE_CUSTOMER_PROFILE_SCREEN = "customer_profile_screen"
        const val STATE_GARMENT_SELECTION_SCREEN = "garment_selection_screen"
        const val STATE_MEASUREMENT_ENTRY_SCREEN = "measurement_entry_screen"
        const val STATE_PROFILE_FROM_DETAILS = "customer_profile_from_details"
        const val STATE_DETAILS_FROM_PROFILE = "customer_details_from_profile"
        const val STATE_DETAILS_FROM_LIST = "order_details_from_list"
        const val NEW_ORDER_TAG = "NEW_ORDER"
        const val AVAILABILITY_TAG = "DELIVERY_AVAILABILITY"
        const val ORDER_REVIEW_TAG = "ORDER_REVIEW"
        const val ORDER_DETAILS_TAG = "ORDER_DETAILS"
        const val RECORD_PAYMENT_TAG = "RECORD_PAYMENT"
        const val ADD_CUSTOMER_TAG = "ADD_CUSTOMER"
        const val CUSTOMER_PROFILE_TAG = "CUSTOMER_PROFILE"
        const val CUSTOMER_PROFILE_ORDER_DETAILS_TAG = "CUSTOMER_PROFILE_ORDER_DETAILS"
        const val GARMENT_SELECTION_TAG = "GARMENT_SELECTION"
        const val MEASUREMENT_ENTRY_TAG = "MEASUREMENT_ENTRY"
    }
}
