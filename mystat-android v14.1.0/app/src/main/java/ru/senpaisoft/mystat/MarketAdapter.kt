package ru.senpaisoft.mystat

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import ru.senpaisoft.mystat.model.MarketItem

/**
 * Список товаров витрины.
 *
 * Восстановлено из decompiled: ru.termux.topacademy.MarketAdapter
 * (RecyclerView.Adapter + updateItems/notifyDataSetChanged, вьюхи через findViewById).
 */
class MarketAdapter(
    private var items: List<MarketItem>,
    private val onBuyClickListener: (MarketItem) -> Unit
) : RecyclerView.Adapter<MarketAdapter.MarketViewHolder>() {

    fun updateItems(newItems: List<MarketItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MarketViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_market, parent, false)
        return MarketViewHolder(view)
    }

    override fun onBindViewHolder(holder: MarketViewHolder, position: Int) {
        holder.bind(items[position], onBuyClickListener)
    }

    override fun getItemCount(): Int = items.size

    class MarketViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val imageViewProduct: ImageView = itemView.findViewById(R.id.imageViewProduct)
        private val textViewTitle: TextView = itemView.findViewById(R.id.textViewTitle)
        private val textViewDescription: TextView = itemView.findViewById(R.id.textViewDescription)
        private val textViewPrice: TextView = itemView.findViewById(R.id.textViewPrice)
        private val textViewQuantity: TextView = itemView.findViewById(R.id.textViewQuantity)
        private val buttonBuy: Button = itemView.findViewById(R.id.buttonBuy)

        fun bind(item: MarketItem, onBuyClick: (MarketItem) -> Unit) {
            textViewTitle.text = item.title
            textViewDescription.text = item.description

            textViewPrice.text = item.prices?.firstOrNull()
                ?.let { "${it.points_sum} Топкоинов" }
                ?: "Цена не указана"
            textViewQuantity.text = "В наличии: ${item.quantity}"

            val imageUrl = item.file_name?.trim().orEmpty()
            if (imageUrl.isNotEmpty()) {
                Glide.with(itemView.context)
                    .load(imageUrl)
                    .placeholder(android.R.drawable.ic_menu_gallery)
                    .error(android.R.drawable.stat_notify_error)
                    .into(imageViewProduct)
            } else {
                imageViewProduct.setImageResource(android.R.drawable.ic_menu_gallery)
            }

            buttonBuy.setOnClickListener { onBuyClick(item) }
        }
    }
}
