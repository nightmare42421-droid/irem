package com.irem.takip.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.TextView
import com.irem.takip.R
import com.irem.takip.model.CekSenet
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

class CekSenetAdapter(
    private var liste: List<CekSenet>,
    private val onDetay: (CekSenet) -> Unit,
    private val onDurumDegistir: (CekSenet) -> Unit,
    private val onSil: (CekSenet) -> Unit
) : BaseAdapter() {

    private val nf = NumberFormat.getCurrencyInstance(Locale("tr", "TR"))
    private val sdf = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR"))

    override fun getCount() = liste.size
    override fun getItem(position: Int) = liste[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: LayoutInflater.from(parent?.context)
            .inflate(R.layout.item_cek_senet, parent, false)

        val item = liste[position]

        val tvTip = view.findViewById<TextView>(R.id.tvCekSenetTip)
        val tvCariAd = view.findViewById<TextView>(R.id.tvCekSenetCariAd)
        val tvSeriNo = view.findViewById<TextView>(R.id.tvCekSenetSeriNo)
        val tvTutar = view.findViewById<TextView>(R.id.tvCekSenetTutar)
        val tvVadeTarihi = view.findViewById<TextView>(R.id.tvCekSenetVadeTarihi)
        val tvDurum = view.findViewById<TextView>(R.id.tvCekSenetDurum)
        val tvBanka = view.findViewById<TextView>(R.id.tvCekSenetBanka)
        val btnDetay = view.findViewById<Button>(R.id.btnCekSenetDetay)
        val btnDurum = view.findViewById<Button>(R.id.btnCekSenetDurum)
        val btnSil = view.findViewById<Button>(R.id.btnCekSenetSil)

        // Tip ve Yön (null olabilecek alanlar için güvenli varsayılanlar)
        val isAlacak = item.isAlacak ?: true
        val tipText = if (item.tip == "CEK") "Çek" else "Senet"
        val yonText = if (isAlacak) "Alacak" else "Borç"
        tvTip.text = "$tipText ($yonText)"
        tvTip.setTextColor(if (isAlacak) Color.parseColor("#4CAF50") else Color.parseColor("#F44336"))

        tvCariAd.text = item.cariAd ?: ""
        tvSeriNo.text = "Seri: ${item.seriNo ?: ""}"
        tvTutar.text = nf.format(item.tutar ?: 0.0)

        val vade = item.vadetarihi
        tvVadeTarihi.text = if (vade == null || vade == 0L) "Vade: -" else "Vade: ${sdf.format(Date(vade))}"

        tvBanka.text = item.bankaAdi ?: ""

        // Durum
        when (item.durum) {
            "PORTFOYDE" -> {
                tvDurum.text = "Portföyde"
                tvDurum.setTextColor(Color.parseColor("#FF9800"))
            }
            "BANKADA" -> {
                tvDurum.text = "Bankada"
                tvDurum.setTextColor(Color.parseColor("#2196F3"))
            }
            "TAHSIL_EDILDI" -> {
                tvDurum.text = "Tahsil Edildi"
                tvDurum.setTextColor(Color.parseColor("#4CAF50"))
            }
            "IADE" -> {
                tvDurum.text = "İade"
                tvDurum.setTextColor(Color.parseColor("#9E9E9E"))
            }
            "CIRODA" -> {
                tvDurum.text = "Ciroda"
                tvDurum.setTextColor(Color.parseColor("#9C27B0"))
            }
            "KARSILIKISIZ" -> {
                tvDurum.text = "Karşılıksız"
                tvDurum.setTextColor(Color.parseColor("#F44336"))
            }
            else -> {
                tvDurum.text = "-"
                tvDurum.setTextColor(Color.parseColor("#9E9E9E"))
            }
        }

        btnDetay.setOnClickListener { onDetay(item) }
        btnDurum.setOnClickListener { onDurumDegistir(item) }
        btnSil.setOnClickListener { onSil(item) }

        return view
    }

    fun updateList(yeniListe: List<CekSenet>) {
        liste = yeniListe
        notifyDataSetChanged()
    }
}
