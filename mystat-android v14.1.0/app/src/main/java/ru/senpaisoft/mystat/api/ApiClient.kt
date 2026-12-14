package ru.senpaisoft.mystat.api

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper

/**
 * Фабрика Retrofit-клиента для `msapi.top-academy.ru`.
 *
 * Восстановлено из decompiled: `ru.termux.topacademy.api.ApiClient`.
 *
 * Отличия от версии в старом проекте (`ITtopJournal-android-app-main final`):
 *  * общие «браузерные» заголовки вынесены в [COMMON_HEADERS] и навешиваются в одном месте;
 *  * сборка `OkHttpClient` — отдельный метод [createHttpClient] со списком интерсепторов;
 *  * добавлен [provideRetrofitWithoutToken] — им пользуются `LoginActivity` и повторный логин
 *    в `MainActivity`, когда токена ещё нет и `Authorization` отправлять не нужно.
 */
object ApiClient {

    private const val BASE_URL = "https://msapi.top-academy.ru/api/v2/"

    private const val HEADER_AUTHORIZATION = "Authorization"

    /** Заголовки, которые журнал ожидает от «настоящего» браузера. */
    private val COMMON_HEADERS: Map<String, String> = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:142.0) Gecko/20100101 Firefox/142.0",
        "Accept" to "application/json, text/plain, */*",
        "Accept-Language" to "ru_RU, ru",
        "Sec-GPC" to "1",
        "Sec-Fetch-Dest" to "empty",
        "Sec-Fetch-Mode" to "cors",
        "Sec-Fetch-Site" to "same-site",
        "Referer" to "https://journal.top-academy.ru/"
    )

    /**
     * Клиент с авторизацией: общие заголовки + `Authorization: Bearer <токен>` из SharedPreferences.
     * Если токена нет, отправляется `Bearer null` — ровно как в оригинале, иначе журнал
     * отвечает 401 вместо внятной ошибки.
     */
    fun provideRetrofit(sharedPrefs: SharedPreferencesHelper): Retrofit =
        buildRetrofit(createHttpClient(listOf(authInterceptor(sharedPrefs))))

    /** Клиент без авторизации: только общие заголовки и `Content-Type: application/json`. */
    fun provideRetrofitWithoutToken(): Retrofit =
        buildRetrofit(createHttpClient(listOf(commonHeadersInterceptor())))

    private fun buildRetrofit(client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    private fun createHttpClient(interceptors: List<Interceptor>): OkHttpClient {
        val builder = OkHttpClient.Builder()
            // В релизном APK логирование включено всегда (Level.BODY).
            // Если начнёт мешать — замените на Level.BASIC или оберните в BuildConfig.DEBUG.
            .addInterceptor(
                HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BODY }
            )
        interceptors.forEach { builder.addInterceptor(it) }
        return builder.build()
    }

    private fun commonHeadersInterceptor(): Interceptor = Interceptor { chain ->
        chain.proceed(
            chain.request()
                .newBuilder()
                .withCommonHeaders()
                .header("Content-Type", "application/json")
                .build()
        )
    }

    private fun authInterceptor(sharedPrefs: SharedPreferencesHelper): Interceptor =
        Interceptor { chain ->
            val token = sharedPrefs.accessToken
            val authorization = if (token.isNullOrEmpty()) "Bearer null" else "Bearer $token"
            chain.proceed(
                chain.request()
                    .newBuilder()
                    .withCommonHeaders()
                    .header(HEADER_AUTHORIZATION, authorization)
                    .build()
            )
        }

    private fun Request.Builder.withCommonHeaders(): Request.Builder = apply {
        COMMON_HEADERS.forEach { (name, value) -> header(name, value) }
    }
}
