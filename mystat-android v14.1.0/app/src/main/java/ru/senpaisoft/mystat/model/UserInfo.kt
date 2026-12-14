package ru.senpaisoft.mystat.model

/*
 * Восстановлено из decompiled: ru.termux.topacademy.model.{UserInfo,Group,GamingPoint,Visibility}
 * В оригинале все четыре класса компилировались из одного файла UserInfo.kt.
 */

/** Данные студента из /user или /profile. */
data class UserInfo(
    val current_group_id: Int,
    val full_name: String,
    val student_id: Int,
    val groups: List<Group>,
    val group_name: String,
    val photo: String?,
    val birthday: String?,
    val age: Int,
    val achievements_count: Int,
    val last_date_visit: String,
    val registration_date: String,
    val stream_id: Int,
    val stream_name: String,
    val study_form_short_name: String,
    val gender: Int,
    val gaming_points: List<GamingPoint>,
    val spent_gaming_points: List<GamingPoint>,
    val level: Int,
    val visibility: Visibility,
    val manual_link: String?
)

/** Учебная группа студента. */
data class Group(
    val id: Int,
    val name: String,
    val is_primary: Boolean,
    val group_status: Int
)

/** Начисленные/потраченные игровые баллы по типу. */
data class GamingPoint(
    val new_gaming_point_types__id: Int,
    val points: Int
)

/** Флаги видимости разделов в приложении. */
data class Visibility(
    val is_design: Boolean,
    val is_video_courses: Boolean,
    val is_vacancy: Boolean,
    val is_signal: Boolean,
    val is_promo: Boolean
)
