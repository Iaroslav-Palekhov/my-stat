package ru.senpaisoft.mystat.viewmodel

import androidx.lifecycle.ViewModel
import ru.senpaisoft.mystat.model.FutureExam
import ru.senpaisoft.mystat.model.StudentExam

/**
 * Состояние экрана экзаменов: два независимых блока — предстоящие и прошедшие.
 *
 * Каждый блок грузится своим запросом и хранит собственный результат или текст ошибки,
 * поэтому падение одного запроса не мешает показать второй. [isLoaded] — оба запроса
 * завершились, значит после поворота экрана данные можно отрисовать без обращения к API.
 */
class ExamsViewModel : ViewModel() {

    var futureExams: List<FutureExam> = emptyList()

    var pastExams: List<StudentExam> = emptyList()

    /** Текст ошибки блока предстоящих экзаменов либо `null`, если запрос прошёл. */
    var futureError: String? = null

    /** Текст ошибки блока прошедших экзаменов либо `null`, если запрос прошёл. */
    var pastError: String? = null

    /** Запрос блока завершён — успешно или с ошибкой. */
    var isFutureFinished: Boolean = false

    var isPastFinished: Boolean = false

    /** Оба запроса завершены: экран можно отрисовать из памяти. */
    val isLoaded: Boolean get() = isFutureFinished && isPastFinished

    /** Сброс перед повторной загрузкой (кнопка «Повторить»). */
    fun reset() {
        futureExams = emptyList()
        pastExams = emptyList()
        futureError = null
        pastError = null
        isFutureFinished = false
        isPastFinished = false
    }
}
