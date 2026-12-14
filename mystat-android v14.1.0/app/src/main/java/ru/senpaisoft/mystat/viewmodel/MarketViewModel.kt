package ru.senpaisoft.mystat.viewmodel

import androidx.lifecycle.ViewModel
import ru.senpaisoft.mystat.model.MarketItem

/**
 * Состояние витрины маркета: загруженный список товаров.
 *
 * [isLoaded] позволяет после поворота экрана показать витрину из памяти,
 * не выкачивая все страницы заново. После покупки кэш сбрасывается ([invalidate]),
 * потому что наличие и цены могли измениться.
 */
class MarketViewModel : ViewModel() {

    var items: List<MarketItem> = emptyList()

    var isLoaded: Boolean = false

    fun invalidate() {
        items = emptyList()
        isLoaded = false
    }
}
