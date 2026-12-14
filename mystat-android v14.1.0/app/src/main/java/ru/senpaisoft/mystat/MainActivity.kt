package ru.senpaisoft.mystat

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.AuthService
import ru.senpaisoft.mystat.api.LoginRequest
import ru.senpaisoft.mystat.api.ScheduleService
import ru.senpaisoft.mystat.model.ScheduleItem
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper
import ru.senpaisoft.mystat.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Главный экран: расписание на выбранный день и боковое меню.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.MainActivity
 * (+ `MainActivity$loadSchedule$1`, `MainActivity$attemptReLogin$1`).
 * Повторный логин при 401 идёт через [ApiClient.provideRetrofitWithoutToken].
 */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var scheduleService: ScheduleService

    private lateinit var textViewGreeting: TextView
    private lateinit var textViewScheduleDate: TextView
    private lateinit var linearLayoutSchedule: LinearLayout
    private lateinit var progressBarMain: ProgressBar
    private lateinit var buttonYesterday: TextView
    private lateinit var buttonToday: TextView
    private lateinit var buttonTomorrow: TextView

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navigationView: NavigationView
    private lateinit var toolbar: MaterialToolbar

    /** Кэш расписания и выбранной даты: переживает пересоздание Activity при повороте. */
    private val viewModel: MainViewModel by viewModels()

    /**
     * Идёт ли запрос расписания. Флаг намеренно живёт в Activity, а не в ViewModel:
     * запрос привязан к lifecycleScope экземпляра, и после поворота экрана он уже оборван —
     * перенесённый в ViewModel флаг остался бы поднятым и блокировал новую загрузку.
     */
    private var isScheduleLoading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = SharedPreferencesHelper(this)
        scheduleService = ApiClient.provideRetrofit(prefs).create(ScheduleService::class.java)

        if (prefs.accessToken.isNullOrEmpty()) {
            navigateToLoginWithAutoFill()
            return
        }

        initNavigationDrawer()

        textViewGreeting = findViewById(R.id.textViewGreeting)
        textViewScheduleDate = findViewById(R.id.textViewScheduleDate)
        linearLayoutSchedule = findViewById(R.id.linearLayoutSchedule)
        progressBarMain = findViewById(R.id.progressBarMain)
        buttonYesterday = findViewById(R.id.buttonYesterday)
        buttonToday = findViewById(R.id.buttonToday)
        buttonTomorrow = findViewById(R.id.buttonTomorrow)

        textViewGreeting.text = "Привет, ${prefs.username ?: "Пользователь"}!"

        buttonYesterday.setOnClickListener { shiftSelectedDate(-1) }

        buttonToday.setOnClickListener { selectToday() }

        buttonTomorrow.setOnClickListener { shiftSelectedDate(1) }

        updateScheduleDateLabel()
        loadScheduleForDate()
    }

    private fun initNavigationDrawer() {
        drawerLayout = findViewById(R.id.drawer_layout)
        navigationView = findViewById(R.id.nav_view)
        toolbar = findViewById(R.id.topAppBar)

        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.ic_menu_white)

        navigationView.setNavigationItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_home -> Unit
                R.id.nav_attendance -> startActivity(Intent(this, AttendanceActivity::class.java))
                R.id.nav_exams -> startActivity(Intent(this, ExamsActivity::class.java))
                R.id.nav_reviews -> startActivity(Intent(this, ReviewsActivity::class.java))
                R.id.nav_profile -> startActivity(Intent(this, ProfileActivity::class.java))
                R.id.nav_homework -> startActivity(Intent(this, HomeworkActivity::class.java))
                R.id.nav_market -> startActivity(Intent(this, MarketActivity::class.java))
                R.id.nav_settings -> startActivity(Intent(this, SettingsActivity::class.java))
                R.id.nav_logout -> performLogout("Вы вышли из аккаунта")
            }
            drawerLayout.closeDrawer(GravityCompat.START)
            true
        }

        val headerView = navigationView.getHeaderView(0)
        headerView?.findViewById<TextView>(R.id.textViewEmail)?.text = prefs.username ?: "Гость"
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START)
                } else {
                    drawerLayout.openDrawer(GravityCompat.START)
                }
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::drawerLayout.isInitialized && drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START)
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun updateScheduleDateLabel() {
        val displayDate = getHumanReadableDate(formatDateKey(viewModel.currentDateMillis))
        textViewScheduleDate.text = "Расписание на $displayDate"
    }

    /** Выбранная дата в формате API (yyyy-MM-dd). */
    private fun formatDateKey(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(millis))

    /** Сдвигает выбранную дату на сутки вперёд или назад. */
    private fun shiftSelectedDate(days: Int) {
        val calendar = Calendar.getInstance().apply { timeInMillis = viewModel.currentDateMillis }
        calendar.add(Calendar.DAY_OF_MONTH, days)
        viewModel.currentDateMillis = calendar.timeInMillis
        updateScheduleDateLabel()
        loadScheduleForDate()
    }

    private fun selectToday() {
        viewModel.currentDateMillis = System.currentTimeMillis()
        updateScheduleDateLabel()
        loadScheduleForDate()
    }

    private fun getHumanReadableDate(dateStr: String): String {
        return try {
            val inputFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val date = inputFormat.parse(dateStr) ?: return dateStr
            val calendarDate = Calendar.getInstance().apply { time = date }
            val today = Calendar.getInstance()
            val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -1) }
            val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }

            when {
                isSameDay(calendarDate, today) -> "сегодня"
                isSameDay(calendarDate, yesterday) -> "вчера"
                isSameDay(calendarDate, tomorrow) -> "завтра"
                else -> dateStr
            }
        } catch (e: Exception) {
            dateStr
        }
    }

    private fun isSameDay(cal1: Calendar, cal2: Calendar): Boolean {
        return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
                cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
    }

    /**
     * Показывает расписание на выбранную дату. Если эта дата уже загружена, данные берутся
     * из ViewModel без обращения к API (поворот экрана), иначе выполняется запрос.
     */
    private fun loadScheduleForDate() {
        val targetDate = formatDateKey(viewModel.currentDateMillis)
        if (viewModel.isLoaded && viewModel.loadedDateKey == targetDate) {
            renderSchedule(viewModel.scheduleItems)
            return
        }

        // Дата сменилась: сохранённое расписание к ней не относится, кэш сбрасывается.
        viewModel.invalidate()
        loadSchedule(targetDate)
    }

    private fun loadSchedule(date: String) {
        if (isScheduleLoading) return

        isScheduleLoading = true
        linearLayoutSchedule.removeAllViews()
        progressBarMain.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    scheduleService.getScheduleByDate(date)
                }

                isScheduleLoading = false
                progressBarMain.visibility = View.GONE

                when {
                    response.isSuccessful -> {
                        val schedule = response.body() ?: emptyList()
                        viewModel.scheduleItems = schedule
                        viewModel.loadedDateKey = date
                        viewModel.isLoaded = true
                        renderSchedule(schedule)
                    }
                    response.code() == 401 -> {
                        attemptReLogin()
                    }
                    response.code() == 500 -> {
                        Toast.makeText(this@MainActivity, "Сервер недоступен", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        Toast.makeText(
                            this@MainActivity,
                            "Ошибка сервера: ${response.code()}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (e: Exception) {
                isScheduleLoading = false
                progressBarMain.visibility = View.GONE
                Toast.makeText(this@MainActivity, "Ошибка сети: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Рисует расписание из уже полученного списка (в том числе после поворота экрана). */
    private fun renderSchedule(schedule: List<ScheduleItem>) {
        linearLayoutSchedule.removeAllViews()

        if (schedule.isEmpty()) {
            addScheduleItemView(
                subject = "На этот день занятий нет.",
                start = "",
                end = "",
                teacher = "",
                room = "",
                lessonNum = ""
            )
            return
        }

        schedule.forEach { item ->
            addScheduleItemView(
                subject = item.subject_name ?: "Предмет неизвестен",
                start = item.started_at ?: "--:--",
                end = item.finished_at ?: "--:--",
                teacher = item.teacher_name ?: "",
                room = item.room_name ?: "",
                lessonNum = item.lesson?.toString() ?: "?"
            )
        }
    }

    private fun addScheduleItemView(
        subject: String,
        start: String,
        end: String,
        teacher: String,
        room: String,
        lessonNum: String
    ) {
        val density = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12 * density
                setColor(ContextCompat.getColor(this@MainActivity, R.color.surface_alt))
                setStroke(
                    (1 * density).toInt(),
                    ContextCompat.getColor(this@MainActivity, R.color.border)
                )
            }
            setPadding(40, 36, 40, 36)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, (10 * density).toInt()) }
        }

        val isEmptyState = subject == "На этот день занятий нет."

        val titleView = TextView(this).apply {
            text = if (!isEmptyState && lessonNum.isNotEmpty()) "$lessonNum. $subject" else subject
            textSize = 15f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setTypeface(null, Typeface.BOLD)
        }
        container.addView(titleView)

        if (start.isNotEmpty() && end.isNotEmpty()) {
            container.addView(
                detailView("$start – $end", topMargin = 6)
            )
        }

        if (teacher.isNotEmpty()) {
            container.addView(detailView(teacher, topMargin = 4))
        }

        if (room.isNotEmpty()) {
            container.addView(detailView(room, topMargin = 4))
        }

        linearLayoutSchedule.addView(container)
    }

    private fun detailView(text: String, topMargin: Int): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, (topMargin * resources.displayMetrics.density).toInt(), 0, 0) }
    }

    /**
     * Сессия истекла: пробуем войти сохранёнными данными через клиент без токена,
     * при неудаче — принудительный выход на форму логина.
     */
    private fun attemptReLogin() {
        val savedUsername = prefs.username
        val savedPassword = prefs.password

        if (!savedUsername.isNullOrEmpty() && !savedPassword.isNullOrEmpty()) {
            Toast.makeText(this, "Автоматический вход...", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                try {
                    val authService =
                        ApiClient.provideRetrofitWithoutToken().create(AuthService::class.java)
                    val response = withContext(Dispatchers.IO) {
                        authService.login(
                            LoginRequest(username = savedUsername, password = savedPassword)
                        )
                    }

                    if (!response.isSuccessful) {
                        forceLogout("Неверные сохраненные данные")
                    } else {
                        val token = response.body()?.access_token
                        if (!token.isNullOrEmpty()) {
                            prefs.accessToken = token
                            Toast.makeText(
                                this@MainActivity,
                                "Сессия восстановлена",
                                Toast.LENGTH_SHORT
                            ).show()
                            loadScheduleForDate()
                        } else {
                            forceLogout("Не удалось обновить сессию")
                        }
                    }
                } catch (e: Exception) {
                    forceLogout("Ошибка сети: ${e.message}")
                }
            }
        } else {
            forceLogout("Нет сохраненных данных для входа")
        }
    }

    private fun performLogout(message: String) {
        val savedUsername = prefs.username
        val savedPassword = prefs.password
        prefs.clear()
        if (!savedUsername.isNullOrEmpty()) {
            prefs.username = savedUsername
        }
        if (!savedPassword.isNullOrEmpty()) {
            prefs.password = savedPassword
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        navigateToLoginWithMessage(message)
    }

    private fun forceLogout(message: String) {
        val savedUsername = prefs.username
        val savedPassword = prefs.password
        prefs.clear()
        if (!savedUsername.isNullOrEmpty()) {
            prefs.username = savedUsername
        }
        if (!savedPassword.isNullOrEmpty()) {
            prefs.password = savedPassword
        }
        navigateToLoginWithMessage("$message. Войдите снова.")
    }

    private fun navigateToLoginWithMessage(message: String) {
        val intent = Intent(this, LoginActivity::class.java)
        intent.putExtra(LoginActivity.EXTRA_AUTO_FILL, true)
        intent.putExtra(LoginActivity.EXTRA_AUTO_LOGIN, true)
        intent.putExtra(LoginActivity.EXTRA_SHOW_MESSAGE, message)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private fun navigateToLoginWithAutoFill() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.putExtra(LoginActivity.EXTRA_AUTO_FILL, true)
        intent.putExtra(LoginActivity.EXTRA_AUTO_LOGIN, true)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
