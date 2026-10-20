package com.loxy.calendar

import android.Manifest
import android.app.AlertDialog
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.CalendarContract
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class LoxyCalendarActivity : AppCompatActivity() {

    private lateinit var vibrator: Vibrator
    private lateinit var textMonthTitle: TextView
    private lateinit var textTodaySubtitle: TextView
    private lateinit var gridCalendar: GridLayout
    private lateinit var textEventsHeader: TextView
    private lateinit var textEventsCount: TextView
    private lateinit var layoutNoEvents: LinearLayout
    private lateinit var layoutEventsList: LinearLayout

    private val displayedCalendar: Calendar = Calendar.getInstance(Locale("tr", "TR"))
    private val selectedCalendar: Calendar = Calendar.getInstance(Locale("tr", "TR"))
    private val todayCalendar: Calendar = Calendar.getInstance(Locale("tr", "TR"))

    private val turkishMonthFormat = SimpleDateFormat("MMMM yyyy", Locale("tr", "TR"))
    private val turkishDateFormat = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("tr", "TR"))
    private val timeFormat = SimpleDateFormat("HH:mm", Locale("tr", "TR"))

    private val daysWithEvents = mutableSetOf<Int>()

    companion object {
        private const val REQ_CALENDAR_PERMS = 101
    }

    data class CalendarEvent(
        val id: Long,
        val title: String,
        val description: String?,
        val location: String?,
        val dtStart: Long,
        val dtEnd: Long,
        val allDay: Boolean,
        val color: Int
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_loxy_calendar)

        vibrator = getSystemService(Vibrator::class.java)

        textMonthTitle = findViewById(R.id.text_month_title)
        textTodaySubtitle = findViewById(R.id.text_today_subtitle)
        gridCalendar = findViewById(R.id.grid_calendar)
        textEventsHeader = findViewById(R.id.text_events_header)
        textEventsCount = findViewById(R.id.text_events_count)
        layoutNoEvents = findViewById(R.id.layout_no_events)
        layoutEventsList = findViewById(R.id.layout_events_list)

        findViewById<View>(R.id.btn_prev_month).setOnClickListener {
            hapticTick()
            displayedCalendar.add(Calendar.MONTH, -1)
            refreshAll()
        }

        findViewById<View>(R.id.btn_next_month).setOnClickListener {
            hapticTick()
            displayedCalendar.add(Calendar.MONTH, 1)
            refreshAll()
        }

        findViewById<View>(R.id.btn_today).setOnClickListener {
            hapticClick()
            val now = Calendar.getInstance(Locale("tr", "TR"))
            displayedCalendar.timeInMillis = now.timeInMillis
            selectedCalendar.timeInMillis = now.timeInMillis
            refreshAll()
        }

        findViewById<View>(R.id.btn_add_event).setOnClickListener {
            hapticClick()
            showAddEventDialog()
        }

        checkAndRequestPermissions()
    }

    override fun onResume() {
        super.onResume()
        if (hasCalendarPermissions()) {
            refreshAll()
        }
    }

    private fun checkAndRequestPermissions() {
        if (!hasCalendarPermissions()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
                REQ_CALENDAR_PERMS
            )
        } else {
            refreshAll()
        }
    }

    private fun hasCalendarPermissions(): Boolean {
        val read = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val write = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        return read && write
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CALENDAR_PERMS) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                refreshAll()
            } else {
                Toast.makeText(this, getString(R.string.permission_rationale), Toast.LENGTH_LONG).show()
                refreshCalendarGrid()
            }
        }
    }

    private fun refreshAll() {
        textMonthTitle.text = capitalize(turkishMonthFormat.format(displayedCalendar.time))
        textTodaySubtitle.text = capitalize(turkishDateFormat.format(selectedCalendar.time))

        loadEventsForMonth()
        refreshCalendarGrid()
        loadEventsForSelectedDay()
    }

    private fun capitalize(str: String): String {
        return str.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("tr", "TR")) else it.toString() }
    }

    private fun refreshCalendarGrid() {
        gridCalendar.removeAllViews()

        val cal = displayedCalendar.clone() as Calendar
        cal.set(Calendar.DAY_OF_MONTH, 1)

        // Day of week: Calendar.SUNDAY = 1, MONDAY = 2, ..., SATURDAY = 7
        // Turkish week starts on Monday (0)
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val offset = if (dow == Calendar.SUNDAY) 6 else dow - 2

        val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        // Empty cells before the 1st day of the month
        for (i in 0 until offset) {
            val emptyView = View(this)
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(46)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED)
            }
            gridCalendar.addView(emptyView, params)
        }

        val isCurrentDisplayedMonth = displayedCalendar.get(Calendar.YEAR) == todayCalendar.get(Calendar.YEAR) &&
                displayedCalendar.get(Calendar.MONTH) == todayCalendar.get(Calendar.MONTH)

        val isSelectedMonth = displayedCalendar.get(Calendar.YEAR) == selectedCalendar.get(Calendar.YEAR) &&
                displayedCalendar.get(Calendar.MONTH) == selectedCalendar.get(Calendar.MONTH)

        for (day in 1..maxDays) {
            val isToday = isCurrentDisplayedMonth && (day == todayCalendar.get(Calendar.DAY_OF_MONTH))
            val isSelected = isSelectedMonth && (day == selectedCalendar.get(Calendar.DAY_OF_MONTH))
            val hasEvent = daysWithEvents.contains(day)

            val cellLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(4), dp(2), dp(4))

                if (isSelected) {
                    setBackgroundResource(R.drawable.bg_day_selected)
                } else if (isToday) {
                    setBackgroundResource(R.drawable.bg_day_today)
                } else {
                    setBackgroundColor(Color.TRANSPARENT)
                }

                setOnClickListener {
                    hapticClick()
                    selectedCalendar.set(Calendar.YEAR, displayedCalendar.get(Calendar.YEAR))
                    selectedCalendar.set(Calendar.MONTH, displayedCalendar.get(Calendar.MONTH))
                    selectedCalendar.set(Calendar.DAY_OF_MONTH, day)
                    refreshAll()
                }
            }

            val dayText = TextView(this).apply {
                text = day.toString()
                textSize = 14f
                gravity = Gravity.CENTER

                when {
                    isSelected -> {
                        setTextColor(Color.BLACK)
                        setTypeface(null, Typeface.BOLD)
                    }
                    isToday -> {
                        setTextColor(getColor(R.color.cal_accent))
                        setTypeface(null, Typeface.BOLD)
                    }
                    else -> {
                        setTextColor(getColor(R.color.cal_text_primary))
                        setTypeface(null, Typeface.NORMAL)
                    }
                }
            }
            cellLayout.addView(dayText)

            // Event indicator dot
            val dot = View(this).apply {
                val size = dp(4)
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    topMargin = dp(2)
                }
                setBackgroundColor(if (isSelected) Color.BLACK else getColor(R.color.cal_accent))
                visibility = if (hasEvent) View.VISIBLE else View.INVISIBLE
            }
            cellLayout.addView(dot)

            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(46)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED)
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            gridCalendar.addView(cellLayout, params)
        }
    }

    private fun loadEventsForMonth() {
        daysWithEvents.clear()
        if (!hasCalendarPermissions()) return

        val start = displayedCalendar.clone() as Calendar
        start.set(Calendar.DAY_OF_MONTH, 1)
        start.set(Calendar.HOUR_OF_DAY, 0)
        start.set(Calendar.MINUTE, 0)
        start.set(Calendar.SECOND, 0)
        start.set(Calendar.MILLISECOND, 0)

        val end = displayedCalendar.clone() as Calendar
        end.set(Calendar.DAY_OF_MONTH, end.getActualMaximum(Calendar.DAY_OF_MONTH))
        end.set(Calendar.HOUR_OF_DAY, 23)
        end.set(Calendar.MINUTE, 59)
        end.set(Calendar.SECOND, 59)
        end.set(Calendar.MILLISECOND, 999)

        val projection = arrayOf(CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND)
        val selection = "${CalendarContract.Events.DTSTART} <= ? AND (${CalendarContract.Events.DTEND} >= ? OR ${CalendarContract.Events.DTEND} IS NULL)"
        val selectionArgs = arrayOf(end.timeInMillis.toString(), start.timeInMillis.toString())

        try {
            contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val dtStartIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                val tempCal = Calendar.getInstance(Locale("tr", "TR"))
                while (cursor.moveToNext()) {
                    val dtStart = cursor.getLong(dtStartIdx)
                    tempCal.timeInMillis = dtStart
                    if (tempCal.get(Calendar.YEAR) == displayedCalendar.get(Calendar.YEAR) &&
                        tempCal.get(Calendar.MONTH) == displayedCalendar.get(Calendar.MONTH)
                    ) {
                        daysWithEvents.add(tempCal.get(Calendar.DAY_OF_MONTH))
                    }
                }
            }
        } catch (e: Exception) {
            // Provider query fallback
        }
    }

    private fun loadEventsForSelectedDay() {
        layoutEventsList.removeAllViews()

        if (!hasCalendarPermissions()) {
            layoutNoEvents.visibility = View.VISIBLE
            layoutEventsList.visibility = View.GONE
            textEventsCount.text = ""
            return
        }

        val start = selectedCalendar.clone() as Calendar
        start.set(Calendar.HOUR_OF_DAY, 0)
        start.set(Calendar.MINUTE, 0)
        start.set(Calendar.SECOND, 0)
        start.set(Calendar.MILLISECOND, 0)

        val end = selectedCalendar.clone() as Calendar
        end.set(Calendar.HOUR_OF_DAY, 23)
        end.set(Calendar.MINUTE, 59)
        end.set(Calendar.SECOND, 59)
        end.set(Calendar.MILLISECOND, 999)

        val events = mutableListOf<CalendarEvent>()

        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.EVENT_COLOR
        )

        val selection = "${CalendarContract.Events.DTSTART} <= ? AND (${CalendarContract.Events.DTEND} >= ? OR ${CalendarContract.Events.DTEND} IS NULL)"
        val selectionArgs = arrayOf(end.timeInMillis.toString(), start.timeInMillis.toString())

        try {
            contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val titleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val descIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.DESCRIPTION)
                val locIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.EVENT_LOCATION)
                val startIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                val endIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTEND)
                val allDayIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.ALL_DAY)
                val colorIdx = cursor.getColumnIndexOrThrow(CalendarContract.Events.EVENT_COLOR)

                while (cursor.moveToNext()) {
                    events.add(
                        CalendarEvent(
                            id = cursor.getLong(idIdx),
                            title = cursor.getString(titleIdx) ?: "(İsimsiz Etkinlik)",
                            description = cursor.getString(descIdx),
                            location = cursor.getString(locIdx),
                            dtStart = cursor.getLong(startIdx),
                            dtEnd = cursor.getLong(endIdx),
                            allDay = cursor.getInt(allDayIdx) == 1,
                            color = cursor.getInt(colorIdx)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // Error handling
        }

        if (events.isEmpty()) {
            layoutNoEvents.visibility = View.VISIBLE
            layoutEventsList.visibility = View.GONE
            textEventsCount.text = "(0)"
        } else {
            layoutNoEvents.visibility = View.GONE
            layoutEventsList.visibility = View.VISIBLE
            textEventsCount.text = "(${events.size})"

            for (event in events) {
                layoutEventsList.addView(buildEventCard(event))
            }
        }
    }

    private fun buildEventCard(event: CalendarEvent): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(R.drawable.bg_event_card)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        // Color indicator strip
        val strip = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(4), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                marginEnd = dp(12)
            }
            setBackgroundColor(if (event.color != 0) event.color else getColor(R.color.cal_accent))
        }
        card.addView(strip)

        // Content
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(this).apply {
            text = event.title
            setTextColor(getColor(R.color.cal_text_primary))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }
        content.addView(title)

        val timeStr = if (event.allDay) {
            getString(R.string.all_day)
        } else {
            "${timeFormat.format(event.dtStart)} - ${timeFormat.format(event.dtEnd)}"
        }
        val timeView = TextView(this).apply {
            text = "🕒 $timeStr"
            setTextColor(getColor(R.color.cal_accent))
            textSize = 13f
            setPadding(0, dp(3), 0, dp(2))
        }
        content.addView(timeView)

        if (!event.location.isNullOrBlank()) {
            val locView = TextView(this).apply {
                text = "📍 ${event.location}"
                setTextColor(getColor(R.color.cal_text_secondary))
                textSize = 12f
            }
            content.addView(locView)
        }

        if (!event.description.isNullOrBlank()) {
            val descView = TextView(this).apply {
                text = event.description
                setTextColor(getColor(R.color.cal_text_secondary))
                textSize = 12f
                alpha = 0.8f
            }
            content.addView(descView)
        }

        card.addView(content)

        // Delete button
        val btnDelete = TextView(this).apply {
            text = "🗑"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                hapticClick()
                confirmDeleteEvent(event)
            }
        }
        card.addView(btnDelete)

        return card
    }

    private fun confirmDeleteEvent(event: CalendarEvent) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete))
            .setMessage("\"${event.title}\" silinsin mi?")
            .setPositiveButton(getString(R.string.delete)) { _, _ ->
                val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id)
                try {
                    contentResolver.delete(uri, null, null)
                    Toast.makeText(this, getString(R.string.event_deleted), Toast.LENGTH_SHORT).show()
                    refreshAll()
                } catch (e: Exception) {
                    Toast.makeText(this, e.message, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun showAddEventDialog() {
        if (!hasCalendarPermissions()) {
            checkAndRequestPermissions()
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }

        val inputTitle = EditText(this).apply {
            hint = getString(R.string.event_title_hint)
            setTextColor(getColor(R.color.cal_text_primary))
            setHintTextColor(getColor(R.color.cal_text_secondary))
        }
        container.addView(inputTitle)

        val inputDesc = EditText(this).apply {
            hint = getString(R.string.event_desc_hint)
            setTextColor(getColor(R.color.cal_text_primary))
            setHintTextColor(getColor(R.color.cal_text_secondary))
        }
        container.addView(inputDesc)

        val inputLoc = EditText(this).apply {
            hint = getString(R.string.event_loc_hint)
            setTextColor(getColor(R.color.cal_text_primary))
            setHintTextColor(getColor(R.color.cal_text_secondary))
        }
        container.addView(inputLoc)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.new_event_title))
            .setView(container)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                val title = inputTitle.text.toString().trim()
                if (title.isEmpty()) {
                    Toast.makeText(this, getString(R.string.fill_title), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val desc = inputDesc.text.toString().trim()
                val loc = inputLoc.text.toString().trim()

                insertEventToCalendar(title, desc, loc)
            }
            .setNeutralButton("Sistem Düzenleyicisi") { _, _ ->
                // Launch system AOSP calendar intent as fallback
                val intent = Intent(Intent.ACTION_INSERT)
                    .setData(CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, selectedCalendar.timeInMillis)
                startActivity(intent)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun insertEventToCalendar(title: String, desc: String, loc: String) {
        val calId = getOrCreateCalendarId()

        val start = selectedCalendar.clone() as Calendar
        start.set(Calendar.HOUR_OF_DAY, 10)
        start.set(Calendar.MINUTE, 0)
        start.set(Calendar.SECOND, 0)

        val end = selectedCalendar.clone() as Calendar
        end.set(Calendar.HOUR_OF_DAY, 11)
        end.set(Calendar.MINUTE, 0)
        end.set(Calendar.SECOND, 0)

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DESCRIPTION, desc)
            put(CalendarContract.Events.EVENT_LOCATION, loc)
            put(CalendarContract.Events.DTSTART, start.timeInMillis)
            put(CalendarContract.Events.DTEND, end.timeInMillis)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.EVENT_COLOR, 0xFF00E5FF.toInt())
        }

        try {
            contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            Toast.makeText(this, getString(R.string.event_saved), Toast.LENGTH_SHORT).show()
            refreshAll()
        } catch (e: Exception) {
            Toast.makeText(this, "Hata: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun getOrCreateCalendarId(): Long {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        try {
            contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    return cursor.getLong(0)
                }
            }
        } catch (e: Exception) {
            // Ignore
        }

        // Create Loxy local calendar sync adapter
        return try {
            val uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, "LoxyOS")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                .build()

            val values = ContentValues().apply {
                put(CalendarContract.Calendars.ACCOUNT_NAME, "LoxyOS")
                put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(CalendarContract.Calendars.NAME, "Loxy Takvim")
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "Loxy Takvim")
                put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF00E5FF.toInt())
                put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
                put(CalendarContract.Calendars.OWNER_ACCOUNT, "loxy@os.local")
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            }

            val inserted = contentResolver.insert(uri, values)
            inserted?.lastPathSegment?.toLongOrNull() ?: 1L
        } catch (e: Exception) {
            1L
        }
    }

    private fun hapticClick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        }
    }

    private fun hapticTick() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }

    private fun dp(v: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
