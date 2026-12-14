package ru.senpaisoft.mystat.api

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query
import ru.senpaisoft.mystat.model.HomeworkItem
import ru.senpaisoft.mystat.model.HomeworkStudent

/**
 * Домашние задания: список и отправка решения.
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.HomeworkService`.
 * Сигнатуры совпадают со старой версией проекта; из старого файла убран только
 * неиспользуемый импорт `model.UserInfo` (он там висел без применения).
 */
interface HomeworkService {

    /**
     * @param page страница выдачи, начинается с 1;
     * @param status фильтр по статусу работы (в APK приходит из выпадающего списка);
     * @param type тип работы, всегда 0;
     * @param groupId id группы студента (`SharedPreferencesHelper.groupId`).
     */
    @GET("homework/operations/list")
    suspend fun getHomeworkList(
        @Query("page") page: Int,
        @Query("status") status: Int,
        @Query("type") type: Int = 0,
        @Query("group_id") groupId: Int
    ): Response<List<HomeworkItem>>

    /**
     * Создать/отправить решение домашнего задания.
     *
     * Все части — `multipart/form-data`: `id`, файл решения (имя формы `file`),
     * `answerText`, `spentTimeHour`, `spentTimeMin`. Любую из необязательных частей
     * можно не передавать (`null`) — Retrofit просто пропустит её.
     *
     * Файл передаётся как `MultipartBody.Part`, потому что ему нужен собственный
     * `filename`; остальные поля — обычные `RequestBody` с `text/plain`.
     */
    @Multipart
    @POST("homework/operations/create")
    suspend fun submitHomework(
        @Part("id") id: RequestBody,
        @Part file: MultipartBody.Part? = null,
        @Part("answerText") answerText: RequestBody? = null,
        @Part("spentTimeHour") spentTimeHour: RequestBody? = null,
        @Part("spentTimeMin") spentTimeMin: RequestBody? = null
    ): Response<HomeworkStudent>
}
