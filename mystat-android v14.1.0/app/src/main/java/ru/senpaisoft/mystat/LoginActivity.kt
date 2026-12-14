package ru.senpaisoft.mystat

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.AuthService
import ru.senpaisoft.mystat.api.LoginRequest
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper

/**
 * Вход в журнал.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.LoginActivity
 * (+ `LoginActivity$performLogin$1`, `LoginActivity$attemptAutoLogin$1`).
 *
 * Логин и повторный логин идут через [ApiClient.provideRetrofitWithoutToken]:
 * токена ещё нет, и `Authorization: Bearer null` сервер воспринимает как ошибку.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var authService: AuthService

    private lateinit var editTextUsername: EditText
    private lateinit var editTextPassword: EditText
    private lateinit var buttonLogin: Button
    private lateinit var progressBar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        prefs = SharedPreferencesHelper(this)
        authService = ApiClient.provideRetrofitWithoutToken().create(AuthService::class.java)

        editTextUsername = findViewById(R.id.editTextUsername)
        editTextPassword = findViewById(R.id.editTextPassword)
        buttonLogin = findViewById(R.id.buttonLogin)
        progressBar = findViewById(R.id.progressBar)

        val autoFill = intent.getBooleanExtra(EXTRA_AUTO_FILL, true)
        val autoLogin = intent.getBooleanExtra(EXTRA_AUTO_LOGIN, true)
        val showMessage = intent.getStringExtra(EXTRA_SHOW_MESSAGE)
        if (!showMessage.isNullOrEmpty()) {
            Toast.makeText(this, showMessage, Toast.LENGTH_LONG).show()
        }

        val savedUsername = prefs.username
        val savedPassword = prefs.password

        if (autoFill && autoLogin) {
            if (!prefs.accessToken.isNullOrEmpty() &&
                !savedUsername.isNullOrEmpty() &&
                !savedPassword.isNullOrEmpty()
            ) {
                navigateToMain()
                return
            }
            if (!savedUsername.isNullOrEmpty() && !savedPassword.isNullOrEmpty()) {
                attemptAutoLogin(savedUsername, savedPassword)
                return
            }
        }

        if (autoFill) {
            if (!savedUsername.isNullOrEmpty()) {
                editTextUsername.setText(savedUsername)
            }
            if (!savedPassword.isNullOrEmpty()) {
                editTextPassword.setText(savedPassword)
            }
        }

        buttonLogin.setOnClickListener {
            val username = editTextUsername.text.toString().trim()
            val password = editTextPassword.text.toString().trim()

            if (username.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Введите логин и пароль", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            performLogin(username, password, remember = true)
        }
    }

    /**
     * Тихий вход сохранёнными данными: экран показывает только прогресс,
     * форма логина остаётся скрытой до ошибки.
     */
    private fun attemptAutoLogin(username: String, password: String) {
        showProgress(true)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                authService = ApiClient.provideRetrofitWithoutToken().create(AuthService::class.java)
                val response = authService.login(LoginRequest(username = username, password = password))

                withContext(Dispatchers.Main) {
                    showProgress(false)
                    if (response.isSuccessful) {
                        val token = response.body()?.access_token
                        if (!token.isNullOrEmpty()) {
                            prefs.accessToken = token
                            prefs.username = username
                            prefs.password = password

                            Toast.makeText(
                                this@LoginActivity,
                                "Автоматический вход выполнен",
                                Toast.LENGTH_SHORT
                            ).show()
                            navigateToMain()
                        } else {
                            showLoginFormWithAutoFill("Не удалось получить токен")
                        }
                    } else {
                        val errorMsg = when (response.code()) {
                            401 -> "Неверный логин или пароль"
                            500 -> "Ошибка сервера"
                            else -> "Ошибка: ${response.code()}"
                        }
                        showLoginFormWithAutoFill(errorMsg)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showProgress(false)
                    showLoginFormWithAutoFill("Ошибка сети")
                }
            }
        }
    }

    /** Показывает форму логина, подставляя сохранённые данные и текст ошибки. */
    private fun showLoginFormWithAutoFill(errorMessage: String?) {
        val savedUsername = prefs.username
        val savedPassword = prefs.password

        if (!savedUsername.isNullOrEmpty()) {
            editTextUsername.setText(savedUsername)
        }
        if (!savedPassword.isNullOrEmpty()) {
            editTextPassword.setText(savedPassword)
        }
        if (errorMessage != null) {
            Toast.makeText(this, errorMessage, Toast.LENGTH_LONG).show()
        }
    }

    private fun performLogin(username: String, password: String, remember: Boolean = true) {
        showProgress(true)
        buttonLogin.isEnabled = false

        CoroutineScope(Dispatchers.IO).launch {
            try {
                authService = ApiClient.provideRetrofitWithoutToken().create(AuthService::class.java)
                val response = authService.login(LoginRequest(username = username, password = password))

                withContext(Dispatchers.Main) {
                    showProgress(false)
                    buttonLogin.isEnabled = true

                    if (!response.isSuccessful) {
                        when (response.code()) {
                            401 -> showError("Неверный логин или пароль")
                            500 -> showError("Ошибка сервера")
                            else -> showError("Ошибка: ${response.code()}")
                        }
                    } else {
                        val token = response.body()?.access_token
                        if (!token.isNullOrEmpty()) {
                            prefs.accessToken = token
                            if (remember) {
                                prefs.username = username
                                prefs.password = password
                            } else {
                                prefs.username = username
                                prefs.password = ""
                            }

                            Toast.makeText(
                                this@LoginActivity,
                                "Успешный вход",
                                Toast.LENGTH_SHORT
                            ).show()
                            navigateToMain()
                        } else {
                            showError("Не удалось получить токен")
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showProgress(false)
                    buttonLogin.isEnabled = true
                    showError("Ошибка сети: ${e.message}")
                }
            }
        }
    }

    private fun showProgress(show: Boolean) {
        progressBar.visibility = if (show) View.VISIBLE else View.GONE
        buttonLogin.isEnabled = !show
    }

    private fun navigateToMain() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        const val EXTRA_AUTO_FILL = "auto_fill"
        const val EXTRA_AUTO_LOGIN = "auto_login"
        const val EXTRA_SHOW_MESSAGE = "show_message"
    }
}
