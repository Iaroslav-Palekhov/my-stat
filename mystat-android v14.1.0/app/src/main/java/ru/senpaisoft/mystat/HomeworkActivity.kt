package ru.senpaisoft.mystat

import android.app.ProgressDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.HomeworkService
import ru.senpaisoft.mystat.api.UserService
import ru.senpaisoft.mystat.model.HomeworkItem
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper
import ru.senpaisoft.mystat.viewmodel.HomeworkViewModel
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Домашние задания: список по статусу, детали, скачивание файлов задания и решения,
 * ручная отправка ответа (текст + файл) и правка уже отправленного решения.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.HomeworkActivity
 * (+ `HomeworkActivity$loadHomework$1`, `HomeworkActivity$loadUserInfoAndThenHomework$1`,
 * `HomeworkActivity$submitHomework$1`).
 *
 * Автоматическое решение через ИИ и распознавание текста с фото (ML Kit/OCR, Yandex AI)
 * в этой сборке отсутствуют: осталась только ручная загрузка и отправка файлов.
 */
class HomeworkActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var homeworkService: HomeworkService

    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var buttonBack: ImageButton
    private lateinit var textViewTitle: TextView
    private lateinit var spinnerStatus: Spinner
    private lateinit var textViewEmpty: TextView

    private val homeworkStatuses = listOf(
        "Проверенные" to 1,
        "Непроверенные" to 2,
        "Не сданные" to 3,
        "Просроченные" to 0
    )

    private val viewModel: HomeworkViewModel by viewModels()

    /**
     * Идёт ли запрос страницы журнала. Флаг — на экземпляре Activity: запрос живёт
     * в его lifecycleScope, и перенесённый в ViewModel флаг после поворота экрана
     * остался бы поднятым и блокировал новую загрузку.
     */
    private var isLoading = false

    private lateinit var adapter: HomeworkAdapter
    private lateinit var layoutManager: LinearLayoutManager

    private val PICK_FILE_REQUEST_CODE = 1001
    private var currentHomeworkId: Int = -1
    private var selectedFileUri: Uri? = null
    private var selectedFileName: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_homework)

        prefs = SharedPreferencesHelper(this)
        homeworkService = ApiClient.provideRetrofit(prefs).create(HomeworkService::class.java)

        if (prefs.accessToken.isNullOrEmpty()) {
            navigateToLogin()
            return
        }

        initViews()
        setupRecyclerView()
        setupSpinner()
        setupListeners()

        if (viewModel.isLoaded) {
            // Список уже загружен (поворот экрана): рисуем его без обращения к API.
            adapter.notifyDataSetChanged()
            if (viewModel.items.isEmpty()) {
                textViewEmpty.text = "Нет домашних заданий"
                textViewEmpty.visibility = View.VISIBLE
            }
        } else if (prefs.groupId != 0) {
            loadHomework(viewModel.currentPage, true)
        } else {
            loadUserInfoAndThenHomework()
        }
    }

    private fun initViews() {
        swipeRefreshLayout = findViewById(R.id.swipeRefreshLayout)
        recyclerView = findViewById(R.id.recyclerView)
        progressBar = findViewById(R.id.progressBar)
        buttonBack = findViewById(R.id.buttonBack)
        textViewTitle = findViewById(R.id.textViewTitle)
        spinnerStatus = findViewById(R.id.spinnerStatus)
        textViewEmpty = findViewById(R.id.textViewEmpty)

        textViewTitle.text = "Домашние задания"
    }

    private fun setupRecyclerView() {
        layoutManager = LinearLayoutManager(this)
        recyclerView.layoutManager = layoutManager

        // items из ViewModel: адаптер держит ту же ссылку, поэтому уже загруженные
        // страницы переживают пересоздание Activity.
        adapter = HomeworkAdapter(viewModel.items) { homework ->
            showHomeworkOptionsDialog(homework)
        }
        recyclerView.adapter = adapter

        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)

                val visibleItemCount = layoutManager.childCount
                val totalItemCount = layoutManager.itemCount
                val firstVisibleItemPosition = layoutManager.findFirstVisibleItemPosition()

                if (!isLoading && !viewModel.isLastPage &&
                    firstVisibleItemPosition + visibleItemCount >= totalItemCount &&
                    totalItemCount > 0
                ) {
                    loadHomework(viewModel.currentPage + 1, false)
                }
            }
        })
    }

    private fun setupSpinner() {
        val statusNames = homeworkStatuses.map { it.first }
        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, statusNames)
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerStatus.adapter = spinnerAdapter

        // Восстанавливаем позицию фильтра до подписки на listener: иначе Spinner считает
        // выбор программным и перезапрашивает данные после каждого поворота экрана.
        spinnerStatus.setSelection(statusPosition(viewModel.currentStatus))

        spinnerStatus.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val status = homeworkStatuses[position].second
                if (status == viewModel.currentStatus) return

                // Пользователь сменил фильтр: данные для нового статуса загружаются заново.
                viewModel.resetForStatus(status)
                adapter.notifyDataSetChanged()
                textViewEmpty.visibility = View.GONE
                loadHomework(1, true)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    /** Позиция фильтра в списке по коду статуса журнала. */
    private fun statusPosition(status: Int): Int =
        homeworkStatuses.indexOfFirst { it.second == status }.coerceAtLeast(0)

    private fun setupListeners() {
        buttonBack.setOnClickListener { finish() }
        swipeRefreshLayout.setOnRefreshListener { refreshHomework() }
    }

    private fun loadUserInfoAndThenHomework() {
        lifecycleScope.launch {
            try {
                val userService = ApiClient.provideRetrofit(prefs).create(UserService::class.java)
                val response = withContext(Dispatchers.IO) { userService.getUserInfo() }

                if (response.isSuccessful) {
                    response.body()?.let { prefs.saveUserInfo(it) }
                } else if (response.code() == 401) {
                    handleUnauthorized()
                    return@launch
                }
                loadHomework(viewModel.currentPage, true)
            } catch (e: Exception) {
                loadHomework(viewModel.currentPage, true)
            }
        }
    }

    private fun loadHomework(page: Int, isFirstLoad: Boolean) {
        if (isLoading) return

        isLoading = true

        if (isFirstLoad) {
            progressBar.visibility = View.VISIBLE
            textViewEmpty.visibility = View.GONE
        } else {
            adapter.showLoading()
        }

        val groupId = if (prefs.groupId > 0) prefs.groupId else 12

        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    homeworkService.getHomeworkList(
                        page = page,
                        status = viewModel.currentStatus,
                        groupId = groupId
                    )
                }
                handleHomeworkResponse(response, page, isFirstLoad)
            } catch (e: Exception) {
                handleError(e, isFirstLoad)
            }
        }
    }

    private fun handleHomeworkResponse(
        response: retrofit2.Response<List<HomeworkItem>>,
        page: Int,
        isFirstLoad: Boolean
    ) {
        isLoading = false
        swipeRefreshLayout.isRefreshing = false

        if (isFirstLoad) {
            progressBar.visibility = View.GONE
        } else {
            adapter.hideLoading()
        }

        if (response.isSuccessful) {
            val newItems = response.body() ?: emptyList()
            viewModel.isLoaded = true

            if (page == 1) {
                viewModel.items.clear()
            }

            if (newItems.isNotEmpty()) {
                viewModel.items.addAll(newItems)
                adapter.notifyDataSetChanged()
                viewModel.currentPage = page
                viewModel.isLastPage = newItems.size < PAGE_SIZE
                textViewEmpty.visibility = View.GONE
                return
            }

            viewModel.isLastPage = true
            if (page == 1) {
                textViewEmpty.visibility = View.VISIBLE
                textViewEmpty.text = "Нет домашних заданий"
            }
            return
        }

        if (response.code() != 401) {
            if (page == 1) {
                textViewEmpty.visibility = View.VISIBLE
                textViewEmpty.text = "Ошибка загрузки"
            } else {
                viewModel.isLastPage = true
            }
            return
        }

        handleUnauthorized()
    }

    private fun handleError(e: Exception, isFirstLoad: Boolean) {
        isLoading = false
        swipeRefreshLayout.isRefreshing = false

        if (isFirstLoad) {
            progressBar.visibility = View.GONE
            textViewEmpty.visibility = View.VISIBLE
            textViewEmpty.text = "Ошибка загрузки"
        } else {
            viewModel.isLastPage = true
        }
    }

    /** Принудительное обновление: кэш первого экрана сбрасывается и данные идут заново. */
    private fun refreshHomework() {
        viewModel.resetForStatus(viewModel.currentStatus)
        adapter.notifyDataSetChanged()
        textViewEmpty.visibility = View.GONE

        if (prefs.groupId == 0) {
            loadUserInfoAndThenHomework()
        } else {
            loadHomework(1, true)
        }
    }

    private fun showHomeworkOptionsDialog(homework: HomeworkItem) {
        val options = mutableListOf("Детальная информация")

        if (canSubmitHomework(homework)) {
            options.add("Отправить решение")
        }
        if (homework.homework_stud != null) {
            options.add("Изменить решение")
        }

        AlertDialog.Builder(this)
            .setTitle(homework.theme)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Отправить решение" -> showSubmitHomeworkDialog(homework)
                    "Детальная информация" -> showHomeworkDetailsDialog(homework)
                    "Изменить решение" -> {
                        if (homework.homework_stud != null) {
                            showEditSolutionDialog(homework)
                        }
                    }
                }
            }
            .setNegativeButton("Отмена", null)
            .create()
            .show()
    }

    private fun canSubmitHomework(homework: HomeworkItem): Boolean {
        val status = homework.status
        return status in 2..4
    }

    private fun showSubmitHomeworkDialog(homework: HomeworkItem) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_submit_homework, null)

        val editTextAnswer = dialogView.findViewById<EditText>(R.id.editTextAnswer)
        val editTextHours = dialogView.findViewById<EditText>(R.id.editTextHours)
        val editTextMinutes = dialogView.findViewById<EditText>(R.id.editTextMinutes)
        val textViewFileName = dialogView.findViewById<TextView>(R.id.textViewFileName)
        val buttonSelectFile = dialogView.findViewById<Button>(R.id.buttonSelectFile)
        val buttonRemoveFile = dialogView.findViewById<Button>(R.id.buttonRemoveFile)

        currentHomeworkId = homework.id

        homework.homework_stud?.let { stud ->
            editTextAnswer.setText(stud.stud_answer ?: "")
        }

        buttonSelectFile.setOnClickListener { openFilePicker() }

        buttonRemoveFile.setOnClickListener {
            selectedFileUri = null
            selectedFileName = null
            textViewFileName.text = "Файл не выбран"
            buttonRemoveFile.visibility = View.GONE
        }

        selectedFileName?.let {
            textViewFileName.text = "Выбран: $it"
            buttonRemoveFile.visibility = View.VISIBLE
        }

        AlertDialog.Builder(this)
            .setTitle("Отправить решение")
            .setView(dialogView)
            .setPositiveButton("Отправить") { _, _ ->
                val answerText = editTextAnswer.text.toString()
                val hours = editTextHours.text.toString().toIntOrNull() ?: 0
                val minutes = editTextMinutes.text.toString().toIntOrNull() ?: 0

                if (selectedFileUri == null && answerText.isEmpty()) {
                    Toast.makeText(this, "Добавьте файл или текстовый ответ", Toast.LENGTH_SHORT).show()
                } else {
                    submitHomework(homework.id, answerText, hours, minutes, selectedFileUri)
                }
            }
            .setNegativeButton("Отмена", null)
            .create()
            .show()
    }

    private fun showEditSolutionDialog(homework: HomeworkItem) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_submit_homework, null)

        val editTextAnswer = dialogView.findViewById<EditText>(R.id.editTextAnswer)
        val editTextHours = dialogView.findViewById<EditText>(R.id.editTextHours)
        val editTextMinutes = dialogView.findViewById<EditText>(R.id.editTextMinutes)
        val textViewFileName = dialogView.findViewById<TextView>(R.id.textViewFileName)
        val buttonSelectFile = dialogView.findViewById<Button>(R.id.buttonSelectFile)
        val buttonRemoveFile = dialogView.findViewById<Button>(R.id.buttonRemoveFile)

        currentHomeworkId = homework.id

        homework.homework_stud?.let { stud ->
            editTextAnswer.setText(stud.stud_answer ?: "")
            if (!stud.file_path.isNullOrEmpty()) {
                textViewFileName.text = "Текущий: ${stud.filename ?: "Файл"}"
            }
        }

        buttonSelectFile.setOnClickListener { openFilePicker() }

        buttonRemoveFile.visibility = View.VISIBLE
        buttonRemoveFile.setOnClickListener {
            selectedFileUri = null
            selectedFileName = null
            textViewFileName.text = "Выберите новый файл"
        }

        selectedFileName?.let {
            textViewFileName.text = "Выбран новый: $it"
        }

        AlertDialog.Builder(this)
            .setTitle("Изменить решение")
            .setView(dialogView)
            .setPositiveButton("Обновить") { _, _ ->
                val answerText = editTextAnswer.text.toString()
                val hours = editTextHours.text.toString().toIntOrNull() ?: 0
                val minutes = editTextMinutes.text.toString().toIntOrNull() ?: 0

                if (selectedFileUri == null && answerText.isEmpty() &&
                    homework.homework_stud?.file_path == null
                ) {
                    Toast.makeText(this, "Добавьте файл или ответ", Toast.LENGTH_SHORT).show()
                } else {
                    submitHomework(homework.id, answerText, hours, minutes, selectedFileUri)
                }
            }
            .setNegativeButton("Отмена", null)
            .create()
            .show()
    }

    private fun showHomeworkDetailsDialog(homework: HomeworkItem) {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val displayFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

        val statusText = when (homework.status) {
            1 -> "Проверено"
            2 -> "На проверке"
            3 -> "Не сдано"
            4 -> "Просрочено"
            else -> "Неизвестно"
        }

        val createdDate = try {
            dateFormat.parse(homework.creation_time)?.let { displayFormat.format(it) }
        } catch (e: Exception) {
            null
        } ?: homework.creation_time

        val completedDate = try {
            dateFormat.parse(homework.completion_time)?.let { displayFormat.format(it) }
        } catch (e: Exception) {
            null
        } ?: homework.completion_time

        val commentBlock = homework.comment
            ?.takeIf { it.isNotEmpty() }
            ?.let { "Комментарий:\n$it\n" }
            ?: ""

        val studentBlock = homework.homework_stud?.let { stud ->
            buildString {
                if (!stud.stud_answer.isNullOrEmpty()) {
                    append("Ваш ответ:\n${stud.stud_answer}\n")
                }
                if (!stud.file_path.isNullOrEmpty()) {
                    append("Файл: ${stud.filename ?: "Файл"}\n")
                }
                stud.mark?.let { append("Оценка: $it") }
            }
        } ?: "Решение не отправлено"

        val message = buildString {
            append("${homework.name_spec}\n")
            append("Тема: ${homework.theme}\n")
            append("${homework.fio_teach}\n")
            append("Задано: $createdDate\n")
            append("Сдать до: $completedDate\n")
            append("Статус: $statusText\n")
            append(commentBlock)
            append(studentBlock)
        }

        AlertDialog.Builder(this)
            .setTitle("Информация")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
        intent.type = "*/*"
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        startActivityForResult(
            Intent.createChooser(intent, "Выберите файл"),
            PICK_FILE_REQUEST_CODE
        )
    }

    private fun submitHomework(
        homeworkId: Int,
        answerText: String,
        hours: Int,
        minutes: Int,
        fileUri: Uri?
    ) {
        val progressDialog = ProgressDialog(this)
        progressDialog.setMessage("Отправка...")
        progressDialog.setCancelable(false)
        progressDialog.show()

        lifecycleScope.launch {
            try {
                val idRequestBody = homeworkId.toString().toRequestBody("text/plain".toMediaTypeOrNull())
                val answerTextRequestBody = answerText.toRequestBody("text/plain".toMediaTypeOrNull())
                val hoursRequestBody = hours.toString().toRequestBody("text/plain".toMediaTypeOrNull())
                val minutesRequestBody = minutes.toString().toRequestBody("text/plain".toMediaTypeOrNull())

                var filePart: MultipartBody.Part? = null
                fileUri?.let { uri ->
                    val file = uriToFile(uri)
                    if (file.exists() && file.length() > 0) {
                        val requestFile = file.asRequestBody("application/octet-stream".toMediaTypeOrNull())
                        filePart = MultipartBody.Part.createFormData("file", file.name, requestFile)
                    } else {
                        progressDialog.dismiss()
                        Toast.makeText(
                            this@HomeworkActivity,
                            "Файл не найден или пустой",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@launch
                    }
                }

                val response = withContext(Dispatchers.IO) {
                    homeworkService.submitHomework(
                        id = idRequestBody,
                        file = filePart,
                        answerText = answerTextRequestBody,
                        spentTimeHour = hoursRequestBody,
                        spentTimeMin = minutesRequestBody
                    )
                }

                progressDialog.dismiss()
                if (response.isSuccessful) {
                    Toast.makeText(this@HomeworkActivity, "Решение отправлено", Toast.LENGTH_SHORT).show()
                    selectedFileUri = null
                    selectedFileName = null
                    refreshHomework()
                } else {
                    Toast.makeText(
                        this@HomeworkActivity,
                        "Ошибка: ${response.code()}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                progressDialog.dismiss()
                Toast.makeText(this@HomeworkActivity, e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun uriToFile(uri: Uri): File {
        return try {
            val inputStream = contentResolver.openInputStream(uri)
                ?: throw Exception("Не удалось открыть файл")

            val file = File(cacheDir, getFileName(uri))
            FileOutputStream(file).use { output -> inputStream.copyTo(output) }
            file
        } catch (e: Exception) {
            File(cacheDir, "error_file_${System.currentTimeMillis()}")
        }
    }

    private fun getFileName(uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val displayNameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (displayNameIndex != -1) {
                        result = cursor.getString(displayNameIndex)
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path?.substring(uri.path!!.lastIndexOf('/') + 1)
        }
        return result ?: "homework_${currentHomeworkId}_${System.currentTimeMillis()}"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == PICK_FILE_REQUEST_CODE && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                selectedFileUri = uri
                selectedFileName = getFileName(uri)
                Toast.makeText(this, "Файл: $selectedFileName", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleUnauthorized() {
        prefs.clear()
        navigateToLogin()
    }

    private fun navigateToLogin() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private fun downloadFile(url: String, fileName: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось открыть файл", Toast.LENGTH_SHORT).show()
        }
    }

    private inner class HomeworkAdapter(
        private val items: MutableList<HomeworkItem>,
        private val onClick: (HomeworkItem) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val TYPE_ITEM = 0
        private val TYPE_LOADING = 1

        private var isLoading = false

        inner class HomeworkViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val container: LinearLayout = view.findViewById(R.id.container)
            val textSubject: TextView = view.findViewById(R.id.textSubject)
            val textTheme: TextView = view.findViewById(R.id.textTheme)
            val textTeacher: TextView = view.findViewById(R.id.textTeacher)
            val textDates: TextView = view.findViewById(R.id.textDates)
            val textStatus: TextView = view.findViewById(R.id.textStatus)
            val textMark: TextView = view.findViewById(R.id.textMark)
            val buttonDownloadTask: Button = view.findViewById(R.id.buttonDownloadTask)
            val buttonDownloadSolution: Button = view.findViewById(R.id.buttonDownloadSolution)
            val buttonSubmit: Button = view.findViewById(R.id.buttonSubmit)
        }

        inner class LoadingViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val progressBar: ProgressBar = view.findViewById(R.id.progressBar)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return when (viewType) {
                TYPE_ITEM -> HomeworkViewHolder(
                    LayoutInflater.from(parent.context)
                        .inflate(R.layout.item_homework, parent, false)
                )
                else -> LoadingViewHolder(
                    LayoutInflater.from(parent.context)
                        .inflate(R.layout.item_loading, parent, false)
                )
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder !is HomeworkViewHolder) return
            if (position >= items.size) return

            val homework = items[position]

            holder.textSubject.text = homework.name_spec
            holder.textTheme.text = homework.theme
            holder.textTeacher.text = homework.fio_teach

            val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val displayDateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
            val datesText = StringBuilder()

            try {
                dateFormat.parse(homework.creation_time)?.let {
                    datesText.append("Задано: ${displayDateFormat.format(it)}\n")
                }
            } catch (e: Exception) {
                // Даты просто не показываем, если формат не совпал.
            }
            try {
                dateFormat.parse(homework.completion_time)?.let {
                    datesText.append("Сдать до: ${displayDateFormat.format(it)}")
                }
            } catch (e: Exception) {
                // см. выше
            }

            holder.textDates.text = datesText.toString()

            val statusText: String
            val statusColor = when (homework.status) {
                1 -> {
                    statusText = "Проверено"
                    R.color.accent
                }
                2 -> {
                    statusText = "На проверке"
                    R.color.text_secondary
                }
                3 -> {
                    statusText = "Не сдано"
                    R.color.danger
                }
                4 -> {
                    statusText = "Просрочено"
                    R.color.danger
                }
                else -> {
                    statusText = "Неизвестно"
                    R.color.text_secondary
                }
            }

            holder.textStatus.text = statusText
            holder.textStatus.setTextColor(ContextCompat.getColor(holder.itemView.context, statusColor))

            homework.homework_stud?.mark?.let { mark ->
                holder.textMark.text = "Оценка: $mark"
                holder.textMark.visibility = View.VISIBLE
            } ?: run {
                holder.textMark.visibility = View.GONE
            }

            val taskUrl = homework.file_path
            if (taskUrl.isNullOrEmpty()) {
                holder.buttonDownloadTask.visibility = View.GONE
            } else {
                holder.buttonDownloadTask.visibility = View.VISIBLE
                holder.buttonDownloadTask.setOnClickListener {
                    downloadFile(taskUrl, homework.filename ?: "hw_${homework.id}")
                }
            }

            val solutionUrl = homework.homework_stud?.file_path
            if (solutionUrl.isNullOrEmpty()) {
                holder.buttonDownloadSolution.visibility = View.GONE
            } else {
                holder.buttonDownloadSolution.visibility = View.VISIBLE
                holder.buttonDownloadSolution.setOnClickListener {
                    downloadFile(solutionUrl, "solution_${homework.id}")
                }
            }

            if (homework.status in 2..4) {
                holder.buttonSubmit.visibility = View.VISIBLE

                holder.buttonSubmit.text = when {
                    homework.homework_stud != null -> "Изменить решение"
                    homework.status == 4 -> "Сдать (просрочено)"
                    homework.status == 3 -> "Сдать (не сдано)"
                    else -> "Отправить решение"
                }

                holder.buttonSubmit.setBackgroundResource(
                    if (homework.status == 2) R.drawable.button_bg else R.drawable.button_danger
                )

                holder.buttonSubmit.setOnClickListener {
                    if (homework.homework_stud != null) {
                        showEditSolutionDialog(homework)
                    } else {
                        showSubmitHomeworkDialog(homework)
                    }
                }
            } else {
                holder.buttonSubmit.visibility = View.GONE
            }

            holder.container.setOnClickListener { onClick(homework) }
        }

        override fun getItemViewType(position: Int): Int {
            return if (isLoading && position == items.size) TYPE_LOADING else TYPE_ITEM
        }

        override fun getItemCount(): Int {
            return items.size + if (isLoading) 1 else 0
        }

        fun showLoading() {
            if (!isLoading) {
                isLoading = true
                notifyItemInserted(items.size)
            }
        }

        fun hideLoading() {
            if (isLoading) {
                isLoading = false
                notifyItemRemoved(items.size)
            }
        }
    }

    private companion object {
        /** Размер страницы журнала: если пришло меньше, следующая уже не нужна. */
        const val PAGE_SIZE = 6
    }
}
