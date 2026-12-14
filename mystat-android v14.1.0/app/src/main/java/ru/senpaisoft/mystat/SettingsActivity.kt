package ru.senpaisoft.mystat

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.PackageInfoCompat

/** Канал поддержки проекта в Telegram. */
private const val TELEGRAM_SUPPORT_URL = "https://t.me/alcoholsoft"

/** Репозиторий проекта: при переезде достаточно поменять ссылку здесь. */
private const val GITHUB_REPO_URL = "https://github.com/Iaroslav-Palekhov/my-stat"

/**
 * Настройки приложения.
 *
 * Сейчас экран состоит из двух блоков: заглушки будущих параметров интерфейса и кэша
 * и технического блока «О приложении и поддержка» (версия и сборка, поддержка, репозиторий).
 * Разметка — `activity_settings.xml`, вьюхи — через findViewById, как во всём проекте.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var buttonBack: ImageButton
    private lateinit var containerVersionInfo: LinearLayout
    private lateinit var textViewAppVersion: TextView
    private lateinit var textViewSupportTelegram: TextView
    private lateinit var textViewGithubRepo: TextView

    /** Актуальные versionName и versionCode из PackageInfo. */
    private var versionName: String = ""
    private var versionCode: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        buttonBack = findViewById(R.id.buttonBack)
        containerVersionInfo = findViewById(R.id.containerVersionInfo)
        textViewAppVersion = findViewById(R.id.textViewAppVersion)
        textViewSupportTelegram = findViewById(R.id.textViewSupportTelegram)
        textViewGithubRepo = findViewById(R.id.textViewGithubRepo)

        readVersion()
        textViewAppVersion.text = "Версия $versionName (сборка $versionCode)"

        buttonBack.setOnClickListener { finish() }
        containerVersionInfo.setOnClickListener { copyAppInfoToClipboard() }
        textViewSupportTelegram.setOnClickListener {
            openUrl(TELEGRAM_SUPPORT_URL, "Не удалось открыть Telegram")
        }
        textViewGithubRepo.setOnClickListener {
            openUrl(GITHUB_REPO_URL, "Не удалось открыть ссылку")
        }
    }

    /** Берёт versionName/versionCode из манифеста собранного приложения, без хардкода. */
    private fun readVersion() {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }

        versionName = packageInfo.versionName ?: "неизвестно"
        versionCode = PackageInfoCompat.getLongVersionCode(packageInfo)
    }

    /** Техническая информация о приложении и устройстве: её же копирует нажатие на версию. */
    private fun buildAppInfo(): String = buildString {
        appendLine("Приложение: ${getString(R.string.app_name)}")
        appendLine("Версия: $versionName (сборка $versionCode)")
        appendLine("Пакет: $packageName")
        appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL}")
        append("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }

    private fun copyAppInfoToClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Информация о mystat", buildAppInfo()))
        Toast.makeText(this, "Информация скопирована в буфер обмена", Toast.LENGTH_SHORT).show()
    }

    private fun openUrl(url: String, errorMessage: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show()
        }
    }
}
