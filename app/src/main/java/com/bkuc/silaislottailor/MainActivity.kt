package com.bkuc.silaislottailor

import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bkuc.silaislottailor.databinding.ActivityMainBinding
import com.bkuc.silaislottailor.ui.main.CalendarFragment
import com.bkuc.silaislottailor.ui.main.CustomersFragment
import com.bkuc.silaislottailor.ui.main.HomeFragment
import com.bkuc.silaislottailor.ui.main.MainTab
import com.bkuc.silaislottailor.ui.main.MoreFragment
import com.bkuc.silaislottailor.ui.main.OrdersFragment

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var selectedTab = MainTab.HOME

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

        binding.navHome.setOnClickListener { showTab(MainTab.HOME) }
        binding.navOrders.setOnClickListener { showTab(MainTab.ORDERS) }
        binding.navCustomers.setOnClickListener { showTab(MainTab.CUSTOMERS) }
        binding.navCalendar.setOnClickListener { showTab(MainTab.CALENDAR) }
        binding.navMore.setOnClickListener { showTab(MainTab.MORE) }

        renderSelectedTab()
        if (savedInstanceState == null) showTab(MainTab.HOME)
    }

    fun showTab(tab: MainTab) {
        selectedTab = tab
        renderSelectedTab()
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.main_container, fragmentFor(tab), tab.name)
            .commit()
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
    }
}
