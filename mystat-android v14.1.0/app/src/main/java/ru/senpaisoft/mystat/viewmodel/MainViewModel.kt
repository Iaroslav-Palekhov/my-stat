package ru.senpaisoft.mystat.viewmodel

import androidx.lifecycle.ViewModel
import ru.senpaisoft.mystat.model.ScheduleItem

/**
 * Состояние главного экрана: выбранная дата и расписание, уже полученное с сервера.
 *
 * Живёт дольше Activity, поэтому после поворота экрана расписание берётся отсюда,
 * а не запрашивается у API повторно. Расписание привязано к дате: [loadedDateKey]
 * хранит дату (yyyy-MM-dd), для которой загружен [scheduleItems], а [isLoaded]
 * показывает, что данные актуальны.
 */
class MainViewModel : ViewModel() {

    /** Выбранная дата в миллисекундах (по умолчанию — сегодня). */
    var currentDateMillis: Long = System.currentTimeMillis()

    /** Дата, для которой загружен [scheduleItems], либо `null`, если загрузки не было. */
    var loadedDateKey: String? = null

    var scheduleItems: List<ScheduleItem> = emptyList()

    /** `true`, если [scheduleItems] можно сразу отрисовать без обращения к API. */
    var isLoaded: Boolean = false

    /** Сбрасывает кэш расписания (например, перед принудительной перезагрузкой). */
    fun invalidate() {
        loadedDateKey = null
        scheduleItems = emptyList()
        isLoaded = false
    }
}
