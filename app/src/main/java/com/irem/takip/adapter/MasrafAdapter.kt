package com.irem.takip.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.R
import com.irem.takip.model.Masraf
import java.text.SimpleDateFormat
import java.util.Locale

class MasrafAdapter(
    private val masraflar: List<Masraf>,
    private val onClick: (Masraf) -> Unit,
    private val onDelete: (Masraf) -> Unit
) : RecyclerView.Adapter<MasrafAdapter.MasrafViewHolder>() {

    private val dbFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val displayFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

    inner class MasrafViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvBaslik: TextView = view.findViewById(R.id.tvMasrafBaslik)
        val tvTutar: TextView = view.findViewById(R.id.tvMasrafTutar)
        val tvTarih: TextView = view.findViewById(R.id.tvMasrafTarih)
        val tvAciklama: TextView = view.findViewById(R.id.tvMasrafAciklama)
        val btnSil: ImageButton = view.findViewById(R.id.btnMasrafSil)

        init {
            view.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    onClick(masraflar[position])
                }
            }
            btnSil.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    onDelete(masraflar[position])
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MasrafViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_masraf, parent, false)
        return MasrafViewHolder(view)
    }

    override fun onBindViewHolder(holder: MasrafViewHolder, position: Int) {
        val masraf = masraflar[position]
        holder.tvBaslik.text = masraf.baslik
        holder.tvTutar.text = String.format(Locale.US, "%.2f ₺", masraf.tutar)
        
        try {
            val dateStr = masraf.tarih.substringBefore(" ").substringBefore("T")
            val date = dbFormat.parse(dateStr)
            holder.tvTarih.text = date?.let { displayFormat.format(it) } ?: dateStr
        } catch (e: Exception) {
            holder.tvTarih.text = masraf.tarih
        }

        if (masraf.aciklama.isNotBlank()) {
            holder.tvAciklama.visibility = View.VISIBLE
            holder.tvAciklama.text = masraf.aciklama
        } else {
            holder.tvAciklama.visibility = View.GONE
        }
    }

    override fun getItemCount() = masraflar.size
}
