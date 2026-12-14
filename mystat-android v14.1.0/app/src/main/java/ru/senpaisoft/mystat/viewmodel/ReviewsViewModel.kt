package ru.senpaisoft.mystat.viewmodel

import androidx.lifecycle.ViewModel
import ru.senpaisoft.mystat.model.Review

/**
 * Состояние экрана отзывов: список отзывов о студенте.
 *
 * Карточки собираются вручную, поэтому важно лишь не запрашивать отзывы повторно
 * при повороте экрана — за это отвечает [isLoaded].
 */
class ReviewsViewModel : ViewModel() {

    var reviews: List<Review> = emptyList()

    var isLoaded: Boolean = false

    fun invalidate() {
        reviews = emptyList()
        isLoaded = false
    }
}
