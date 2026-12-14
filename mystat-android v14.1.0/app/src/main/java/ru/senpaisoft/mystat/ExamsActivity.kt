package ru.senpaisoft.mystat

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.ExamService
import ru.senpaisoft.mystat.model.StudentExam
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper
import ru.senpaisoft.mystat.viewmodel.ExamsViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Экзамены: сверху блок предстоящих, под ним — прошедшие с оценками.
 *
 * Данные приходят с двух разных эндпоинтов и грузятся параллельно. Каждый блок хранит
 * свои данные и свою ошибку, поэтому падение одного запроса не скрывает второй.
 * Разметка — `activity_exams.xml` и `item_*_exam.xml`, вьюхи через findViewById.
 */
class ExamsActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var examService: ExamService

    private lateinit var buttonBack: ImageButton
    private lateinit var containerFuture: LinearLayout
    private lateinit var containerPast: LinearLayout
    private lateinit var textViewFutureEmpty: TextView
    private lateinit var textViewPastEmpty: TextView

    /** Загруженные экзамены: переживают пересоздание Activity при повороте экрана. */
    private val viewModel: ExamsViewModel by viewModels()

    /**
     * Идёт ли загрузка этого экземпляра Activity. Флаг живёт здесь, а не в ViewModel:
     * запросы привязаны к lifecycleScope экземпляра и при повороте экрана обрываются,
     * поэтому перенесённый в ViewModel флаг остался бы поднятым и блокировал загрузку.
     */
    private var isLoading = false

    /** Разлогин показываем один раз, даже если 401 прилетел от обоих запросов. */
    private var isLoggingOut = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_exams)

        prefs = SharedPreferencesHelper(this)
        examService = ApiClient.provideRetrofit(prefs).create(ExamService::class.java)

        buttonBack = findViewById(R.id.buttonBack)
        containerFuture = findViewById(R.id.containerFuture)
        containerPast = findViewById(R.id.containerPast)
        textViewFutureEmpty = findViewById(R.id.textViewFutureEmpty)
        textViewPastEmpty = findViewById(R.id.textViewPastEmpty)

        buttonBack.setOnClickListener { finish() }

        if (viewModel.isLoaded) {
            renderFuture()
            renderPast()
        } else {
            loadExams()
        }
    }

    /** Запускает оба запроса параллельно; кнопка «Повторить» вызывает этот же метод. */
    private fun loadExams() {
        if (isLoading) return

        isLoading = true
        viewModel.reset()
        renderFuture()
        renderPast()

        loadFutureExams()
        loadPastExams()
    }

    private fun loadFutureExams() {
        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { examService.getFutureExams() }
                if (response.isSuccessful) {
                    // Ближайшие экзамены сверху.
                    viewModel.futureExams = (response.body() ?: emptyList())
                        .sortedBy { it.date ?: "" }
                    viewModel.futureError = null
                } else if (response.code() == 401) {
                    handleUnauthorized()
                    return@launch
                } else {
                    viewModel.futureError = "Ошибка сервера: ${response.code()}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                viewModel.futureError = "Ошибка сети: ${e.message}"
            }

            viewModel.isFutureFinished = true
            renderFuture()
            finishLoadingIfDone()
        }
    }

    private fun loadPastExams() {
        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { examService.getStudentExams() }
                if (response.isSuccessful) {
                    // Прошедший экзамен — тот, у которого есть дата: записи без даты и оценки
                    // (mark == 0) ещё не сданы. Свежие экзамены сверху.
                    viewModel.pastExams = (response.body() ?: emptyList())
                        .filter { !it.date.isNullOrEmpty() }
                        .sortedByDescending { it.date }
                    viewModel.pastError = null
                } else if (response.code() == 401) {
                    handleUnauthorized()
                    return@launch
                } else {
                    viewModel.pastError = "Ошибка сервера: ${response.code()}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                viewModel.pastError = "Ошибка сети: ${e.message}"
            }

            viewModel.isPastFinished = true
            renderPast()
            finishLoadingIfDone()
        }
    }

    private fun finishLoadingIfDone() {
        if (viewModel.isFutureFinished && viewModel.isPastFinished) {
            isLoading = false
        }
    }

    /** Блок «Будущие экзамены»: заглушка загрузки, ошибка, пустое состояние или карточки. */
    private fun renderFuture() {
        containerFuture.removeAllViews()
        textViewFutureEmpty.visibility = View.GONE

        if (!viewModel.isFutureFinished) {
            containerFuture.addView(
                layoutInflater.inflate(R.layout.item_loading, containerFuture, false)
            )
            return
        }

        val error = viewModel.futureError
        if (error != null) {
            containerFuture.addView(buildErrorBlock(error, containerFuture))
            return
        }

        if (viewModel.futureExams.isEmpty()) {
            textViewFutureEmpty.visibility = View.VISIBLE
            return
        }

        viewModel.futureExams.forEach { exam ->
            val item = layoutInflater.inflate(R.layout.item_future_exam, containerFuture, false)
            item.findViewById<TextView>(R.id.textViewSpec).text =
                exam.spec ?: "Экзамен без названия"
            // Дата показывается как есть, без дня недели.
            item.findViewById<TextView>(R.id.textViewDate).text =
                exam.date ?: "Дата не назначена"
            item.findViewById<TextView>(R.id.textViewSoonBadge).visibility =
                if (isSoon(exam.date)) View.VISIBLE else View.GONE
            containerFuture.addView(item)
        }
    }

    /** Блок «Прошедшие экзамены»: те же состояния, что и у блока предстоящих. */
    private fun renderPast() {
        containerPast.removeAllViews()
        textViewPastEmpty.visibility = View.GONE

        if (!viewModel.isPastFinished) {
            containerPast.addView(
                layoutInflater.inflate(R.layout.item_loading, containerPast, false)
            )
            return
        }

        val error = viewModel.pastError
        if (error != null) {
            containerPast.addView(buildErrorBlock(error, containerPast))
            return
        }

        if (viewModel.pastExams.isEmpty()) {
            textViewPastEmpty.visibility = View.VISIBLE
            return
        }

        viewModel.pastExams.forEach { exam ->
            containerPast.addView(buildPastExamCard(exam))
        }
    }

    private fun buildPastExamCard(exam: StudentExam): View {
        val item = layoutInflater.inflate(R.layout.item_past_exam, containerPast, false)

        item.findViewById<TextView>(R.id.textViewSpec).text =
            exam.spec ?: "Экзамен без названия"
        item.findViewById<TextView>(R.id.textViewTeacher).text =
            exam.teacher ?: "Преподаватель не указан"
        item.findViewById<TextView>(R.id.textViewDate).text = exam.date ?: "—"

        val markView = item.findViewById<TextView>(R.id.textViewMark)
        val mark = exam.mark
        if (mark != null && mark > 0) {
            markView.text = mark.toString()
            markView.setTextColor(ContextCompat.getColor(this, markColor(mark)))
        } else {
            // Оценки ещё нет — убираем и подпись, и число.
            item.findViewById<LinearLayout>(R.id.containerMark).visibility = View.GONE
        }

        val filePath = exam.file_path
        val buttonOpenFile = item.findViewById<Button>(R.id.buttonOpenFile)
        if (filePath.isNullOrEmpty()) {
            buttonOpenFile.visibility = View.GONE
        } else {
            buttonOpenFile.setOnClickListener { openFile(filePath) }
        }

        val comment = exam.comment_teach
        if (!comment.isNullOrEmpty()) {
            item.findViewById<View>(R.id.dividerComment).visibility = View.VISIBLE
            item.findViewById<TextView>(R.id.textViewComment).apply {
                visibility = View.VISIBLE
                text = "Комментарий:\n$comment"
            }
        }

        return item
    }

    /** Ошибка одного блока: сообщение и кнопка «Повторить», перезапрашивающая оба. */
    private fun buildErrorBlock(message: String, parent: LinearLayout): View {
        val block = layoutInflater.inflate(R.layout.item_exam_error, parent, false)
        block.findViewById<TextView>(R.id.textViewErrorMessage).text = message
        block.findViewById<Button>(R.id.buttonRetry).setOnClickListener { loadExams() }
        return block
    }

    /** Экзамен в пределах недели — бейдж «скоро». */
    private fun isSoon(date: String?): Boolean {
        if (date.isNullOrEmpty()) return false

        val examDate = try {
            SimpleDateFormat(DATE_PATTERN, Locale.getDefault()).parse(date)
        } catch (e: Exception) {
            null
        } ?: return false

        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val daysLeft = ((examDate.time - today.timeInMillis) / MILLIS_PER_DAY).toInt()
        return daysLeft in 0..SOON_DAYS
    }

    /** Цвет оценки: 5 — зелёный, 4 — синий, 3 — оранжевый, 2 — красный. */
    private fun markColor(mark: Int): Int = when (mark) {
        5 -> R.color.mark_excellent
        4 -> R.color.mark_good
        3 -> R.color.mark_satisfactory
        else -> R.color.danger
    }

    private fun openFile(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Не удалось открыть файл", Toast.LENGTH_SHORT).show()
        }
    }

    /** Сессия истекла: стандартный разлогин, как на остальных экранах. */
    private fun handleUnauthorized() {
        if (isLoggingOut) return
        isLoggingOut = true
        isLoading = false

        prefs.clear()
        Toast.makeText(this, "Сессия истекла. Войдите снова.", Toast.LENGTH_LONG).show()

        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private companion object {
        /** Формат даты, в котором журнал отдаёт экзамены. */
        const val DATE_PATTERN = "yyyy-MM-dd"

        /** До скольких дней включительно экзамен считается близким. */
        const val SOON_DAYS = 7

        const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
    }
}
