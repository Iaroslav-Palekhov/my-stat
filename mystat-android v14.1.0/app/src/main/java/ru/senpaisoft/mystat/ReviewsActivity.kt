package ru.senpaisoft.mystat

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.ReviewService
import ru.senpaisoft.mystat.model.Review
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper
import ru.senpaisoft.mystat.viewmodel.ReviewsViewModel

/**
 * Отзывы о студенте: карточки собираются в LinearLayout внутри ScrollView.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.ReviewsActivity.
 * Отдельной разметки item_review в релизе нет, поэтому построение вью сохранено;
 * вьюхи — через findViewById.
 */
class ReviewsActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var reviewService: ReviewService

    private lateinit var container: LinearLayout
    private lateinit var progressBar: ProgressBar

    /** Загруженные отзывы: после поворота экрана рисуются из памяти. */
    private val viewModel: ReviewsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reviews)

        prefs = SharedPreferencesHelper(this)
        reviewService = ApiClient.provideRetrofit(prefs).create(ReviewService::class.java)

        container = findViewById(R.id.container)
        progressBar = findViewById(R.id.progressBar)

        if (viewModel.isLoaded) {
            renderReviews(viewModel.reviews)
        } else {
            loadReviews()
        }
    }

    private fun loadReviews() {
        container.removeAllViews()
        setLoading(true)

        lifecycleScope.launch {
            try {
                val response = reviewService.getReviews()
                setLoading(false)

                if (response.isSuccessful) {
                    val reviews = response.body().orEmpty()
                    viewModel.reviews = reviews
                    viewModel.isLoaded = true
                    renderReviews(reviews)
                } else if (response.code() == 401) {
                    handleUnauthorized()
                } else {
                    toast("Ошибка: ${response.code()}", Toast.LENGTH_SHORT)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setLoading(false)
                toast("Ошибка сети: ${e.message}", Toast.LENGTH_LONG)
            }
        }
    }

    private fun renderReviews(reviews: List<Review>) {
        if (reviews.isEmpty()) {
            showEmptyMessage()
            return
        }
        // Сервер отдаёт новые сверху, а показываем хронологически: старые выше.
        reviews.asReversed().forEach { review -> container.addView(buildReviewCard(review)) }
    }

    private fun buildReviewCard(review: Review): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.review_card_background)
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(16, 16, 16, 16) }
        }

        card.addView(
            labelView(
                text = review.date,
                textSize = 12f,
                colorRes = R.color.text_secondary
            )
        )
        card.addView(
            labelView(
                text = review.fullSpec,
                textSize = 14f,
                colorRes = R.color.text_primary,
                bold = true
            )
        )
        card.addView(
            labelView(
                text = review.teacher,
                textSize = 13f,
                colorRes = R.color.text_secondary
            )
        )
        card.addView(
            labelView(
                text = review.message,
                textSize = 15f,
                colorRes = R.color.text_primary
            )
        )
        return card
    }

    private fun labelView(
        text: String,
        textSize: Float,
        colorRes: Int,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        this.text = text
        this.textSize = textSize
        setTextColor(ContextCompat.getColor(context, colorRes))
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun showEmptyMessage() {
        container.addView(
            TextView(this).apply {
                text = "Нет отзывов"
                textSize = 16f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 64, 0, 0) }
            }
        )
    }

    private fun handleUnauthorized() {
        toast("Сессия истекла. Войдите снова.", Toast.LENGTH_LONG)
        prefs.clear()
        finish()
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun toast(message: String, duration: Int) {
        Toast.makeText(this, message, duration).show()
    }
}
