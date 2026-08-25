package com.irem.takip.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.databinding.ItemProductBinding
import com.irem.takip.model.Product
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ProductAdapter(
    private var list: MutableList<Product>,
    private val onEdit: (Product) -> Unit,
    private val onDelete: (Product) -> Unit
) : RecyclerView.Adapter<ProductAdapter.VH>() {

    private val db = SupabaseDataStore.getInstance()

    inner class VH(val b: ItemProductBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemProductBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(h: VH, pos: Int) {
        val p = list[pos]
        h.b.tvProductName.text = p.name
        h.b.tvProductStock.text = "Merkez: ${p.centerStock}  |  Araç: ${p.vehicleStock}"
        h.b.tvProductPrice.text = "%.2f TL".format(p.salePrice)
        h.b.tvProductStock.setTextColor(if (p.centerStock < 0 || p.vehicleStock < 0) Color.RED else Color.parseColor("#6B7A99"))
        
        // Favori butonu
        h.b.btnFavorite.text = if (p.isFavorite) "⭐" else "☆"
        h.b.btnFavorite.setOnClickListener {
            db.collection("Products").document(p.id).update("isFavorite", !p.isFavorite)
        }
        
        h.b.btnEdit.setOnClickListener { onEdit(p) }
        h.b.btnDelete.setOnClickListener { onDelete(p) }
        
        // Detay kutusunu açma/kapama mantığı
        h.itemView.setOnClickListener {
            if (h.b.llSupplierDetails.visibility == View.VISIBLE) {
                h.b.llSupplierDetails.visibility = View.GONE
            } else {
                h.b.llSupplierDetails.visibility = View.VISIBLE
                renderSupplierDetails(h.b, p)
            }
        }
    }
    
    private fun renderSupplierDetails(b: ItemProductBinding, p: Product) {
        b.llSupplierPrices.removeAllViews()
        if (p.tedarikciFiyatlari.isEmpty()) {
            val tv = TextView(b.root.context).apply {
                text = "Kayıtlı tedarikçi fiyatı yok."
                textSize = 11f
            }
            b.llSupplierPrices.addView(tv)
        } else {
            p.tedarikciFiyatlari.forEachIndexed { index, tf ->
                val row = LinearLayout(b.root.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 4, 0, 4)
                }
                
                val tvName = TextView(b.root.context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    text = "Alım ${index + 1} — ${tf.tedarikciAd}:"
                    textSize = 12f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }
                
                val tvPrice = TextView(b.root.context).apply {
                    text = "%.2f TL".format(tf.fiyat)
                    textSize = 12f
                }
                
                row.addView(tvName)
                row.addView(tvPrice)
                b.llSupplierPrices.addView(row)
            }
        }
        
        b.tvRecentPurchases.text = "Son alım işlemleri yükleniyor..."
        
        // Coroutine başlatarak cache'den alımları çekip ürüne ait olanları filtrele
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            try {
                val alimlarListesi = com.irem.takip.data.repository.OfflineSyncManager.getCollection("alimlar")
                    .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<com.irem.takip.model.Satis>(it) }
                    .filter { alim -> alim.urunler.any { u -> u.productId == p.id } }
                    .sortedByDescending { it.tarih }
                    .take(10)
                
                if (alimlarListesi.isEmpty()) {
                    b.tvRecentPurchases.text = "Bu ürüne ait geçmiş alım bulunamadı."
                } else {
                    val sb = StringBuilder()
                    val df = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
                    alimlarListesi.forEach { alim ->
                        val u = alim.urunler.find { it.productId == p.id }
                        if (u != null) {
                            sb.append("• ${df.format(java.util.Date(alim.tarih))} — ${alim.cariAd}\n")
                            sb.append("  ${u.adet} Adet x %.2f TL\n".format(u.birimFiyat))
                        }
                    }
                    b.tvRecentPurchases.text = sb.toString().trimEnd()
                }
            } catch (e: Exception) {
                b.tvRecentPurchases.text = "Geçmiş alımlar yüklenemedi."
            }
        }
    }

    override fun getItemCount() = list.size

    fun updateList(newList: List<Product>) {
        list.clear(); list.addAll(newList); notifyDataSetChanged()
    }
}
