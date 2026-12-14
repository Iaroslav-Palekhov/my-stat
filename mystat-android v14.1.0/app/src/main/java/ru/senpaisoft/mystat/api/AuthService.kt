package ru.senpaisoft.mystat.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import ru.senpaisoft.mystat.model.AuthResponse

/** Публичный ключ веб-клиента журнала — тот же, что отправляет journal.top-academy.ru. */
private const val TOP_ACADEMY_APPLICATION_KEY =
    "6a56a5df2667e65aab73ce76d1dd737f7d1faef9c52e8b8c55ac75f565d8e8a6"

/**
 * Тело запроса `POST auth/login`.
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.LoginRequest`
 * (в оригинале объявлен в том же файле, что и сервис).
 *
 * @param id_city всегда `null` — приложение его не заполняет, Gson просто не сериализует поле.
 */
data class LoginRequest(
    val application_key: String = TOP_ACADEMY_APPLICATION_KEY,
    val id_city: Any? = null,
    val username: String,
    val password: String
)

/**
 * Авторизация.
 *
 * Внимание: эндпоинт вызывается через клиент **без** токена
 * ([ApiClient.provideRetrofitWithoutToken]), иначе сервер получает `Bearer null`.
 */
interface AuthService {

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>
}
