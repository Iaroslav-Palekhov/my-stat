package ru.senpaisoft.mystat.model

/**
 * Ответ POST /auth (или /login) — единственное поле токена.
 * Восстановлено из decompiled: ru.termux.topacademy.model.AuthResponse
 */
data class AuthResponse(
    val access_token: String
)
