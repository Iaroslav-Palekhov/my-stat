package ru.senpaisoft.mystat.viewmodel

import androidx.lifecycle.ViewModel
import ru.senpaisoft.mystat.model.HomeworkItem

/**
 * Состояние экрана домашних заданий: список, выбранный статус-фильтр и позиция пагинации.
 *
 * [items] — живой список: адаптер держит ту же ссылку, поэтому после поворота экрана
 * уже загруженные страницы не теряются. [isLoaded] выставляется после первой успешной
 * загрузки, а при смене [currentStatus] сбрасывается — данные перезапрашиваются.
 */
class HomeworkViewModel : ViewModel() {

    val items: MutableList<HomeworkItem> = mutableListOf()

    /** Статус журнала из списка фильтров (1 — проверенные, 2 — непроверенные и т. д.). */
    var currentStatus: Int = 1

    var currentPage: Int = 1

    var isLastPage: Boolean = false

    /** `true`, если [items] загружены для текущего статуса фильтра. */
    var isLoaded: Boolean = false

    /** Сброс под новый фильтр: список очищается, страницы начинаются заново. */
    fun resetForStatus(status: Int) {
        currentStatus = status
        currentPage = 1
        isLastPage = false
        items.clear()
        isLoaded = false
    }
}
