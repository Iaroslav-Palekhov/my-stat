package ru.senpaisoft.mystat.model

/*
 * Восстановлено из decompiled: ru.termux.topacademy.model.{MarketItem,Price}
 * В оригинале оба класса компилировались из одного файла MarketItem.kt.
 */

/** Товар/награда из внутреннего магазина баллов. */
data class MarketItem(
    val id: Int,
    val title: String,
    val description: String,
    val file_name: String?,   // URL картинки товара
    val quantity: Int,
    val prices: List<Price>?  // варианты стоимости (обычные / игровые баллы)
)

/** Конкретная цена товара в баллах определённого типа. */
data class Price(
    val point_type_id: Int, // 1 или 2
    val points_sum: Int
)
