package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.FiscalYearManager
import com.irem.takip.MainActivity
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.TeklifAdapter
import com.irem.takip.databinding.FragmentTekliflerBinding
import com.irem.takip.model.Teklif
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*

class TekliflerFragment : Fragment(R.layout.fragment_teklifler) {

    private var _binding: FragmentTekliflerBinding? = null
    private val binding get() = _binding!!

    private val db = SupabaseDataStore.getInstance()
    private lateinit var teklifAdapter: TeklifAdapter
    private var tumTeklifler = mutableListOf<Teklif>()
    private var aktifFiltre = "TUMU"

    // Bozuk/eksik alanlı satırları tolere eden, bilinmeyen alanları yok sayan JSON parser
    private val gevsekJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    companion object {
        private const val TAG = "TekliflerFragment"
    }

    private fun Double.fmt(): String {
        val symbols = DecimalFormatSymbols(Locale("tr", "TR"))
        symbols.groupingSeparator = '.'
        symbols.decimalSeparator = ','
        return DecimalFormat("#,##0.00", symbols).format(this)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentTekliflerBinding.bind(view)

        teklifAdapter = TeklifAdapter(
            emptyList(),
            onOnayla = { teklif -> onaylaTeklif(teklif) },
            onReddet = { teklif -> reddetTeklif(teklif) },
            onSil = { teklif -> silTeklif(teklif) },
            onGoruntule = { teklif -> goruntuleTeklif(teklif) }
        )

        binding.lvTeklifler.adapter = teklifAdapter

        // Liste elemanına uzun basıldığında Teklif Düzenleme ekranını açar
        binding.lvTeklifler.setOnItemLongClickListener { _, _, position, _ ->
            val secilenTeklif = teklifAdapter.getItem(position) as? Teklif
            if (secilenTeklif != null) {
                teklifDuzenle(secilenTeklif)
                true
            } else {
                false
            }
        }

        binding.btnYeniTeklif.setOnClickListener {
            (requireActivity() as MainActivity).loadFragment(TeklifOlusturFragment(), "Yeni Teklif")
        }

        binding.btnFiltreTumu.setOnClickListener { aktifFiltre = "TUMU"; filtreUygula() }
        binding.btnFiltreBekleyen.setOnClickListener { aktifFiltre = "BEKLEMEDE"; filtreUygula() }
        binding.btnFiltreOnaylanan.setOnClickListener { aktifFiltre = "ONAYLANDI"; filtreUygula() }
        binding.btnFiltreReddedilen.setOnClickListener { aktifFiltre = "REDDEDILDI"; filtreUygula() }

        // Okuma Supabase üzerinden gerçekleştiriliyor
        teklifleriYukleFromSupabase()
    }

    // ==========================================
    // 1. SUPABASE'DEN OKUMA KISMI
    // ==========================================

    private fun teklifleriYukleFromSupabase() {
        lifecycleScope.launch {
            try {
                val res = SupabaseClientProvider.client.postgrest["teklifler"].select {
                    filter { eq("yil", FiscalYearManager.activeYear) }
                    order("tarih", order = Order.DESCENDING)
                }
                val jsonDizi = gevsekJson.parseToJsonElement(res.data).jsonArray
                val tmpList = mutableListOf<Teklif>()
                var hataliSayisi = 0
                jsonDizi.forEach { eleman ->
                    try {
                        tmpList.add(gevsekJson.decodeFromJsonElement<Teklif>(eleman))
                    } catch (e: Exception) {
                        hataliSayisi++
                        Log.e(TAG, "Bozuk teklif satırı atlandı: $eleman", e)
                    }
                }
                if (hataliSayisi > 0) {
                    launch(kotlinx.coroutines.Dispatchers.Main) {
                        Toast.makeText(context, "$hataliSayisi bozuk kayıt atlandı", Toast.LENGTH_LONG).show()
                    }
                }
                val basariliListe = tmpList.filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch

                tumTeklifler.clear()
                tumTeklifler.addAll(basariliListe)
                filtreUygula()

            } catch (e: Exception) {
                Log.e(TAG, "Supabase Teklifler Yükleme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Teklifler yüklenemedi: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun filtreUygula() {
        val filtreliListe = if (aktifFiltre == "TUMU") {
            tumTeklifler
        } else {
            tumTeklifler.filter { it.durum == aktifFiltre }
        }
        teklifAdapter.updateList(filtreliListe)
    }

    // ==========================================
    // 2. ÇİFT YAZMA / GÜNCELLEME / SİLME KISMI
    // ==========================================

    private fun teklifDuzenle(teklif: Teklif) {
        val fragment = TeklifOlusturFragment().apply {
            arguments = Bundle().apply {
                putString("teklifId", teklif.id)
                putSerializable("teklif", teklif)
            }
        }
        (requireActivity() as MainActivity).loadFragment(fragment, "Teklifi Düzenle")
    }

    private fun onaylaTeklif(teklif: Teklif) {
        AlertDialog.Builder(requireContext())
            .setTitle("Teklifi Onayla")
            .setMessage("${teklif.cariAd} için teklif onaylanacak.")
            .setPositiveButton("Onayla") { _, _ ->
                durumGuncelleRepository(teklif, "ONAYLANDI")
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun reddetTeklif(teklif: Teklif) {
        AlertDialog.Builder(requireContext())
            .setTitle("Teklifi Reddet")
            .setMessage("${teklif.cariAd} için teklif reddedilecek.")
            .setPositiveButton("Reddet") { _, _ ->
                durumGuncelleRepository(teklif, "REDDEDILDI")
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun durumGuncelleRepository(teklif: Teklif, yeniDurum: String) {
        lifecycleScope.launch {
            try {
                val map = mapOf("durum" to yeniDurum)
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("teklifler").document(teklif.id).update(map).await()
                

                if (_binding != null) {
                    Toast.makeText(context, "Teklif durumu güncellendi: $yeniDurum", Toast.LENGTH_SHORT).show()
                    teklifleriYukleFromSupabase()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Teklif Durum Güncelleme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Güncelleme hatası: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun silTeklif(teklif: Teklif) {
        AlertDialog.Builder(requireContext())
            .setTitle("Teklifi Sil")
            .setMessage("${teklif.cariAd} için teklif silinecek.")
            .setPositiveButton("Sil") { _, _ ->
                teklifSilRepository(teklif)
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun teklifSilRepository(teklif: Teklif) {
        lifecycleScope.launch {
            try {
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("teklifler").document(teklif.id).delete().await()
                

                if (_binding != null) {
                    Toast.makeText(context, "Teklif silindi", Toast.LENGTH_SHORT).show()
                    teklifleriYukleFromSupabase()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Teklif Silme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Silme hatası: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ==========================================
    // 3. GÖRÜNTÜLEME VE PDF İŞLEMLERİ
    // ==========================================

    private fun goruntuleTeklif(teklif: Teklif) {
        val secenekler = arrayOf("Normal PDF (A4)", "Termal PDF (80mm)", "Sadece Detayları Gör", "Teklifi Düzenle")
        AlertDialog.Builder(requireContext())
            .setTitle("Teklif İşlemi")
            .setItems(secenekler) { _, which ->
                when (which) {
                    0 -> pdfUret(teklif, false)
                    1 -> pdfUret(teklif, true)
                    2 -> detayGoster(teklif)
                    3 -> teklifDuzenle(teklif)
                }
            }.show()
    }

    private fun detayGoster(teklif: Teklif) {
        val mesaj = buildString {
            append("Cari: ${teklif.cariAd}\n")
            append("Tip: ${if (teklif.teklifTipi == "SATIS") "Satış" else "Alım"}\n")
            append("Durum: ${teklif.durum}\n")
            append("Toplam: ${teklif.genelToplam.fmt()} TL\n\n")
            append("Ürünler:\n")
            teklif.urunler.forEach { detay ->
                append("- ${detay.urunAd}: ${detay.adet} x ${detay.birimFiyat.fmt()} TL\n")
            }
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Teklif Detayı")
            .setMessage(mesaj)
            .setPositiveButton("Tamam", null)
            .setNeutralButton("Düzenle") { _, _ ->
                teklifDuzenle(teklif)
            }
            .show()
    }

    private fun pdfUret(t: Teklif, isTermal: Boolean) {
        val pageWidth = if (isTermal) 226 else 595
        val urunSatirBoyu = if (t.urunler.any { it.iskontoTutar > 0 }) 85 else 60
        val altBilgiBoyu = if (isTermal) 350 else 500
        val pageHeight = if (isTermal) (t.urunler.size * urunSatirBoyu) + altBilgiBoyu else 842

        val pdf = PdfDocument()
        val paint = Paint()

        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
            val canvas = page.canvas
            var yPos = 40f

            paint.isFakeBoldText = true
            paint.textSize = if (isTermal) 18f else 20f
            val baslik = if (t.teklifTipi == "SATIS") "SATIŞ TEKLİF FORMU" else "SATIN ALMA TALEBİ"
            canvas.drawText(baslik, (pageWidth - paint.measureText(baslik)) / 2, yPos, paint)

            yPos += 35f
            paint.textSize = if (isTermal) 11f else 12f
            paint.isFakeBoldText = false
            canvas.drawText("Müşteri: ${t.cariAd}", 10f, yPos, paint)
            yPos += 20f
            canvas.drawText("Tarih: ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR")).format(Date(t.tarih))}", 10f, yPos, paint)
            yPos += 20f
            canvas.drawText("Geçerlilik: ${SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR")).format(Date(t.gecerlilikTarih))}", 10f, yPos, paint)

            yPos += 15f
            canvas.drawLine(5f, yPos, (pageWidth - 5).toFloat(), yPos, paint)
            yPos += 25f

            t.urunler.forEach { item ->
                paint.isFakeBoldText = true
                paint.textSize = if (isTermal) 11f else 12f
                val urunAdi = if (isTermal && item.urunAd.length > 25) item.urunAd.take(23) + ".." else item.urunAd
                canvas.drawText(urunAdi, 10f, yPos, paint)

                val brutSatirTutar = (item.birimFiyat * item.adet).fmt() + " TL"
                canvas.drawText(brutSatirTutar, (pageWidth - paint.measureText(brutSatirTutar) - 10), yPos, paint)

                yPos += 18f
                paint.isFakeBoldText = false
                paint.textSize = if (isTermal) 10f else 11f
                canvas.drawText("${item.adet} Ad. x ${item.birimFiyat.fmt()} TL", 20f, yPos, paint)
                if (item.iskontoTutar > 0) {
                    yPos += 16f
                    paint.textSize = 9f
                    canvas.drawText("İsk.%${item.iskontoOran.toInt()}: -${item.iskontoTutar.fmt()} TL", 20f, yPos, paint)
                }
                yPos += 25f
            }

            yPos += 5f
            canvas.drawLine(if (isTermal) 10f else 300f, yPos, (pageWidth - 10).toFloat(), yPos, paint)
            yPos += 30f

            val xLabel = if (isTermal) 10f else 320f

            val brütToplam = t.urunler.sumOf { it.birimFiyat * it.adet }
            canvas.drawText("Ürün Toplamı:", xLabel, yPos, paint)
            val brutStr = "${brütToplam.fmt()} TL"
            canvas.drawText(brutStr, (pageWidth - paint.measureText(brutStr) - 10), yPos, paint)

            val satirIskToplami = t.urunler.sumOf { it.iskontoTutar }
            if (satirIskToplami > 0) {
                yPos += 22f
                canvas.drawText("İskonto:", xLabel, yPos, paint)
                val iskStr = "-${satirIskToplami.fmt()} TL"
                canvas.drawText(iskStr, (pageWidth - paint.measureText(iskStr) - 10), yPos, paint)
            }

            if (t.kdvOran > 0) {
                yPos += 22f
                canvas.drawText("KDV %${t.kdvOran.toInt()}:", xLabel, yPos, paint)
                val kdvStr = "+${t.kdvTutar.fmt()} TL"
                canvas.drawText(kdvStr, (pageWidth - paint.measureText(kdvStr) - 10), yPos, paint)
            }

            yPos += 35f
            paint.isFakeBoldText = true
            paint.textSize = if (isTermal) 13f else 15f
            canvas.drawText("GENEL TOPLAM:", xLabel, yPos, paint)
            val genTopStr = "${t.genelToplam.fmt()} TL"
            canvas.drawText(genTopStr, (pageWidth - paint.measureText(genTopStr) - 10), yPos, paint)

            if (t.notlar.isNotEmpty()) {
                yPos += 40f
                paint.isFakeBoldText = false
                paint.textSize = 10f
                canvas.drawText("Notlar: ${t.notlar}", 10f, yPos, paint)
            }

            pdf.finishPage(page)

            val file = File(requireContext().cacheDir, "Teklif_${System.currentTimeMillis()}.pdf")
            pdf.writeTo(FileOutputStream(file))
            pdf.close()

            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            startActivity(
                Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Teklifi Paylaş")
            )
        } catch (e: Exception) {
            Log.e(TAG, "PDF Oluşturma Hatası", e)
            try { pdf.close() } catch (_: Exception) {}
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
