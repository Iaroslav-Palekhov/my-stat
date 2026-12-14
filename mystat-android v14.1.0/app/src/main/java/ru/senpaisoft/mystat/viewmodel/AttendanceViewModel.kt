package ru.senpaisoft.mystat.viewmodel

import androidx.lifecycle.ViewModel
import ru.senpaisoft.mystat.model.AttendanceItem

/**
 * Состояние экрана посещаемости: история посещений и оценок.
 *
 * [isLoaded] — признак, что [items] получены с сервера и после поворота экрана
 * можно обойтись без повторного запроса.
 */
class AttendanceViewModel : ViewModel() {

    var items: List<AttendanceItem> = emptyList()

    var isLoaded: Boolean = false

    fun invalidate() {
        items = emptyList()
        isLoaded = false
    }
}
