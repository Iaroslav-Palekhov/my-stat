package ru.senpaisoft.mystat.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import ru.senpaisoft.mystat.model.UserInfo

/**
 * Единственное хранилище сессии и данных студента (`SharedPreferences`, файл `AppPrefs`).
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.utils.SharedPreferencesHelper`.
 * Набор свойств, ключи и значения по умолчанию сохранены один в один — от них зависит
 * автологин (`username`/`password`) и запрос домашек (`groupId`).
 *
 * Из старой версии убран закомментированный дубль класса в начале файла.
 * Сеттеры пишут асинхронно (`edit { }` -> `apply()`), как и раньше.
 *
 * ВАЖНО: токен и пароль лежат в открытом виде — так было в оригинале,
 * менять формат хранения нельзя без миграции, иначе у пользователей слетит автологин.
 */
class SharedPreferencesHelper(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Bearer-токен журнала; `null`, пока пользователь не вошёл. */
    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS_TOKEN, null)
        set(value) = prefs.edit { putString(KEY_ACCESS_TOKEN, value) }

    /** Логин, сохранённый для автологина. */
    var username: String?
        get() = prefs.getString(KEY_USERNAME, null)
        set(value) = prefs.edit { putString(KEY_USERNAME, value) }

    /** Пароль, сохранённый для автологина. */
    var password: String?
        get() = prefs.getString(KEY_PASSWORD, null)
        set(value) = prefs.edit { putString(KEY_PASSWORD, value) }

    /** id текущей группы студента; `0` — данные ещё не загружены. */
    var groupId: Int
        get() = prefs.getInt(KEY_GROUP_ID, 0)
        set(value) = prefs.edit { putInt(KEY_GROUP_ID, value) }

    /** id студента; `0` — данные ещё не загружены. */
    var studentId: Int
        get() = prefs.getInt(KEY_STUDENT_ID, 0)
        set(value) = prefs.edit { putInt(KEY_STUDENT_ID, value) }

    /** ФИО студента для шапки навигации; пустая строка, пока не загружено. */
    var fullName: String
        get() = prefs.getString(KEY_FULL_NAME, "").orEmpty()
        set(value) = prefs.edit { putString(KEY_FULL_NAME, value) }

    /** Сохраняет поля из ответа `/settings/user-info`, которые нужны остальным экранам. */
    fun saveUserInfo(userInfo: UserInfo) {
        groupId = userInfo.current_group_id
        studentId = userInfo.student_id
        fullName = userInfo.full_name
    }

    /** Полный сброс: выход из аккаунта (используется в `MainActivity` и `ProfileActivity`). */
    fun clear() {
        // Явный вызов Editor.clear(), чтобы не путать с SharedPreferencesHelper.clear().
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "AppPrefs"

        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
        const val KEY_GROUP_ID = "current_group_id"
        const val KEY_STUDENT_ID = "student_id"
        const val KEY_FULL_NAME = "full_name"
    }
}
