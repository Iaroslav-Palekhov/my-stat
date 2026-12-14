package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.GET
import ru.senpaisoft.mystat.model.Review

/**
 * Отзывы о преподавателях/группах.
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.ReviewService`.
 * Модель [Review] — единственная, у которой в APK есть `@SerializedName`,
 * так что имена полей в JSON не совпадают с Kotlin-свойствами; это уже учтено в `model/`.
 */
interface ReviewService {

    @GET("reviews/index/list")
    suspend fun getReviews(): Response<List<Review>>
}
