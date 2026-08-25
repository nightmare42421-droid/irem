package com.irem.takip.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.TextView
import com.irem.takip.R
import com.irem.takip.model.TeklifDetay
import java.text.NumberFormat
import java.util.*

class SepetAdapter(
    private var liste: MutableList<TeklifDetay>,
    private val onSil: (Int) -> Unit
) : BaseAdapter() {

    private val nf = NumberFormat.getCurrencyInstance(Locale("tr", "TR"))

    override fun getCount() = liste.size
    override fun getItem(position: Int) = liste[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: LayoutInflater.from(parent?.context)
            .inflate(R.layout.item_sepet, parent, false)

        val item = liste[position]

        val tvUrunAd = view.findViewById<TextView>(R.id.tvSepetUrunAd)
        val tvMiktar = view.findViewById<TextView>(R.id.tvSepetMiktar)
        val tvTutar = view.findViewById<TextView>(R.id.tvSepetTutar)
        val btnSil = view.findViewById<Button>(R.id.btnSepetSil)

        tvUrunAd.text = item.urunAd
        tvMiktar.text = "${item.adet} x ${nf.format(item.birimFiyat)}"
        tvTutar.text = nf.format(item.satirToplam)

        btnSil.setOnClickListener { onSil(position) }

        return view
    }

    fun updateList(yeniListe: MutableList<TeklifDetay>) {
        liste = yeniListe
        notifyDataSetChanged()
    }
}
