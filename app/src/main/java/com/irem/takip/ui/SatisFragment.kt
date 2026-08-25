package com.irem.takip.ui

import com.irem.takip.FiscalYearManager

import io.github.jan.supabase.postgrest.postgrest

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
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
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.TurkishAutoCompleteAdapter
import com.irem.takip.databinding.FragmentSatisBinding
import com.irem.takip.model.*
import com.irem.takip.util.BarcodeScannerDialog
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*

class SatisFragment : Fragment(R.layout.fragment_satis) {

    private var _binding: FragmentSatisBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance() // uzak_veri (Yedek/Geçiş Süreci)

    private val cariList = mutableListOf<Cari>()
    private val urunList = mutableListOf<Product>()
    private val sepet = mutableListOf<SatisDetay>()

    private var secilenCari: Cari? = null
    private var secilenTarih = FiscalYearManager.defaultDateMillis()
    private var editSatisId: String? = null
    private var eskiSatis: Satis? = null
    private var kayitKilitli = false

    companion object {
        private const val TAG = "SatisFragment"
    }

    private fun Double.fmt(): String {
        val symbols = DecimalFormatSymbols(Locale("tr", "TR"))
        symbols.groupingSeparator = '.'
        symbols.decimalSeparator = ','
        return DecimalFormat("#,##0.00", symbols).format(this)
    }

    private fun String.toD(): Double {
        if (this.isEmpty()) return 0.0
        return try {
            this.replace(",", ".").trim().toDoubleOrNull() ?: 0.0
        } catch (e: Exception) { 0.0 }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentSatisBinding.bind(view)

        editSatisId = arguments?.getString("editSatisId") ?: arguments?.getString("satisId")
        binding.btnSatisKaydet.text = if (editSatisId != null) "SATIŞI GÜNCELLE" else "SATIŞI KAYDET"

        setupTarih()
        
        // --- ARTIK OKUMALARI SUPABASE'DEN YAPIYORUZ ---
        loadCarilerFromSupabase()
        loadUrunlerFromSupabase()

        setupListeners()
        setupSepetEvents()

        if (editSatisId != null) {
            lifecycleScope.launch { loadOldSatis(editSatisId!!) }
        }

        binding.btnSepeteEkle.setOnClickListener { sepeteEkle() }
        binding.btnSatisKaydet.setOnClickListener { satisKaydet() }
        
        binding.btnScanUrun.setOnClickListener {
            val scanner = BarcodeScannerDialog()
            scanner.onBarcodeScanned = { barcode ->
                val urun = urunList.find { it.barcode == barcode || it.id == barcode }
                if (urun != null) {
                    binding.acUrun.setText(urun.name, false)
                    binding.etFiyat.setText(String.format(Locale.US, "%.2f", urun.salePrice))
                    binding.etAdet.setText("1")
                    binding.etAdet.requestFocus()
                } else {
                    Toast.makeText(requireContext(), "Ürün bulunamadı!", Toast.LENGTH_SHORT).show()
                }
            }
            scanner.show(parentFragmentManager, "BarcodeScanner")
        }
        
        val qtyButtons = listOf(
            binding.btnQty1 to 1,
            binding.btnQty5 to 5,
            binding.btnQty10 to 10,
            binding.btnQty25 to 25,
            binding.btnQty50 to 50,
            binding.btnQty100 to 100
        )
        for ((btn, qty) in qtyButtons) {
            btn.setOnClickListener {
                binding.etAdet.setText(qty.toString())
                hesapla()
            }
        }
        
        checkOcrData()
    }

    private var ocrProcessed = false

    private fun checkOcrData() {
        if (ocrProcessed) return
        val ocrJson = arguments?.getString("ocrItems")
        if (!ocrJson.isNullOrEmpty()) {
            try {
                val gson = com.google.gson.Gson()
                val listType = object : com.google.gson.reflect.TypeToken<List<com.irem.takip.model.OcrProductItem>>() {}.type
                val ocrItems: List<com.irem.takip.model.OcrProductItem> = gson.fromJson(ocrJson, listType)

                for (item in ocrItems) {
                    if (item.matchedProductId != null) {
                        val adet = item.extractedQuantity.coerceAtLeast(1)
                        val fiyat = item.extractedPrice ?: 0.0
                        val satisDetay = com.irem.takip.model.SatisDetay(
                            productId = item.matchedProductId!!,
                            urunAd = item.matchedProductName ?: item.extractedName,
                            adet = adet,
                            birimFiyat = fiyat,
                            iskontoOran = 0.0,
                            iskontoTutar = 0.0,
                            satirToplam = item.extractedTotal.takeIf { it > 0 } ?: (adet * fiyat)
                        )
                        sepet.add(satisDetay)
                    } else if (item.isNewProduct) {
                        val adet = item.extractedQuantity.coerceAtLeast(1)
                        val fiyat = item.extractedPrice ?: 0.0
                        val satisDetay = com.irem.takip.model.SatisDetay(
                            productId = "NEW_${java.util.UUID.randomUUID()}",
                            urunAd = item.extractedName,
                            adet = adet,
                            birimFiyat = fiyat,
                            iskontoOran = 0.0,
                            iskontoTutar = 0.0,
                            satirToplam = item.extractedTotal.takeIf { it > 0 } ?: (adet * fiyat)
                        )
                        sepet.add(satisDetay)
                    }
                }
                refreshSepet()
                hesapla()
                if (sepet.isNotEmpty()) {
                    android.widget.Toast.makeText(requireContext(), "OCR verileri sepete aktarıldı.", android.widget.Toast.LENGTH_LONG).show()
                }
                arguments?.remove("ocrItems")
                ocrProcessed = true
            } catch (e: Exception) {
                android.util.Log.e("SatisFragment", "OCR veri okuma hatası", e)
            }
        }
    }

    // ==========================================
    // 1. SUPABASE'DEN OKUMA KISIMLARI
    // ==========================================

    private fun loadCarilerFromSupabase() {
        lifecycleScope.launch {
            try {
                // Hibrit Cari okuma
                val result = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler") {
                    SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                }.filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch
                cariList.clear()
                cariList.addAll(result)

                binding.acCari.setAdapter(
                    TurkishAutoCompleteAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, cariList.map { it.name })
                )
                binding.acCari.setOnItemClickListener { _, _, _, _ ->
                    secilenCari = cariList.find { it.name == binding.acCari.text.toString() }
                    secilenCari?.let { updateCariBakiyeFromSupabase(it) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Supabase Cari Yükleme Hatası", e)
            }
        }
    }

    private fun updateCariBakiyeFromSupabase(cari: Cari) {
        lifecycleScope.launch {
            try {
                val updatedCari = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler") {
                    SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", cari.id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                }.find { it.id == cari.id && it.yil == FiscalYearManager.activeYear }

                if (_binding == null || updatedCari == null) return@launch
                val b = updatedCari.balance
                binding.tvCariBakiye.text = "Güncel Bakiye: ${b.fmt()} TL"
                binding.tvCariBakiye.setTextColor(if (b > 0) Color.RED else Color.parseColor("#2E7D32"))
            } catch (e: Exception) {
                Log.e(TAG, "Supabase Bakiye Hatası", e)
            }
        }
    }

    private fun loadUrunlerFromSupabase() {
        lifecycleScope.launch {
            try {
                val result = SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                    .filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch
                urunList.clear()
                urunList.addAll(result)

                binding.acUrun.setAdapter(
                    TurkishAutoCompleteAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, urunList.map { it.name })
                )
                binding.acUrun.setOnItemClickListener { _, _, _, _ ->
                    urunList.find { it.name == binding.acUrun.text.toString() }?.let {
                        binding.etFiyat.setText(String.format(Locale.US, "%.2f", it.salePrice))
                        binding.etAdet.requestFocus()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Supabase Ürün Yükleme Hatası", e)
            }
        }
    }

    // ==========================================
    // 2. ÇİFT YAZMA (TEK SUPABASE KAYDI) KISMI
    // ==========================================

    private fun satisKaydet() {
        val cari = secilenCari ?: run { 
            Toast.makeText(context, "Cari seçin!", Toast.LENGTH_SHORT).show()
            return 
        }
        if (sepet.isEmpty() || kayitKilitli) return
        
        kayitKilitli = true
        binding.btnSatisKaydet.isEnabled = false

        lifecycleScope.launch {
            try {
                val araT = sepet.sumOf { it.satirToplam }
                val kdvO = binding.etKdvOran.text.toString().toD()
                val gIsk = binding.etGenelIskonto.text.toString().toD()
                val kdvT = araT * (kdvO / 100.0)
                val finalT = (araT + kdvT) - gIsk
                val tahsilat = binding.etTahsilat.text.toString().toD()

                // Supabase ve Supabase, stok alanı için FARKLI sütun/alan adlandırma
                // kuralı kullanıyor (products tablosu snake_case, Supabase camelCase).
                // Aynı string'i ikisine birden vermek "column not found" hatası veriyordu.
                val merkezSecili = binding.cbMerkez.isChecked
                val supabaseStokAlani = if (merkezSecili) "center_stock" else "vehicle_stock"

                val sId = editSatisId ?: UUID.randomUUID().toString()

                // Yeni stokları Supabase'e ekle
                val merkezSeciliStoklarIcin = binding.cbMerkez.isChecked
                for (i in sepet.indices) {
                    val item = sepet[i]
                    if (item.productId.startsWith("NEW_")) {
                        val yeniUrunId = UUID.randomUUID().toString()
                        val yeniUrun = Product(
                            id = yeniUrunId,
                            name = item.urunAd,
                            category = "OCR",
                            centerStock = if (merkezSeciliStoklarIcin) 0 else 0,
                            vehicleStock = if (!merkezSeciliStoklarIcin) 0 else 0,
                            purchasePrice = 0.0,
                            salePrice = item.birimFiyat,
                            yil = FiscalYearManager.activeYear
                        )
                        db.collection("Products").document(yeniUrun.id).set(yeniUrun).await()
                        
                        // Sepetteki ID'yi güncelle
                        sepet[i] = item.copy(productId = yeniUrunId)
                    }
                }

                val satis = Satis(
                    id = sId,
                    cariId = cari.id,
                    cariAd = cari.name,
                    tarih = secilenTarih,
                    urunler = sepet.toList(),
                    araToplam = araT,
                    iskontoToplam = gIsk,
                    kdvOran = kdvO,
                    kdvTutar = kdvT,
                    genelToplam = finalT,
                    alinanNakit = tahsilat,
                    depo = if (merkezSecili) "MERKEZ" else "ARAC",
                    yil = FiscalYearManager.activeYear
                )

                // Supabase'e Yazma İşlemini Bekle
                saveToSupabase(satis, cari, finalT, tahsilat, merkezSecili, supabaseStokAlani)
                
                val doc = SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", cari.id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                    .find { it.id == cari.id && it.yil == FiscalYearManager.activeYear } ?: cari

                if (isAdded && _binding != null) {
                    pdfUret(satis, tahsilat, gIsk, doc.balance)
                    parentFragmentManager.popBackStack()
                }

            } catch (e: Exception) {
                Log.e(TAG, "ÇİFT YAZMA VEYA KAYIT HATASI", e)
                if (isAdded) {
                    Toast.makeText(requireContext(), "Kayıt hatası: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            } finally {
                kayitKilitli = false
                if (_binding != null) {
                    binding.btnSatisKaydet.isEnabled = true
                }
            }
        }
    }

    // Supabase Çift Yazma Fonksiyonu
    private suspend fun saveToSupabase(
        satis: Satis,
        cari: Cari,
        finalT: Double,
        tahsilat: Double,
        merkezSecili: Boolean,
        supabaseStokAlani: String
    ) {
        val old = if (editSatisId != null) {
            SupabaseClientProvider.client.postgrest["satislar"].select { filter { eq("id", satis.id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Satis>()
                .find { it.id == satis.id && it.yil == FiscalYearManager.activeYear }
        } else null

        // Düzenlemede eski satışın stok etkisini ve hareketlerini geri al.
        if (old != null) {
            val eskiNet = old.genelToplam - old.alinanNakit
            val oldTahsilatlar = SupabaseClientProvider.client.postgrest["tahsilatlar"].select { filter { eq("ref_id", old.id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<com.irem.takip.model.CariHareket>()
                .filter { it.refId == old.id && it.yil == FiscalYearManager.activeYear }
            oldTahsilatlar.forEach {
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("tahsilatlar").document(it.id).delete().await()
            }
        }

        // Satislar tablosunda JSON ürün listesi tutulur; aynı UUID ile upsert düzenlemeyi günceller.
        com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("satislar").document(satis.id).set(satis).await()

        val yeniBakiye = cari.balance - (old?.genelToplam?.minus(old.alinanNakit) ?: 0.0) + (finalT - tahsilat)
        val cariMap = mapOf("bakiye" to yeniBakiye)
        com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("cariler").document(cari.id).update(cariMap).await()

        // Stok güncellemelerini net etki olarak birleştir
        val stokEtkileri = mutableMapOf<String, Pair<Int, Int>>() // productId -> (merkezEtki, aracEtki)
        
        old?.urunler?.forEach { item ->
            val oldMerkezSecili = old.depo != "ARAC"
            val mevcutEtki = stokEtkileri[item.productId] ?: Pair(0, 0)
            stokEtkileri[item.productId] = if (oldMerkezSecili) {
                Pair(mevcutEtki.first + item.adet, mevcutEtki.second)
            } else {
                Pair(mevcutEtki.first, mevcutEtki.second + item.adet)
            }
        }
        
        sepet.forEach { item ->
            val mevcutEtki = stokEtkileri[item.productId] ?: Pair(0, 0)
            stokEtkileri[item.productId] = if (merkezSecili) {
                Pair(mevcutEtki.first - item.adet, mevcutEtki.second)
            } else {
                Pair(mevcutEtki.first, mevcutEtki.second - item.adet)
            }
        }

        stokEtkileri.forEach { (productId, etkiler) ->
            if (etkiler.first != 0 || etkiler.second != 0) {
                val urun = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Product>("stoklar") {
                    SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("id", productId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                }.find { it.id == productId && it.yil == FiscalYearManager.activeYear }
                if (urun != null) {
                    val yeniMerkez = urun.centerStock + etkiler.first
                    val yeniArac = urun.vehicleStock + etkiler.second
                    val stokMap = mapOf(
                        "center_stock" to yeniMerkez,
                        "merkez_miktar" to yeniMerkez,
                        "vehicle_stock" to yeniArac,
                        "arac_miktar" to yeniArac,
                        "miktar" to (yeniMerkez + yeniArac)
                    )
                    com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("stoklar").document(productId).update(stokMap).await()
                }
            }
        }

        val satisHareket = com.irem.takip.model.CariHareket(UUID.randomUUID().toString(), cari.id, secilenTarih, "Satış Fişi", "BORÇ", satis.id, finalT, yil = FiscalYearManager.activeYear)
        com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("tahsilatlar").document(satisHareket.id).set(satisHareket).await()
        if (tahsilat > 0) {
            val tahsilatHareket = com.irem.takip.model.CariHareket(UUID.randomUUID().toString(), cari.id, secilenTarih, "Satış Tahsilatı", "ALACAK", satis.id, tahsilat, yil = FiscalYearManager.activeYear)
            com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("tahsilatlar").document(tahsilatHareket.id).set(tahsilatHareket).await()
        }
    }

    // Yardımcı Diğer Arayüz Metotları
    private fun setupTarih() {
        binding.tvTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(secilenTarih))
        binding.tvTarih.setOnClickListener {
            val c = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, y, m, d ->
                val cal = Calendar.getInstance().apply { set(y, m, d) }
                secilenTarih = cal.timeInMillis
                binding.tvTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(secilenTarih))
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
        }
    }

    private fun sepeteEkle() {
        val urun = urunList.find { it.name == binding.acUrun.text.toString() } ?: return
        val adet = binding.etAdet.text.toString().toIntOrNull() ?: 1
        val fiyat = binding.etFiyat.text.toString().toD()
        val iskOran = binding.etIskonto.text.toString().toD()
        val brut = adet * fiyat
        val iskTutar = brut * (iskOran / 100.0)

        sepet.add(SatisDetay(urun.id, urun.name, adet, fiyat, iskOran, iskTutar, brut - iskTutar))
        refreshSepet()
        hesapla()

        binding.acUrun.text.clear(); binding.etAdet.text?.clear(); binding.etFiyat.text?.clear(); binding.etIskonto.text?.clear()
        binding.acUrun.requestFocus()
    }

    private fun refreshSepet() {
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, sepet.map {
            "${it.urunAd} | ${it.adet} Ad. = ${it.satirToplam.fmt()} TL"
        })
        binding.lvSepet.adapter = adapter
    }

    private fun setupSepetEvents() {
        binding.lvSepet.setOnItemLongClickListener { _, _, position, _ ->
            sepet.removeAt(position); refreshSepet(); hesapla()
            true
        }
    }

    private fun hesapla() {
        val araT = sepet.sumOf { it.satirToplam }
        val kdvO = binding.etKdvOran.text.toString().toD()
        val gIsk = binding.etGenelIskonto.text.toString().toD()
        val kdvT = araT * (kdvO / 100.0)
        val toplam = (araT + kdvT) - gIsk

        binding.tvAraToplam.text = "Ara Toplam: ${araT.fmt()} TL"
        binding.tvIskontoToplam.text = "Genel İndirim: -${gIsk.fmt()} TL"
        binding.tvGenelToplam.text = "GENEL TOPLAM: ${toplam.fmt()} TL"

        binding.tvKdvTutar.visibility = if (kdvO > 0) View.VISIBLE else View.GONE
        binding.tvKdvTutar.text = "KDV (%${kdvO.toInt()}): ${kdvT.fmt()} TL"
    }

    private fun setupListeners() {
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { hesapla() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        binding.etKdvOran.addTextChangedListener(watcher)
        binding.etGenelIskonto.addTextChangedListener(watcher)
    }

    private suspend fun loadOldSatis(id: String) {
        try {
            val s = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Satis>("satislar") {
                SupabaseClientProvider.client.postgrest["satislar"].select { filter { eq("id", id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Satis>()
            }.find { it.id == id && it.yil == FiscalYearManager.activeYear } ?: return
            if (_binding == null) return
            eskiSatis = s
            binding.acCari.setText(s.cariAd, false)
            secilenCari = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler") {
                SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", s.cariId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
            }.find { it.id == s.cariId && it.yil == FiscalYearManager.activeYear }
            secilenTarih = s.tarih
            binding.tvTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(s.tarih))
            binding.cbMerkez.isChecked = s.depo != "ARAC"
            binding.etKdvOran.setText(s.kdvOran.toString())
            binding.etGenelIskonto.setText(s.iskontoToplam.toString())
            sepet.clear()
            sepet.addAll(s.urunler.map { if (it.urunAd.isEmpty()) it.copy(urunAd = "Ürün") else it })
            refreshSepet()
            hesapla()
        } catch (e: Exception) {
            Log.e(TAG, "ESKİ SATIŞ YÜKLEME HATASI", e)
        }
    }

    private fun pdfUret(s: Satis, tahsilat: Double, genelIsk: Double, nihaiBakiye: Double) {
        val isTermal = binding.cbTermal.isChecked
        val pageWidth = if (isTermal) 226 else 595
        val urunSatirBoyu = if (s.urunler.any { it.iskontoTutar > 0 }) 85 else 60
        val altBilgiBoyu = if (isTermal) 400 else 550
        val pageHeight = if (isTermal) (s.urunler.size * urunSatirBoyu) + altBilgiBoyu else 842

        val pdf = PdfDocument()
        val paint = Paint()

        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
            val canvas = page.canvas
            var yPos = 40f

            paint.isFakeBoldText = true
            paint.textSize = if (isTermal) 18f else 20f
            canvas.drawText("SATIŞ FİŞİ", (pageWidth - paint.measureText("SATIŞ FİŞİ")) / 2, yPos, paint)

            yPos += 35f
            paint.textSize = if (isTermal) 11f else 12f
            paint.isFakeBoldText = false
            canvas.drawText("Müşteri: ${s.cariAd}", 10f, yPos, paint)
            yPos += 20f
            canvas.drawText("Tarih: ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(s.tarih))}", 10f, yPos, paint)

            yPos += 15f
            canvas.drawLine(5f, yPos, (pageWidth - 5).toFloat(), yPos, paint)
            yPos += 25f

            s.urunler.forEach { item ->
                paint.isFakeBoldText = true
                paint.textSize = if (isTermal) 11f else 12f
                val urunAdi = if (isTermal && item.urunAd.length > 25) item.urunAd.take(23) + ".." else item.urunAd
                canvas.drawText(urunAdi, 10f, yPos, paint)
                val sagTutar = "${(item.birimFiyat * item.adet).fmt()} TL"
                canvas.drawText(sagTutar, (pageWidth - paint.measureText(sagTutar) - 10), yPos, paint)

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

            val brütToplam = s.urunler.sumOf { it.birimFiyat * it.adet }
            canvas.drawText("Ürün Toplamı:", xLabel, yPos, paint)
            val brutStr = "${brütToplam.fmt()} TL"
            canvas.drawText(brutStr, (pageWidth - paint.measureText(brutStr) - 10), yPos, paint)

            val satirIskToplami = s.urunler.sumOf { it.iskontoTutar }
            if (satirIskToplami > 0) {
                yPos += 22f
                canvas.drawText("İskonto:", xLabel, yPos, paint)
                val iskStr = "-${satirIskToplami.fmt()} TL"
                canvas.drawText(iskStr, (pageWidth - paint.measureText(iskStr) - 10), yPos, paint)
            }

            if (genelIsk > 0) {
                yPos += 22f
                canvas.drawText("İndirim:", xLabel, yPos, paint)
                val indStr = "-${genelIsk.fmt()} TL"
                canvas.drawText(indStr, (pageWidth - paint.measureText(indStr) - 10), yPos, paint)
            }

            if (s.kdvOran > 0) {
                yPos += 22f
                canvas.drawText("KDV %${s.kdvOran.toInt()}:", xLabel, yPos, paint)
                val kdvStr = "+${s.kdvTutar.fmt()} TL"
                canvas.drawText(kdvStr, (pageWidth - paint.measureText(kdvStr) - 10), yPos, paint)
            }

            yPos += 35f
            paint.isFakeBoldText = true
            paint.textSize = if (isTermal) 13f else 15f
            canvas.drawText("FİŞ TOPLAMI:", xLabel, yPos, paint)
            val genTopStr = "${s.genelToplam.fmt()} TL"
            canvas.drawText(genTopStr, (pageWidth - paint.measureText(genTopStr) - 10), yPos, paint)

            yPos += 30f
            paint.isFakeBoldText = false
            paint.textSize = if (isTermal) 10f else 12f
            val eskiBakiye = nihaiBakiye - (s.genelToplam - tahsilat)
            canvas.drawText("Eski Bakiye:", xLabel, yPos, paint)
            canvas.drawText("${eskiBakiye.fmt()} TL", (pageWidth - paint.measureText("${eskiBakiye.fmt()} TL") - 10), yPos, paint)

            if (tahsilat > 0) {
                yPos += 25f
                paint.isFakeBoldText = false
                paint.textSize = if (isTermal) 10f else 12f
                canvas.drawText("Alınan Tahsilat:", xLabel, yPos, paint)
                val tahsilatStr = "-${tahsilat.fmt()} TL"
                canvas.drawText(tahsilatStr, (pageWidth - paint.measureText(tahsilatStr) - 10), yPos, paint)
            }

            yPos += 40f
            paint.isFakeBoldText = true
            paint.textSize = if (isTermal) 14f else 16f
            canvas.drawText("TOPLAM BORÇ:", 10f, yPos, paint)
            val sonBakStr = "${nihaiBakiye.fmt()} TL"
            canvas.drawText(sonBakStr, (pageWidth - paint.measureText(sonBakStr) - 10), yPos, paint)

            pdf.finishPage(page)

            val file = File(requireContext().cacheDir, "Fis_${System.currentTimeMillis()}.pdf")
            pdf.writeTo(FileOutputStream(file))
            pdf.close()

            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Paylaş"))

        } catch (e: Exception) {
            Log.e(TAG, "PDF OLUŞTURMA HATASI", e)
            try { pdf.close() } catch (_: Exception) {}
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
