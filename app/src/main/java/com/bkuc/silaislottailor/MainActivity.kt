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
import com.bkuc.silaislottailor.ui.main.CustomersFragment
import com.bkuc.silaislottailor.ui.main.DeliveryAvailabilityFragment
import com.bkuc.silaislottailor.ui.main.HomeFragment
import com.bkuc.silaislottailor.ui.main.MainTab
import com.bkuc.silaislottailor.ui.main.MoreFragment
import com.bkuc.silaislottailor.ui.main.NewOrderFragment
import com.bkuc.silaislottailor.ui.main.OrdersFragment

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var selectedTab = MainTab.HOME
    private var isNewOrderScreen = false
    private var isAvailabilityScreen = false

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

        binding.navHome.setOnClickListener { showTab(MainTab.HOME) }
        binding.navOrders.setOnClickListener { showTab(MainTab.ORDERS) }
        binding.navCustomers.setOnClickListener { showTab(MainTab.CUSTOMERS) }
        binding.navCalendar.setOnClickListener { showTab(MainTab.CALENDAR) }
        binding.navMore.setOnClickListener { showTab(MainTab.MORE) }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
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

        binding.bottomNavigation.visibility = if (isNewOrderScreen) android.view.View.GONE else android.view.View.VISIBLE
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
        binding.bottomNavigation.visibility = android.view.View.VISIBLE
        renderSelectedTab()
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.main_container, OrdersFragment.forCustomer(customerName), MainTab.ORDERS.name)
            .commit()
    }

    fun showNewOrder() {
        selectedTab = MainTab.ORDERS
        isNewOrderScreen = true
        isAvailabilityScreen = false
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.main_container, NewOrderFragment(), NEW_ORDER_TAG)
            .commit()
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
        if (!isAvailabilityScreen) return
        isAvailabilityScreen = false
        isNewOrderScreen = true
        binding.bottomNavigation.visibility = android.view.View.GONE
        supportFragmentManager.popBackStack()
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
        const val NEW_ORDER_TAG = "NEW_ORDER"
        const val AVAILABILITY_TAG = "DELIVERY_AVAILABILITY"
    }
}
