package ru.senpaisoft.mystat.model

import com.google.gson.annotations.SerializedName

/**
 * Отзыв о преподавателе/предмете.
 * Восстановлено из decompiled: ru.termux.topacademy.model.Review
 * Здесь Kotlin-имена переведены в camelCase, поэтому нужен @SerializedName.
 */
data class Review(
    @SerializedName("date") val date: String,
    @SerializedName("message") val message: String,
    @SerializedName("spec") val spec: String,
    @SerializedName("full_spec") val fullSpec: String,
    @SerializedName("teacher") val teacher: String
)
