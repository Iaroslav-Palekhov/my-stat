package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.GET
import ru.senpaisoft.mystat.model.AttendanceItem

/**
 * Посещаемость студента.
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.AttendanceService` —
 * набор методов и путей полностью совпадает со старой версией проекта.
 */
interface AttendanceService {

    @GET("progress/operations/student-visits")
    suspend fun getAttendance(): Response<List<AttendanceItem>>
}
