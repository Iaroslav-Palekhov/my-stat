package ru.senpaisoft.mystat.model

/**
 * Одна запись журнала посещаемости.
 * Восстановлено из decompiled: ru.termux.topacademy.model.AttendanceItem
 * (все поля nullable — проверок Intrinsics в оригинальном конструкторе нет).
 */
data class AttendanceItem(
    val date_visit: String?,
    val spec_name: String?,
    val teacher_name: String?,
    val status_was: Int?,        // 1 — был, 0 — не был
    val class_work_mark: String? // оценка за работу на паре
)
