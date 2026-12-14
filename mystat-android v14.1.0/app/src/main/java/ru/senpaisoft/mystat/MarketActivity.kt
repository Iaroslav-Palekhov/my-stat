package ru.senpaisoft.mystat

import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.senpaisoft.mystat.api.ApiClient
import ru.senpaisoft.mystat.api.MarketService
import ru.senpaisoft.mystat.model.Cart
import ru.senpaisoft.mystat.model.CartItem
import ru.senpaisoft.mystat.model.MarketItem
import ru.senpaisoft.mystat.model.PurchaseRequest
import ru.senpaisoft.mystat.utils.SharedPreferencesHelper
import ru.senpaisoft.mystat.viewmodel.MarketViewModel

/**
 * Витрина внутреннего маркета: постраничная загрузка товаров и покупка за топкоины.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.MarketActivity
 * (+ `MarketActivity$purchaseItem$1$1`, `MarketActivityKt`).
 * Вьюхи — через findViewById, как в релизе.
 */
class MarketActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferencesHelper
    private lateinit var marketService: MarketService
    private lateinit var marketAdapter: MarketAdapter

    private lateinit var recyclerViewMarket: RecyclerView
    private lateinit var progressBarMarket: ProgressBar

    /** Загруженная витрина: после поворота экрана товары берутся отсюда, а не из сети. */
    private val viewModel: MarketViewModel by viewModels()

    /** Текущая загрузка витрины: при повторном вызове старый запрос отменяется. */
    private var loadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_market)

        prefs = SharedPreferencesHelper(this)
        marketService = ApiClient.provideRetrofit(prefs).create(MarketService::class.java)

        recyclerViewMarket = findViewById(R.id.recyclerViewMarket)
        progressBarMarket = findViewById(R.id.progressBarMarket)

        marketAdapter = MarketAdapter(emptyList()) { selectedItem ->
            purchaseItem(selectedItem)
        }
        recyclerViewMarket.layoutManager = LinearLayoutManager(this)
        recyclerViewMarket.adapter = marketAdapter

        if (viewModel.isLoaded) {
            marketAdapter.updateItems(viewModel.items)
        } else {
            loadMarketItems()
        }
    }

    /** Листает страницы `market/customer/product/list`, пока сервер отдаёт непустые страницы. */
    private fun loadMarketItems() {
        loadJob?.cancel()
        setLoading(true)
        loadJob = lifecycleScope.launch {
            try {
                val snapshot = fetchAllProducts()
                marketAdapter.updateItems(snapshot.items)
                viewModel.items = snapshot.items
                viewModel.isLoaded = true
                setLoading(false)
                when {
                    snapshot.errorCode != null ->
                        toast("Ошибка сервера: ${snapshot.errorCode}", Toast.LENGTH_SHORT)

                    snapshot.items.isEmpty() ->
                        toast("Товары в маркете отсутствуют", Toast.LENGTH_SHORT)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setLoading(false)
                toast("Ошибка сети: ${e.message}", Toast.LENGTH_LONG)
            }
        }
    }

    private suspend fun fetchAllProducts(): ProductsSnapshot = withContext(Dispatchers.IO) {
        val items = mutableListOf<MarketItem>()
        var page = 1
        var hasMoreItems = true
        var errorCode: Int? = null

        while (hasMoreItems && page <= MAX_PAGES) {
            val response = marketService.getProducts(page = page)
            if (!response.isSuccessful) {
                errorCode = response.code()
                break
            }

            val pageItems = response.body()?.products_list.orEmpty()
            items += pageItems
            hasMoreItems = pageItems.isNotEmpty()
            page++
        }

        ProductsSnapshot(items = items, errorCode = errorCode)
    }

    private fun purchaseItem(item: MarketItem) {
        val price = item.prices?.firstOrNull()?.points_sum?.toString() ?: "неизвестно"
        AlertDialog.Builder(this)
            .setTitle("Подтверждение покупки")
            .setMessage("Вы уверены, что хотите купить:\n\n\"${item.title}\" за $price Топкоинов?")
            .setPositiveButton("Подтвердить") { dialog, _ ->
                dialog.dismiss()
                purchase(item)
            }
            .setNegativeButton("Отмена") { dialog, _ -> dialog.dismiss() }
            .setCancelable(true)
            .show()
    }

    private fun purchase(item: MarketItem) {
        setLoading(true)
        lifecycleScope.launch {
            try {
                val request = PurchaseRequest(
                    cart = Cart(cart_items = listOf(CartItem(id = item.id, count = 1)))
                )
                val response = marketService.purchaseProduct(request)

                if (response.isSuccessful) {
                    toast("Товар \"${item.title}\" успешно куплен", Toast.LENGTH_LONG)
                    // Наличие и цены могли измениться: сохранённая витрина больше не актуальна.
                    viewModel.invalidate()
                    loadMarketItems()
                } else {
                    setLoading(false)
                    toast(purchaseErrorMessage(response.code()), Toast.LENGTH_LONG)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setLoading(false)
                toast("Ошибка сети: ${e.message}", Toast.LENGTH_LONG)
            }
        }
    }

    private fun purchaseErrorMessage(code: Int): String = when (code) {
        400 -> "Неверный формат запроса. Обратитесь к разработчику."
        401 -> "Сессия истекла. Войдите снова."
        422 -> "Недостаточно топкоинов."
        500 -> "Сервер недоступен."
        else -> "Ошибка покупки: $code"
    }

    private fun setLoading(loading: Boolean) {
        progressBarMarket.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun toast(message: String, duration: Int) {
        Toast.makeText(this, message, duration).show()
    }

    /** Товары, собранные до ошибки сервера, + код ответа, если сервер отказал. */
    private data class ProductsSnapshot(
        val items: List<MarketItem>,
        val errorCode: Int? = null
    )

    private companion object {
        /** Защита от бесконечного цикла, если сервер всегда отдаёт непустую страницу. */
        const val MAX_PAGES = 100
    }
}
