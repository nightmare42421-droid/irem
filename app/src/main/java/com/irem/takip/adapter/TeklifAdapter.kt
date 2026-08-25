package com.irem.takip.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.TextView
import com.irem.takip.R
import com.irem.takip.model.Teklif
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

class TeklifAdapter(
    private var teklifListesi: List<Teklif>,
    private val onOnayla: (Teklif) -> Unit,
    private val onReddet: (Teklif) -> Unit,
    private val onSil: (Teklif) -> Unit,
    private val onGoruntule: (Teklif) -> Unit
) : BaseAdapter() {

    private val nf = NumberFormat.getCurrencyInstance(Locale("tr", "TR"))
    private val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))

    override fun getCount() = teklifListesi.size
    override fun getItem(p0: Int) = teklifListesi[p0]
    override fun getItemId(p0: Int) = p0.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: LayoutInflater.from(parent?.context)
            .inflate(R.layout.item_teklif, parent, false)

        val teklif = teklifListesi[position]

        val tvCariAd = view.findViewById<TextView>(R.id.tvTeklifCariAd)
        val tvTarih = view.findViewById<TextView>(R.id.tvTeklifTarih)
        val tvTutar = view.findViewById<TextView>(R.id.tvTeklifTutar)
        val tvDurum = view.findViewById<TextView>(R.id.tvTeklifDurum)
        val tvTip = view.findViewById<TextView>(R.id.tvTeklifTip)
        val btnOnayla = view.findViewById<Button>(R.id.btnTeklifOnayla)
        val btnReddet = view.findViewById<Button>(R.id.btnTeklifReddet)
        val btnSil = view.findViewById<Button>(R.id.btnTeklifSil)
        val btnGoruntule = view.findViewById<Button>(R.id.btnTeklifGoruntule)

        tvCariAd.text = teklif.cariAd
        tvTarih.text = sdf.format(Date(teklif.tarih))
        tvTutar.text = nf.format(teklif.genelToplam)
        tvTip.text = if (teklif.teklifTipi == "SATIS") "Satış" else "Alım"

        // Durum rengi
        when (teklif.durum) {
            "BEKLEMEDE" -> {
                tvDurum.text = "Bekliyor"
                tvDurum.setTextColor(Color.parseColor("#FF9800"))
                btnOnayla.visibility = View.VISIBLE
                btnReddet.visibility = View.VISIBLE
            }
            "ONAYLANDI" -> {
                tvDurum.text = "Onaylandı"
                tvDurum.setTextColor(Color.parseColor("#4CAF50"))
                btnOnayla.visibility = View.GONE
                btnReddet.visibility = View.GONE
            }
            "REDDEDILDI" -> {
                tvDurum.text = "Reddedildi"
                tvDurum.setTextColor(Color.parseColor("#F44336"))
                btnOnayla.visibility = View.GONE
                btnReddet.visibility = View.GONE
            }
        }

        btnOnayla.setOnClickListener { onOnayla(teklif) }
        btnReddet.setOnClickListener { onReddet(teklif) }
        btnSil.setOnClickListener { onSil(teklif) }
        btnGoruntule.setOnClickListener { onGoruntule(teklif) }

        return view
    }

    fun updateList(yeniListe: List<Teklif>) {
        teklifListesi = yeniListe
        notifyDataSetChanged()
    }
}
