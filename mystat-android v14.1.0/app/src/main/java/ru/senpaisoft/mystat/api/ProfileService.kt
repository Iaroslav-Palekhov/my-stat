package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.GET
import ru.senpaisoft.mystat.model.Profile

/**
 * Профиль студента для экрана «Профиль».
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.ProfileService`
 * (эндпоинт тот же, что и в старой версии проекта).
 */
interface ProfileService {

    @GET("profile/operations/settings")
    suspend fun getProfile(): Response<Profile>
}
