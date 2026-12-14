package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.GET
import ru.senpaisoft.mystat.model.UserInfo

/**
 * Данные студента (`current_group_id`, `student_id`, ФИО, группа, фото и т.д.).
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.UserService`.
 * Используется в `HomeworkActivity` перед загрузкой списка работ
 * и сохраняется в SharedPreferences через `SharedPreferencesHelper.saveUserInfo`.
 */
interface UserService {

    @GET("settings/user-info")
    suspend fun getUserInfo(): Response<UserInfo>
}
