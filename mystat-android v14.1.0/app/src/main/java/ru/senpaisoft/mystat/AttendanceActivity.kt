package ru.senpaisoft.mystat

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.AttendanceService
import ru.senpaisoft.mystat.model.AttendanceItem
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper
import ru.senpaisoft.mystat.viewmodel.AttendanceViewModel

/**
 * История посещений и оценок.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.AttendanceActivity
 * (+ `AttendanceActivity$loadAttendance$1`).
 */
class AttendanceActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var attendanceService: AttendanceService

    private lateinit var linearLayoutAttendance: LinearLayout
    private lateinit var progressBarAttendance: ProgressBar

    /** История посещений: переживает пересоздание Activity при повороте экрана. */
    private val viewModel: AttendanceViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_attendance)

        prefs = SharedPreferencesHelper(this)
        attendanceService = ApiClient.provideRetrofit(prefs).create(AttendanceService::class.java)

        linearLayoutAttendance = findViewById(R.id.linearLayoutAttendance)
        progressBarAttendance = findViewById(R.id.progressBarAttendance)

        if (viewModel.isLoaded) {
            renderAttendance(viewModel.items)
        } else {
            loadAttendance()
        }
    }

    private fun loadAttendance() {
        linearLayoutAttendance.removeAllViews()
        progressBarAttendance.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { attendanceService.getAttendance() }
                progressBarAttendance.visibility = View.GONE

                if (response.isSuccessful) {
                    // Свежие записи сверху.
                    val attendanceList = (response.body() ?: emptyList())
                        .sortedByDescending { it.date_visit }
                    viewModel.items = attendanceList
                    viewModel.isLoaded = true
                    renderAttendance(attendanceList)
                } else {
                    Toast.makeText(
                        this@AttendanceActivity,
                        "Ошибка загрузки посещаемости",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                progressBarAttendance.visibility = View.GONE
                Toast.makeText(this@AttendanceActivity, e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Рисует сохранённый список: так выглядит и первый показ, и поворот экрана. */
    private fun renderAttendance(items: List<AttendanceItem>) {
        linearLayoutAttendance.removeAllViews()

        if (items.isEmpty()) {
            addAttendanceItemView("Данные о посещаемости отсутствуют.", "", "", false, "")
            return
        }

        for (item in items) {
            addAttendanceItemView(
                item.date_visit ?: "—",
                item.spec_name ?: "Неизвестно",
                item.teacher_name ?: "—",
                item.status_was == 1,
                item.class_work_mark ?: "—"
            )
        }
    }

    private fun addAttendanceItemView(
        date: String,
        subject: String,
        teacher: String,
        wasPresent: Boolean,
        grade: String
    ) {
        val density = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12 * density
                setColor(ContextCompat.getColor(this@AttendanceActivity, R.color.surface_alt))
                setStroke(
                    (1 * density).toInt(),
                    ContextCompat.getColor(this@AttendanceActivity, R.color.border)
                )
            }
            setPadding(36, 32, 36, 32)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, (10 * density).toInt()) }
        }

        val statusText = if (wasPresent) "Был" else "Не был"

        container.addView(
            TextView(this).apply {
                text = "$statusText · $date"
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@AttendanceActivity, R.color.text_primary))
                setTypeface(null, Typeface.BOLD)
            }
        )

        if (subject.isNotEmpty()) {
            container.addView(detailView(subject, topMargin = 6))
        }
        if (teacher.isNotEmpty()) {
            container.addView(detailView(teacher, topMargin = 4))
        }
        container.addView(detailView("Оценка: $grade", topMargin = 4, accent = true))

        linearLayoutAttendance.addView(container)
    }

    private fun detailView(text: String, topMargin: Int, accent: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(
                ContextCompat.getColor(
                    this@AttendanceActivity,
                    if (accent) R.color.accent else R.color.text_secondary
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, (topMargin * resources.displayMetrics.density).toInt(), 0, 0)
            }
        }
}
