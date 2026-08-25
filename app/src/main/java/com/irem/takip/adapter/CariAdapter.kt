package com.irem.takip.adapter

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.databinding.ItemCariBinding
import com.irem.takip.model.Cari

class CariAdapter(
    private var list: MutableList<Cari>,
    private val onClick: (Cari) -> Unit,
    private val onEdit: (Cari) -> Unit,
    private val onDelete: (Cari) -> Unit
) : RecyclerView.Adapter<CariAdapter.VH>() {

    inner class VH(val b: ItemCariBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemCariBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(h: VH, pos: Int) {
        val c = list[pos]
        h.b.tvCariAd.text = c.name
        h.b.tvCariGrup.text = if (c.groupName.isNotEmpty()) c.groupName else c.type
        h.b.tvCariBakiye.text = "%.2f TL".format(c.balance)
        h.b.tvCariBakiye.setTextColor(when {
            c.balance < 0 -> Color.parseColor("#E53935")
            c.balance > 0 -> Color.parseColor("#2E7D32")
            else -> Color.GRAY
        })
        h.b.root.setOnClickListener { onClick(c) }
        h.b.btnEditCari.setOnClickListener { onEdit(c) }
        h.b.btnDeleteCari.setOnClickListener { onDelete(c) }

        // WhatsApp butonu
        if (c.phone.isNotEmpty()) {
            h.b.btnWhatsapp.visibility = android.view.View.VISIBLE
            h.b.btnWhatsapp.setOnClickListener {
                val numara = c.phone.replace("[^0-9]".toRegex(), "")
                val turNumara = when {
                    numara.startsWith("90") -> numara
                    numara.startsWith("0") -> "90${numara.substring(1)}"
                    else -> "90$numara"
                }
                it.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$turNumara")))
            }
        } else {
            h.b.btnWhatsapp.visibility = android.view.View.GONE
        }
    }

    override fun getItemCount() = list.size

    fun updateList(newList: List<Cari>) {
        list.clear(); list.addAll(newList); notifyDataSetChanged()
    }
}
