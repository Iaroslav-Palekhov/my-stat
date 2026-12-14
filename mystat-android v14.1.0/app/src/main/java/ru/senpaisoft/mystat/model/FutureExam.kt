package ru.senpaisoft.mystat.model

/**
 * Предстоящий экзамен из `dashboard/info/future-exams`.
 * Имена полей совпадают с JSON, поэтому @SerializedName не нужен.
 */
data class FutureExam(
    val spec: String?,
    val date: String?,
    val attestation_type: Int?,
    val subject_source: Int?,
    val subject_id: Int?
)
