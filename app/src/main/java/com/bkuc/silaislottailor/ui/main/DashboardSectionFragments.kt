package com.bkuc.silaislottailor.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.bkuc.silaislottailor.R
import com.bkuc.silaislottailor.databinding.FragmentDashboardSectionBinding

enum class MainTab {
    HOME,
    ORDERS,
    CUSTOMERS,
    CALENDAR,
    MORE
}

abstract class DashboardSectionFragment : Fragment() {
    protected abstract val titleResource: Int
    protected abstract val subtitleResource: Int
    protected abstract val emptyTitleResource: Int
    protected abstract val emptyBodyResource: Int
    protected abstract val iconResource: Int

    private var _binding: FragmentDashboardSectionBinding? = null
    private val binding get() = checkNotNull(_binding)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDashboardSectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.sectionTitle.setText(titleResource)
        binding.sectionSubtitle.setText(subtitleResource)
        binding.emptyTitle.setText(emptyTitleResource)
        binding.emptyBody.setText(emptyBodyResource)
        binding.sectionIcon.setImageResource(iconResource)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}

class CustomersFragment : DashboardSectionFragment() {
    override val titleResource = R.string.dashboard_customers_title
    override val subtitleResource = R.string.dashboard_customers_subtitle
    override val emptyTitleResource = R.string.dashboard_customers_empty_title
    override val emptyBodyResource = R.string.dashboard_customers_empty_body
    override val iconResource = R.drawable.ic_dashboard_customers
}

class CalendarFragment : DashboardSectionFragment() {
    override val titleResource = R.string.dashboard_calendar_title
    override val subtitleResource = R.string.dashboard_calendar_subtitle
    override val emptyTitleResource = R.string.dashboard_calendar_empty_title
    override val emptyBodyResource = R.string.dashboard_calendar_empty_body
    override val iconResource = R.drawable.ic_dashboard_calendar
}

class MoreFragment : DashboardSectionFragment() {
    override val titleResource = R.string.dashboard_more_title
    override val subtitleResource = R.string.dashboard_more_subtitle
    override val emptyTitleResource = R.string.dashboard_more_empty_title
    override val emptyBodyResource = R.string.dashboard_more_empty_body
    override val iconResource = R.drawable.ic_dashboard_more
}
