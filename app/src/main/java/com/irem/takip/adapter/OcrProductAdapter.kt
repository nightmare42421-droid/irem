package com.irem.takip.adapter

import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.R
import com.irem.takip.model.OcrProductItem
import java.util.Locale

class OcrProductAdapter(
    private val list: MutableList<OcrProductItem>,
    private val onMatchClick: (OcrProductItem, Int) -> Unit,
    private val onDeleteClick: (Int) -> Unit
) : RecyclerView.Adapter<OcrProductAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvRawText: TextView = view.findViewById(R.id.tvRawText)
        val tvConfidence: TextView = view.findViewById(R.id.tvConfidence)
        val tvOcrCode: TextView = view.findViewById(R.id.tvOcrCode)
        val etName: EditText = view.findViewById(R.id.etOcrName)
        val etQty: EditText = view.findViewById(R.id.etOcrQty)
        val etPrice: EditText = view.findViewById(R.id.etOcrPrice)
        val etTotal: EditText = view.findViewById(R.id.etOcrTotal)
        val btnMatch: Button = view.findViewById(R.id.btnOcrMatch)
        val btnDelete: ImageButton = view.findViewById(R.id.btnOcrDelete)
        val tvStatus: TextView = view.findViewById(R.id.tvOcrStatus)

        var boundItem: OcrProductItem? = null
        var nameWatcher: TextWatcher? = null
        var qtyWatcher: TextWatcher? = null
        var priceWatcher: TextWatcher? = null
        var totalWatcher: TextWatcher? = null
        var isUpdatingTotal = false

        fun clearWatchers() {
            nameWatcher?.let(etName::removeTextChangedListener)
            qtyWatcher?.let(etQty::removeTextChangedListener)
            priceWatcher?.let(etPrice::removeTextChangedListener)
            totalWatcher?.let(etTotal::removeTextChangedListener)
            nameWatcher = null
            qtyWatcher = null
            priceWatcher = null
            totalWatcher = null
            boundItem = null
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_ocr_product, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.clearWatchers()
        val item = list[position]
        holder.boundItem = item

        holder.tvRawText.text = "Okunan: ${item.rawText}"
        holder.tvConfidence.text = "Güven: %${item.confidenceScore}"
        holder.tvConfidence.setTextColor(
            when {
                item.confidenceScore >= 70 -> Color.parseColor("#2E7D32")
                item.confidenceScore >= 40 -> Color.parseColor("#F57C00")
                else -> Color.parseColor("#D32F2F")
            }
        )
        if (!item.productCode.isNullOrBlank()) {
            holder.tvOcrCode.visibility = View.VISIBLE
            holder.tvOcrCode.text = "Ürün Kodu: ${item.productCode}"
        } else {
            holder.tvOcrCode.visibility = View.GONE
        }
        
        holder.etName.setText(item.extractedName)
        holder.etQty.setText(item.extractedQuantity.coerceAtLeast(1).toString())
        holder.etPrice.setText(String.format(Locale.US, "%.2f", item.extractedPrice))
        holder.etTotal.setText(String.format(Locale.US, "%.2f", item.extractedTotal))

        when {
            item.matchedProductId != null -> {
                holder.tvStatus.text = "Eşleşti: ${item.matchedProductName}"
                holder.tvStatus.setTextColor(Color.parseColor("#2E7D32"))
                holder.btnMatch.text = "Değiştir"
            }
            item.isNewProduct -> {
                holder.tvStatus.text = "Yeni Stok Olarak Açılacak"
                holder.tvStatus.setTextColor(Color.parseColor("#1976D2"))
                holder.btnMatch.text = "Eşleştir"
            }
            else -> {
                holder.tvStatus.text = "Eşleşme Bekliyor"
                holder.tvStatus.setTextColor(Color.parseColor("#E53935"))
                holder.btnMatch.text = "Eşleştir / Yeni"
            }
        }

        holder.btnMatch.setOnClickListener {
            val adapterPosition = holder.bindingAdapterPosition
            if (adapterPosition != RecyclerView.NO_POSITION) {
                onMatchClick(list[adapterPosition], adapterPosition)
            }
        }
        holder.btnDelete.setOnClickListener {
            val adapterPosition = holder.bindingAdapterPosition
            if (adapterPosition != RecyclerView.NO_POSITION) {
                onDeleteClick(adapterPosition)
            }
        }

        holder.nameWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                holder.boundItem?.extractedName = s?.toString().orEmpty()
            }
        }.also(holder.etName::addTextChangedListener)

        holder.qtyWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (holder.isUpdatingTotal) return
                val qtyStr = s?.toString()
                if (qtyStr.isNullOrEmpty()) return // Kullanıcı silerken çökmemesi için
                val qty = qtyStr.toIntOrNull()?.coerceAtLeast(1) ?: 1
                holder.boundItem?.extractedQuantity = qty
                val item = holder.boundItem
                if (item != null) {
                    val newTotal = qty * item.extractedPrice
                    item.extractedTotal = newTotal
                    holder.isUpdatingTotal = true
                    // Sadece metin gerçekten değiştiyse setText çağır, yoksa imleç başa zıplar
                    val formattedTotal = String.format(Locale.US, "%.2f", newTotal)
                    if (holder.etTotal.text.toString() != formattedTotal) {
                        holder.etTotal.setText(formattedTotal)
                    }
                    holder.isUpdatingTotal = false
                }
            }
        }.also(holder.etQty::addTextChangedListener)

        holder.priceWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (holder.isUpdatingTotal) return
                val priceStr = s?.toString()
                if (priceStr.isNullOrEmpty()) return
                val price = parseLocalizedNumber(priceStr)
                holder.boundItem?.extractedPrice = price
                val item = holder.boundItem
                if (item != null) {
                    val newTotal = item.extractedQuantity * price
                    item.extractedTotal = newTotal
                    holder.isUpdatingTotal = true
                    val formattedTotal = String.format(Locale.US, "%.2f", newTotal)
                    if (holder.etTotal.text.toString() != formattedTotal) {
                        holder.etTotal.setText(formattedTotal)
                    }
                    holder.isUpdatingTotal = false
                }
            }
        }.also(holder.etPrice::addTextChangedListener)

        holder.totalWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (holder.isUpdatingTotal) return
                val totalStr = s?.toString()
                if (totalStr.isNullOrEmpty()) return
                val total = parseLocalizedNumber(totalStr)
                holder.boundItem?.extractedTotal = total
                val item = holder.boundItem
                if (item != null && item.extractedQuantity > 0) {
                    val newPrice = total / item.extractedQuantity
                    item.extractedPrice = newPrice
                    holder.isUpdatingTotal = true
                    val formattedPrice = String.format(Locale.US, "%.2f", newPrice)
                    if (holder.etPrice.text.toString() != formattedPrice) {
                        holder.etPrice.setText(formattedPrice)
                    }
                    holder.isUpdatingTotal = false
                }
            }
        }.also(holder.etTotal::addTextChangedListener)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.clearWatchers()
        super.onViewRecycled(holder)
    }

    private fun parseLocalizedNumber(value: String): Double {
        val normalized = value.trim()
            .replace("TL", "", ignoreCase = true)
            .replace(" ", "")
        if (normalized.isEmpty()) return 0.0

        return if (normalized.contains(",") && normalized.contains(".")) {
            if (normalized.lastIndexOf(',') > normalized.lastIndexOf('.')) {
                normalized.replace(".", "").replace(",", ".").toDoubleOrNull() ?: 0.0
            } else {
                normalized.replace(",", "").toDoubleOrNull() ?: 0.0
            }
        } else if (normalized.contains(",")) {
            normalized.replace(",", ".").toDoubleOrNull() ?: 0.0
        } else {
            normalized.toDoubleOrNull() ?: 0.0
        }
    }

    override fun getItemCount(): Int = list.size
}
