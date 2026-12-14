package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.GET
import ru.senpaisoft.mystat.model.FutureExam
import ru.senpaisoft.mystat.model.StudentExam

/**
 * Экзамены студента: предстоящие и прошедшие с оценками.
 *
 * Заголовки (Authorization, Accept, Referer) навешивает [ApiClient] — токен берётся
 * из SharedPreferences, как на остальных экранах. Браузерные `credentials: include`
 * и `mode: cors` в Android не нужны: роль авторизации играет Bearer-токен.
 */
interface ExamService {

    /** Предстоящие экзамены: `dashboard/info/future-exams`. */
    @GET("dashboard/info/future-exams")
    suspend fun getFutureExams(): Response<List<FutureExam>>

    /** Прошедшие экзамены с оценками: `progress/operations/student-exams`. */
    @GET("progress/operations/student-exams")
    suspend fun getStudentExams(): Response<List<StudentExam>>
}
