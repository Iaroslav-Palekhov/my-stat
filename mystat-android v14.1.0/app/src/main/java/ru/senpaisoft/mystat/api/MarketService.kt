package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import ru.senpaisoft.mystat.model.MarketItem
import ru.senpaisoft.mystat.model.PurchaseRequest

/**
 * Магазин приложения: витрина и покупка.
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.{MarketService, MarketResponse}`.
 * Совпадает со старой версией; `PurchaseRequest` (вместе с `Cart`/`CartItem`) вынесен
 * в `model/Cart.kt` (в APK эти классы компилировались из `MarketActivity.kt`).
 */
interface MarketService {

    /**
     * Витрина с постраничной загрузкой: `MarketActivity` листает страницы,
     * пока не соберёт `total_count` товаров.
     *
     * @param page номер страницы, с 1;
     * @param type тип витрины, всегда 0.
     */
    @GET("market/customer/product/list")
    suspend fun getProducts(
        @Query("page") page: Int = 1,
        @Query("type") type: Int = 0
    ): Response<MarketResponse>

    /** Покупка товара: тело — [PurchaseRequest], ответ сервера не разбирается. */
    @POST("market/customer/order/create")
    suspend fun purchaseProduct(@Body request: PurchaseRequest): Response<Any>
}

/**
 * Ответ `market/customer/product/list`.
 * В APK объявлен в `MarketService.kt`, поэтому лежит здесь, а не в `model/`.
 */
data class MarketResponse(
    val total_count: Int,
    val products_list: List<MarketItem>
)
