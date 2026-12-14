package ru.senpaisoft.mystat.model

/*
 * Восстановлено из decompiled: ru.termux.topacademy.model.{Profile,Phone,Link}
 * В оригинале все три класса компилировались из одного файла Profile.kt.
 */

/** Профиль студента. Все поля nullable — API может не отдать часть данных. */
data class Profile(
    val ful_name: String?,
    val email: String?,
    val date_birth: String?,
    val address: String?,
    val study: String?,
    val phones: List<Phone>?,
    val links: List<Link>?,
    val fill_percentage: Int?,
    val photo_path: String?
)

/** Телефон из профиля. */
data class Phone(
    val phone_number: String?
)

/** Внешняя ссылка из профиля (VK, Telegram и т.п.). */
data class Link(
    val name: String?,
    val value: String?
)
