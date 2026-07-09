package com.example.funkerzzzgarbagroup

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.funkerzzzgarbagroup.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.kizitonwose.calendar.core.CalendarDay
import com.kizitonwose.calendar.core.DayPosition
import com.kizitonwose.calendar.core.daysOfWeek
import com.kizitonwose.calendar.view.CalendarView
import com.kizitonwose.calendar.view.MonthDayBinder
import com.kizitonwose.calendar.view.ViewContainer
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

object MaterialPickerHelper {

    /**
     * Shows a custom styled Date Picker Dialog using the Kizitonwose Calendar library.
     * Fully responsive, centered, with custom month navigation, highlighting, and confirm/cancel buttons.
     */
    fun showDatePicker(
        context: Context,
        title: String,
        initialDate: Calendar? = null,
        maxDateToday: Boolean = false,
        onDateSelected: (Calendar) -> Unit
    ) {
        val dialog = Dialog(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_custom_calendar, null)
        dialog.setContentView(view)

        // Title
        view.findViewById<TextView>(R.id.txtDialogTitle).text = title

        // Calendar views
        val calendarView = view.findViewById<CalendarView>(R.id.calendarView)
        val txtMonthYear = view.findViewById<TextView>(R.id.txtMonthYear)
        val layoutMonthYearClickable = view.findViewById<View>(R.id.layoutMonthYearClickable)
        val btnPrevMonth = view.findViewById<ImageButton>(R.id.btnPrevMonth)
        val btnNextMonth = view.findViewById<ImageButton>(R.id.btnNextMonth)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancel)
        val btnConfirm = view.findViewById<MaterialButton>(R.id.btnConfirm)

        // Set up currently selected date logic
        val initialLocalDate = initialDate?.let {
            LocalDate.of(
                it.get(Calendar.YEAR),
                it.get(Calendar.MONTH) + 1,
                it.get(Calendar.DAY_OF_MONTH)
            )
        } ?: LocalDate.now()

        var selectedLocalDate: LocalDate? = initialLocalDate

        // Define Day Binder
        class DayViewContainer(v: View) : ViewContainer(v) {
            val txtDay: TextView = v.findViewById(R.id.txtDay)
            val imgSelectedBg: View = v.findViewById(R.id.imgSelectedBg)
            val imgTodayBg: View = v.findViewById(R.id.imgTodayBg)
            lateinit var day: CalendarDay
        }

        calendarView.dayBinder = object : MonthDayBinder<DayViewContainer> {
            override fun create(view: View) = DayViewContainer(view)

            override fun bind(container: DayViewContainer, data: CalendarDay) {
                container.day = data
                val textView = container.txtDay
                val selectedBg = container.imgSelectedBg
                val todayBg = container.imgTodayBg

                textView.text = data.date.dayOfMonth.toString()

                if (data.position == DayPosition.MonthDate) {
                    val isFuture = maxDateToday && data.date.isAfter(LocalDate.now())
                    if (isFuture) {
                        textView.setTextColor(Color.parseColor("#40FFFFFF"))
                        container.view.isClickable = false
                        container.view.isFocusable = false
                        selectedBg.visibility = View.INVISIBLE
                        todayBg.visibility = View.INVISIBLE
                    } else {
                        container.view.isClickable = true
                        container.view.isFocusable = true

                        if (data.date == selectedLocalDate) {
                            textView.setTextColor(Color.WHITE)
                            selectedBg.visibility = View.VISIBLE
                            todayBg.visibility = View.INVISIBLE
                        } else if (data.date == LocalDate.now()) {
                            textView.setTextColor(Color.WHITE)
                            selectedBg.visibility = View.INVISIBLE
                            todayBg.visibility = View.VISIBLE
                        } else {
                            textView.setTextColor(Color.WHITE)
                            selectedBg.visibility = View.INVISIBLE
                            todayBg.visibility = View.INVISIBLE
                        }

                        container.view.setOnClickListener {
                            val oldSelected = selectedLocalDate
                            selectedLocalDate = data.date
                            oldSelected?.let { calendarView.notifyDateChanged(it) }
                            calendarView.notifyDateChanged(data.date)
                        }
                    }
                } else {
                    // Out-date (hide or disable clicks)
                    textView.setTextColor(Color.parseColor("#40FFFFFF"))
                    container.view.isClickable = false
                    container.view.isFocusable = false
                    selectedBg.visibility = View.INVISIBLE
                    todayBg.visibility = View.INVISIBLE
                }
            }
        }

        // Configure Month scrolling
        val currentMonth = YearMonth.now()
        val startMonth = currentMonth.minusMonths(1200) // 100 years back
        val endMonth = currentMonth.plusMonths(1200) // 100 years forward
        val daysOfWeek = daysOfWeek(firstDayOfWeek = java.time.DayOfWeek.MONDAY)

        calendarView.setup(startMonth, endMonth, daysOfWeek.first())
        calendarView.scrollToMonth(YearMonth.from(initialLocalDate))

        // Update title header on month scroll
        val formatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
        calendarView.monthScrollListener = { month ->
            txtMonthYear.text = month.yearMonth.format(formatter)
        }

        // Navigation clicks
        btnPrevMonth.setOnClickListener {
            calendarView.findFirstVisibleMonth()?.yearMonth?.minusMonths(1)?.let {
                calendarView.scrollToMonth(it)
            }
        }

        btnNextMonth.setOnClickListener {
            calendarView.findFirstVisibleMonth()?.yearMonth?.plusMonths(1)?.let {
                calendarView.scrollToMonth(it)
            }
        }

        // Quick Year Selector
        layoutMonthYearClickable.setOnClickListener {
            val visibleYear = calendarView.findFirstVisibleMonth()?.yearMonth?.year ?: LocalDate.now().year

            val yearDialog = Dialog(context)
            val yearView = LayoutInflater.from(context).inflate(R.layout.dialog_select_year, null)
            yearDialog.setContentView(yearView)

            val rvYears = yearView.findViewById<RecyclerView>(R.id.rvYears)
            val btnCancelYear = yearView.findViewById<MaterialButton>(R.id.btnCancelYear)

            val yearsList = (1920..2040).toList()

            val adapter = YearAdapter(yearsList, visibleYear) { selectedYear ->
                val firstVisibleMonth = calendarView.findFirstVisibleMonth()?.yearMonth ?: YearMonth.now()
                val targetYearMonth = YearMonth.of(selectedYear, firstVisibleMonth.monthValue)
                calendarView.scrollToMonth(targetYearMonth)
                yearDialog.dismiss()
            }

            rvYears.layoutManager = LinearLayoutManager(context)
            rvYears.adapter = adapter

            val targetPos = yearsList.indexOf(visibleYear)
            if (targetPos != -1) {
                rvYears.scrollToPosition(targetPos)
            }

            btnCancelYear.setOnClickListener {
                yearDialog.dismiss()
            }

            ResponsiveDialogHelper.configureDialog(yearDialog)
            yearDialog.show()
        }

        // Action Buttons clicks
        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnConfirm.setOnClickListener {
            selectedLocalDate?.let { localDate ->
                val selectedCal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, localDate.year)
                    set(Calendar.MONTH, localDate.monthValue - 1)
                    set(Calendar.DAY_OF_MONTH, localDate.dayOfMonth)
                }
                onDateSelected(selectedCal)
            }
            dialog.dismiss()
        }

        // Configure dialog to be responsive and scaled
        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    /**
     * Shows a custom styled Material Time Picker.
     */
    fun showTimePicker(
        fragmentManager: FragmentManager,
        title: String,
        initialHour: Int? = null,
        initialMinute: Int? = null,
        onTimeSelected: (Int, Int) -> Unit
    ) {
        val calendar = Calendar.getInstance()
        val hour = initialHour ?: calendar.get(Calendar.HOUR_OF_DAY)
        val minute = initialMinute ?: calendar.get(Calendar.MINUTE)

        val picker = MaterialTimePicker.Builder()
            .setTheme(R.style.ThemeOverlay_Garba_TimePicker)
            .setTimeFormat(TimeFormat.CLOCK_12H)
            .setHour(hour)
            .setMinute(minute)
            .setTitleText(title)
            .setInputMode(MaterialTimePicker.INPUT_MODE_CLOCK)
            .build()

        picker.addOnPositiveButtonClickListener {
            onTimeSelected(picker.hour, picker.minute)
        }
        picker.show(fragmentManager, "GarbaTimePicker")
    }

    private class YearAdapter(
        private val years: List<Int>,
        private val selectedYear: Int,
        private val onYearSelected: (Int) -> Unit
    ) : RecyclerView.Adapter<YearAdapter.YearViewHolder>() {

        class YearViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val cardBg: com.google.android.material.card.MaterialCardView = view.findViewById(R.id.cardYearBg)
            val txtYear: TextView = view.findViewById(R.id.txtYearValue)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): YearViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_year_row, parent, false)
            return YearViewHolder(view)
        }

        override fun onBindViewHolder(holder: YearViewHolder, position: Int) {
            val year = years[position]
            holder.txtYear.text = year.toString()

            if (year == selectedYear) {
                holder.cardBg.setCardBackgroundColor(Color.parseColor("#FF2A6D")) // neon pink
                holder.txtYear.setTextColor(Color.WHITE)
            } else {
                holder.cardBg.setCardBackgroundColor(Color.TRANSPARENT)
                holder.txtYear.setTextColor(Color.WHITE)
            }

            holder.itemView.setOnClickListener {
                onYearSelected(year)
            }
        }

        override fun getItemCount(): Int = years.size
    }
}
