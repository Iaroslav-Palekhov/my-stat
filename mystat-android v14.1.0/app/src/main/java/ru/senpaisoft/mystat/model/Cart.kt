package ru.senpaisoft.mystat.model

/*
 * Восстановлено из decompiled: ru.termux.topacademy.{PurchaseRequest,Cart,CartItem}.
 * В APK все три класса компилировались из MarketActivity.kt и лежали в корневом пакете;
 * здесь они вынесены в model/, чтобы экран не тащил за собой модели запроса.
 */

/** Тело POST `market/customer/order/create`. */
data class PurchaseRequest(
    val cart: Cart
)

/** Корзина заказа: список позиций и необязательный комментарий. */
data class Cart(
    val notes: String? = null,
    val cart_items: List<CartItem>
)

/** Позиция корзины: id товара и количество. */
data class CartItem(
    val id: Int,
    val count: Int
)
