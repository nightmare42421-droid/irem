package com.irem.takip.adapter

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.R
import com.irem.takip.databinding.ItemHareketBinding
import com.irem.takip.model.CariHareket
import com.irem.takip.ui.AlimFragment
import com.irem.takip.ui.SatisFragment
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

class HareketAdapter(
    private val list: MutableList<CariHareket>,
    private val onEdit: (CariHareket) -> Unit,
    private val onDelete: (CariHareket) -> Unit,
    private val onPdf: (CariHareket) -> Unit
) : RecyclerView.Adapter<HareketAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemHareketBinding) : RecyclerView.ViewHolder(binding.root)

    private fun Double.fmt(): String {
        val symbols = DecimalFormatSymbols(Locale("tr", "TR"))
        symbols.groupingSeparator = '.'
        symbols.decimalSeparator = ','
        return DecimalFormat("#,##0.00", symbols).format(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemHareketBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = list[position]
        
        // Null Safety Kontrolleri
        val tutar = item.signedTutar
        val aciklama = item.aciklama ?: ""
        val tur = item.tur ?: ""
        val docId = item.id ?: ""

        holder.binding.tvHareketAciklama.text = aciklama.ifEmpty { tur }
        holder.binding.tvHareketTarih.text = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(item.tarih))
        holder.binding.tvHareketTutar.text = "${abs(tutar).fmt()} TL"

        // Borç/Tahsilat Renk Arayüzü (tvHareketTur referansı kaldırıldı)
        if (tutar > 0) {
            holder.binding.tvHareketTutar.setTextColor(Color.parseColor("#E53935")) // Kırmızı (Borç)
        } else {
            holder.binding.tvHareketTutar.setTextColor(Color.parseColor("#2E7D32")) // Yeşil (Tahsilat)
        }

        // PDF Buton Görünürlüğü
        if (item.refId != null || docId.startsWith("SATIS_") || 
            docId.startsWith("TAHSILAT_") || 
            tur == "TAHSİLAT" || 
            tur == "BORÇ" || 
            docId.startsWith("BORC_")) {
            
            holder.binding.btnHareketPdf.visibility = View.VISIBLE
            holder.binding.btnHareketPdf.setOnClickListener { onPdf(item) }
        } else {
            holder.binding.btnHareketPdf.visibility = View.GONE
        }

        // Düzenleme İşlemleri
        holder.binding.btnHareketDuzenle.setOnClickListener {
            val activity = holder.itemView.context as? AppCompatActivity
            if (activity == null) {
                onEdit(item)
                return@setOnClickListener
            }

            val bundle = Bundle()
            val aciklamaLower = aciklama.lowercase(Locale("tr", "TR"))
            val turLower = tur.lowercase(Locale("tr", "TR"))

            if (docId.startsWith("SATIS_") || aciklamaLower.contains("satış") || turLower.contains("satis")) {
                val fragment = SatisFragment()
                val temizId = item.refId ?: docId.replace("SATIS_", "").replace("TAHSILAT_", "")
                bundle.putString("editSatisId", temizId)
                fragment.arguments = bundle
                activity.supportFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .addToBackStack(null)
                    .commit()
            } else if (docId.startsWith("ALIM_") || docId.startsWith("ALIS_") ||
                aciklamaLower.contains("alım") || aciklamaLower.contains("alış") || turLower.contains("alis")) {
                val fragment = AlimFragment()
                val temizId = item.refId ?: docId.replace("ALIM_", "").replace("ALIS_", "")
                bundle.putString("editAlimId", temizId)
                fragment.arguments = bundle
                activity.supportFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .addToBackStack(null)
                    .commit()
            } else {
                onEdit(item)
            }
        }

        holder.binding.btnHareketSil.setOnClickListener { onDelete(item) }
    }

    override fun getItemCount() = list.size

    fun updateList(newList: List<CariHareket>) {
        list.clear()
        list.addAll(newList)
        notifyDataSetChanged()
    }
}
