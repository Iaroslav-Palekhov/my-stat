package ru.senpaisoft.mystat.viewmodel

import androidx.lifecycle.ViewModel
import ru.senpaisoft.mystat.model.Profile

/**
 * Состояние экрана профиля: загруженная карточка студента.
 *
 * Фото перезагружается Glide из кэша, поэтому после поворота экрана достаточно
 * отрисовать [profile] заново.
 */
class ProfileViewModel : ViewModel() {

    var profile: Profile? = null

    var isLoaded: Boolean = false

    fun invalidate() {
        profile = null
        isLoaded = false
    }
}
