package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query
import ru.senpaisoft.mystat.model.ScheduleItem

/**
 * Расписание на день.
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.ScheduleService`.
 *
 * @param date дата в формате `yyyy-MM-dd`; в запрос уходит как `date_filter`.
 */
interface ScheduleService {

    @GET("schedule/operations/get-by-date")
    suspend fun getScheduleByDate(@Query("date_filter") date: String): Response<List<ScheduleItem>>
}
