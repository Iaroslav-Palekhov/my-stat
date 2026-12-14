package ru.senpaisoft.mystat.model

/**
 * Пара из расписания. Все поля nullable — API отдаёт их «как есть»,
 * а lesson вообще приходит числом-строкой.
 * Восстановлено из decompiled: ru.termux.topacademy.model.ScheduleItem
 */
data class ScheduleItem(
    val lesson: Int?,
    val started_at: String?,
    val finished_at: String?,
    val subject_name: String?,
    val teacher_name: String?,
    val room_name: String?
)
