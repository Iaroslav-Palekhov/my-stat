package ru.senpaisoft.mystat.model

/*
 * Восстановлено из decompiled: ru.termux.topacademy.model.*
 * Все четыре класса в оригинале компилировались из одного файла CreateHomeworkRequest.kt.
 */

/** Тело запроса отправки ответа на домашнее задание. */
data class CreateHomeworkRequest(
    val id: Int,                          // id домашнего задания
    val answerText: String? = null,
    val spentTimeHour: Int? = null,
    val spentTimeMin: Int? = null
)

/** Обёртка запроса сохранения оценки преподавателем. */
data class SaveEvaluationRequest(
    val EvaluationHomeworkForm: EvaluationHomeworkForm
)

/** Форма выставления оценки (используется преподавателем / авто-проверкой). */
data class EvaluationHomeworkForm(
    val id: Int? = null,
    val idDomZad: Int,
    val idStud: Int? = null,
    val mark: Int,
    val comment: String? = null,
    val tags: List<String> = emptyList()
)

/** Ответ сервера после сохранения оценки. */
data class EvaluationResponse(
    val id: Int,
    val id_dom_zad: Int,
    val id_stud: Int,
    val mark: Int,
    val comment: String?,
    val tags: List<String>
)
