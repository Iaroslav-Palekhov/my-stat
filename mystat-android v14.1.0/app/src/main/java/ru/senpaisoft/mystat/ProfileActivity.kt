package ru.senpaisoft.mystat

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.ProfileService
import ru.senpaisoft.mystat.model.Profile
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper
import ru.senpaisoft.mystat.viewmodel.ProfileViewModel

/**
 * Профиль студента.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.ProfileActivity
 * (+ `ProfileActivity$loadProfile$1`).
 */
class ProfileActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var profileService: ProfileService

    private lateinit var imageViewProfilePhoto: ImageView
    private lateinit var textViewFullName: TextView
    private lateinit var textViewEmail: TextView
    private lateinit var textViewBirthDate: TextView
    private lateinit var textViewAddress: TextView
    private lateinit var textViewStudy: TextView
    private lateinit var textViewPhones: TextView
    private lateinit var textViewSocials: TextView
    private lateinit var textViewFillPercentage: TextView
    private lateinit var progressBarProfileFill: ProgressBar
    private lateinit var progressBarProfile: ProgressBar
    private lateinit var buttonLogout: Button

    /** Карточка студента: после поворота экрана берётся отсюда без нового запроса. */
    private val viewModel: ProfileViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        prefs = SharedPreferencesHelper(this)
        profileService = ApiClient.provideRetrofit(prefs).create(ProfileService::class.java)

        imageViewProfilePhoto = findViewById(R.id.imageViewProfilePhoto)
        textViewFullName = findViewById(R.id.textViewFullName)
        textViewEmail = findViewById(R.id.textViewEmail)
        textViewBirthDate = findViewById(R.id.textViewBirthDate)
        textViewAddress = findViewById(R.id.textViewAddress)
        textViewStudy = findViewById(R.id.textViewStudy)
        textViewPhones = findViewById(R.id.textViewPhones)
        textViewSocials = findViewById(R.id.textViewSocials)
        textViewFillPercentage = findViewById(R.id.textViewFillPercentage)
        progressBarProfileFill = findViewById(R.id.progressBarProfileFill)
        progressBarProfile = findViewById(R.id.progressBarProfile)
        buttonLogout = findViewById(R.id.buttonLogout)

        buttonLogout.setOnClickListener {
            prefs.clear()
            Toast.makeText(this, "Вы вышли из аккаунта", Toast.LENGTH_SHORT).show()
            navigateToLogin()
        }

        val cachedProfile = viewModel.profile
        if (viewModel.isLoaded && cachedProfile != null) {
            displayProfile(cachedProfile)
        } else {
            loadProfile()
        }
    }

    private fun loadProfile() {
        progressBarProfile.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { profileService.getProfile() }
                progressBarProfile.visibility = View.GONE

                if (response.isSuccessful) {
                    val profile = response.body()
                    if (profile != null) {
                        viewModel.profile = profile
                        viewModel.isLoaded = true
                        displayProfile(profile)
                    } else {
                        Toast.makeText(this@ProfileActivity, "Профиль пуст", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(
                        this@ProfileActivity,
                        "Ошибка загрузки профиля",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                progressBarProfile.visibility = View.GONE
                Toast.makeText(this@ProfileActivity, e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun displayProfile(profile: Profile) {
        textViewFullName.text = "ФИО: ${profile.ful_name ?: "Не указано"}"
        textViewEmail.text = "Email: ${profile.email ?: "Не указано"}"
        textViewBirthDate.text = "Дата рождения: ${profile.date_birth ?: "Не указано"}"
        textViewAddress.text = "Адрес: ${profile.address ?: "Не указано"}"
        textViewStudy.text = "Учебное заведение: ${profile.study ?: "Не указано"}"

        val phones = profile.phones?.map { it.phone_number ?: "Не указан" }?.joinToString("\n") ?: "—"
        textViewPhones.text = "Телефоны:\n$phones"

        val socials = profile.links
            ?.filter { !it.value.isNullOrEmpty() }
            ?.map { "${it.name ?: "Соцсеть"}: ${it.value}" }
            ?.joinToString("\n") ?: "—"
        textViewSocials.text = "Соцсети:\n$socials"

        val fillPercentage = profile.fill_percentage ?: 0
        textViewFillPercentage.text = "Заполненность: $fillPercentage%"
        progressBarProfileFill.progress = fillPercentage.coerceIn(0, 100)

        val photoUrl = profile.photo_path?.trim()
        if (!photoUrl.isNullOrEmpty()) {
            Glide.with(this)
                .load(photoUrl)
                .placeholder(android.R.drawable.ic_menu_gallery)
                .error(android.R.drawable.stat_notify_error)
                .into(imageViewProfilePhoto)
        }
    }

    private fun navigateToLogin() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
