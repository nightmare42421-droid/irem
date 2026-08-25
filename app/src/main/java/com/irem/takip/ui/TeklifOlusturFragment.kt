package com.irem.takip.ui

import com.irem.takip.FiscalYearManager

import io.github.jan.supabase.postgrest.postgrest

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.MainActivity
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.SepetAdapter
import com.irem.takip.databinding.FragmentTeklifOlusturBinding
import com.irem.takip.model.Cari
import com.irem.takip.model.Product
import com.irem.takip.model.Teklif
import com.irem.takip.model.TeklifDetay
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

class TeklifOlusturFragment : Fragment(R.layout.fragment_teklif_olustur) {

    private var _binding: FragmentTeklifOlusturBinding? = null
    private val binding get() = _binding!!

    private val db = SupabaseDataStore.getInstance()
    private val sepetListesi = mutableListOf<TeklifDetay>()
    private lateinit var sepetAdapter: SepetAdapter
    
    private var secilenCariId = ""
    private var secilenUrunId = ""
    private val cariListesi = mutableListOf<Cari>()
    private val urunListesi = mutableListOf<Product>()

    // DÜZENLEME MODU İÇİN
    private var duzenlenenTeklifId: String? = null
    private var duzenlemeModu = false

    private val nf = NumberFormat.getCurrencyInstance(Locale("tr", "TR"))
    private val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))

    companion object {
        private const val TAG = "TeklifOlusturFragment"
    }

    private fun Double.fmt(): String {
        val symbols = DecimalFormatSymbols(Locale("tr", "TR"))
        symbols.groupingSeparator = '.'
        symbols.decimalSeparator = ','
        return DecimalFormat("#,##0.00", symbols).format(this)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentTeklifOlusturBinding.bind(view)

        // Teklif Tipi Spinner Yükleme
        ArrayAdapter.createFromResource(
            requireContext(),
            R.array.teklif_tipleri,
            android.R.layout.simple_spinner_item
        ).also { adapter ->
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            binding.spTeklifTipi.adapter = adapter
        }

        binding.tvTeklifTarih.text = sdf.format(Date())

        // Sepet Adapter Kurulumu
        sepetAdapter = SepetAdapter(sepetListesi) { position ->
            if (position in sepetListesi.indices) {
                sepetListesi.removeAt(position)
                sepetAdapter.updateList(sepetListesi)
                toplamGuncelle()
            }
        }
        binding.lvTeklifUrunler.adapter = sepetAdapter

        // Supabase'den Cari ve Ürünleri Yükle
        cariYukleFromSupabase()
        urunYukleFromSupabase()

        // DÜZENLEME MODU KONTROLÜ (API 33+ Uyumlu Güvenli Deserialization)
        val gelenTeklif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arguments?.getSerializable("teklif", Teklif::class.java)
        } else {
            @Suppress("DEPRECATION")
            arguments?.getSerializable("teklif") as? Teklif
        }
        val gelenTeklifId = arguments?.getString("teklifId")

        if (gelenTeklif != null && !gelenTeklifId.isNullOrEmpty()) {
            duzenlemeModu = true
            duzenlenenTeklifId = gelenTeklifId
            formuTeklifileDoldur(gelenTeklif)
            binding.btnTeklifKaydet.text = "GÜNCELLE"
        }

        // KDV Değiştiğinde Toplamı Güncelle
        binding.etTeklifKdvOran.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { toplamGuncelle() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        // Sepete Ürün Ekleme
        binding.btnTeklifUrunEkle.setOnClickListener {
            val urunText = binding.acTeklifUrun.text.toString().trim()
            val adet = binding.etTeklifAdet.text.toString().toIntOrNull() ?: 0
            val fiyat = binding.etTeklifFiyat.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
            val iskontoOran = binding.etTeklifIskonto.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0

            if (urunText.isNotEmpty() && adet > 0 && fiyat > 0) {
                val brut = adet * fiyat
                val iskontoTutar = brut * (iskontoOran / 100.0)
                val satirToplam = brut - iskontoTutar

                // DÜZELTME: Model nesnesini alan isimleriyle oluşturuyoruz.
                val yeniDetay = TeklifDetay(
                    productId = secilenUrunId,
                    urunAd = urunText,
                    adet = adet,
                    birimFiyat = fiyat,
                    iskontoOran = iskontoOran,
                    iskontoTutar = iskontoTutar,
                    satirToplam = satirToplam
                )

                sepetListesi.add(yeniDetay)
                sepetAdapter.updateList(sepetListesi)
                toplamGuncelle()

                // Form temizleme
                binding.acTeklifUrun.text.clear()
                binding.etTeklifAdet.text.clear()
                binding.etTeklifFiyat.text.clear()
                binding.etTeklifIskonto.text.clear()
                secilenUrunId = ""
            } else {
                Toast.makeText(context, "Lütfen geçerli ürün, adet ve fiyat girin", Toast.LENGTH_SHORT).show()
            }
        }

        // Teklif Kaydetme (Dual-Write)
        binding.btnTeklifKaydet.setOnClickListener {
            val cariAd = binding.acTeklifCari.text.toString().trim()

            if (cariAd.isEmpty() || sepetListesi.isEmpty()) {
                Toast.makeText(context, "Lütfen bir cari seçin ve en az bir ürün ekleyin", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (duzenlemeModu) {
                teklifGuncelleRepository()
            } else {
                teklifKaydetRepository()
            }
        }
    }

    // ==========================================
    // 0. DÜZENLEME MODU: FORMU MEVCUT TEKLİFLE DOLDUR
    // ==========================================

    private fun formuTeklifileDoldur(t: Teklif) {
        secilenCariId = t.cariId
        binding.acTeklifCari.setText(t.cariAd, false)

        binding.spTeklifTipi.setSelection(if (t.teklifTipi == "SATIS") 0 else 1)

        binding.etTeklifKdvOran.setText(if (t.kdvOran > 0) t.kdvOran.toString() else "")
        binding.etTeklifAciklama.setText(t.notlar)

        binding.tvTeklifTarih.text = sdf.format(Date(t.tarih))

        sepetListesi.clear()
        sepetListesi.addAll(t.urunler)
        sepetAdapter.updateList(sepetListesi)

        toplamGuncelle()
    }

    // ==========================================
    // 1. SUPABASE'DEN VERİ OKUMA (CARİ & ÜRÜN)
    // ==========================================

    private fun cariYukleFromSupabase() {
        lifecycleScope.launch {
            try {
                val cariler = SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                    .filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch

                cariListesi.clear()
                cariListesi.addAll(cariler)

                val cariAdlari = cariler.map { it.name }
                val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, cariAdlari)
                binding.acTeklifCari.setAdapter(adapter)

                binding.acTeklifCari.setOnItemClickListener { _, _, position, _ ->
                    val secilenAd = adapter.getItem(position) ?: ""
                    val eslesenCari = cariListesi.find { it.name == secilenAd }
                    secilenCariId = eslesenCari?.id ?: ""
                }
            } catch (e: Exception) {
                Log.e(TAG, "Supabase Cari Yükleme Hatası", e)
            }
        }
    }

    private fun urunYukleFromSupabase() {
        lifecycleScope.launch {
            try {
                val urunler = SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                    .filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch

                urunListesi.clear()
                urunListesi.addAll(urunler)

                val urunAdlari = urunler.map { it.name }
                val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, urunAdlari)
                binding.acTeklifUrun.setAdapter(adapter)

                binding.acTeklifUrun.setOnItemClickListener { _, _, position, _ ->
                    val secilenAd = adapter.getItem(position) ?: ""
                    val eslesenUrun = urunListesi.find { it.name == secilenAd }
                    secilenUrunId = eslesenUrun?.id ?: ""
                    if (eslesenUrun != null && eslesenUrun.salePrice > 0) {
                        binding.etTeklifFiyat.setText(eslesenUrun.salePrice.toString())
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Supabase Ürün Yükleme Hatası", e)
            }
        }
    }

    // ==========================================
    // 2. TEKLİF KAYDETME / GÜNCELLEME (DUAL-WRITE)
    // ==========================================

    private fun teklifKaydetRepository() {
        lifecycleScope.launch {
            try {
                val araToplam = sepetListesi.sumOf { it.satirToplam }
                val kdvOran = binding.etTeklifKdvOran.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                val kdvTutar = araToplam * (kdvOran / 100.0)
                val genelToplam = araToplam + kdvTutar

                val yeniId = UUID.randomUUID().toString()

                val teklif = Teklif(
                    id = yeniId,
                    cariId = secilenCariId,
                    cariAd = binding.acTeklifCari.text.toString().trim(),
                    tarih = FiscalYearManager.defaultDateMillis(),
                    gecerlilikTarih = FiscalYearManager.defaultDateMillis() + (7 * 24 * 60 * 60 * 1000L),
                    teklifTipi = if (binding.spTeklifTipi.selectedItemPosition == 0) "SATIS" else "ALIM",
                    durum = "BEKLEMEDE",
                    urunler = sepetListesi.toList(),
                    araToplam = araToplam,
                    iskontoToplam = sepetListesi.sumOf { it.iskontoTutar },
                    kdvOran = kdvOran,
                    kdvTutar = kdvTutar,
                    genelToplam = genelToplam,
                    notlar = binding.etTeklifAciklama.text.toString().trim()
                )

                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("teklifler").document(teklif.id).set(teklif).await()
                

                if (_binding != null) {
                    pdfUret(teklif, binding.cbTermal.isChecked)
                    Toast.makeText(context, "Teklif başarıyla kaydedildi", Toast.LENGTH_SHORT).show()
                    requireActivity().supportFragmentManager.popBackStack()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Teklif Kaydetme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Hata oluştu: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun teklifGuncelleRepository() {
        val id = duzenlenenTeklifId ?: return

        lifecycleScope.launch {
            try {
                val araToplam = sepetListesi.sumOf { it.satirToplam }
                val kdvOran = binding.etTeklifKdvOran.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                val kdvTutar = araToplam * (kdvOran / 100.0)
                val genelToplam = araToplam + kdvTutar

                val guncelTeklif = Teklif(
                    id = id,
                    cariId = secilenCariId,
                    cariAd = binding.acTeklifCari.text.toString().trim(),
                    tarih = FiscalYearManager.defaultDateMillis(),
                    gecerlilikTarih = FiscalYearManager.defaultDateMillis() + (7 * 24 * 60 * 60 * 1000L),
                    teklifTipi = if (binding.spTeklifTipi.selectedItemPosition == 0) "SATIS" else "ALIM",
                    durum = "BEKLEMEDE",
                    urunler = sepetListesi.toList(),
                    araToplam = araToplam,
                    iskontoToplam = sepetListesi.sumOf { it.iskontoTutar },
                    kdvOran = kdvOran,
                    kdvTutar = kdvTutar,
                    genelToplam = genelToplam,
                    notlar = binding.etTeklifAciklama.text.toString().trim()
                )

                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("teklifler").document(guncelTeklif.id).set(guncelTeklif).await()
                

                if (_binding != null) {
                    Toast.makeText(context, "Teklif başarıyla güncellendi", Toast.LENGTH_SHORT).show()
                    requireActivity().supportFragmentManager.popBackStack()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Teklif Güncelleme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Hata oluştu: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ==========================================
    // 3. HESAPLAMA VE PDF ÜRETİMİ
    // ==========================================

    private fun toplamGuncelle() {
        if (_binding == null) return
        val ara = sepetListesi.sumOf { it.satirToplam }
        val isk = sepetListesi.sumOf { it.iskontoTutar }
        val kdv = binding.etTeklifKdvOran.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
        val genel = ara + (ara * (kdv / 100.0))

        binding.tvTeklifAraToplam.text = "Ara Toplam: ${nf.format(ara)}"
        binding.tvTeklifIskontoToplam.text = "İskonto: ${nf.format(isk)}"
        binding.tvTeklifGenelToplam.text = "Genel Toplam: ${nf.format(genel)}"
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
