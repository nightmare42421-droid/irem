package com.irem.takip.ui

import com.irem.takip.FiscalYearManager

import io.github.jan.supabase.postgrest.postgrest
import android.app.AlertDialog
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
import com.irem.takip.data.repository.DbValue
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.TurkishAutoCompleteAdapter
import com.irem.takip.data.repository.SupabaseRepository
import com.irem.takip.databinding.FragmentSatisBinding
import com.irem.takip.model.*
import com.irem.takip.util.BarcodeScannerDialog
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*

class AlimFragment : Fragment(R.layout.fragment_satis) {
    private var _binding: FragmentSatisBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance()
    private val repository = SupabaseRepository()

    private val cariList = mutableListOf<Cari>()
    private val urunList = mutableListOf<Product>()
    private val sepet = mutableListOf<SatisDetay>()
    private var secilenCari: Cari? = null
    private var secilenTarih = FiscalYearManager.defaultDateMillis()
    private var editAlimId: String? = null
    private var eskiAlim: Satis? = null
    private var kayitKilitli = false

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

        editAlimId = arguments?.getString("editAlimId") ?: arguments?.getString("alimId")

        binding.btnSatisKaydet.text = if (editAlimId != null) "ALIMI GÜNCELLE" else "ALIMI KAYDET"
        binding.etKdvOran.setText("0")

        setupTarih()
        cariYukle()
        urunYukle()
        setupListeners()
        setupSepetEvents()

        if (editAlimId != null) {
            eskiAlimYukle(editAlimId!!)
        }

        val teklifId = arguments?.getString("teklifId")
        if (teklifId != null) loadFromTeklif(teklifId)

        binding.btnSepeteEkle.setOnClickListener { sepeteEkle() }
        binding.btnSatisKaydet.setOnClickListener { alimKaydet() }
        
        binding.btnScanUrun.setOnClickListener {
            val scanner = BarcodeScannerDialog()
            scanner.onBarcodeScanned = { barcode ->
                val urun = urunList.find { it.barcode == barcode || it.id == barcode }
                if (urun != null) {
                    binding.acUrun.setText(urun.name, false)
                    binding.etFiyat.setText(String.format(Locale.US, "%.2f", urun.purchasePrice))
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
                        val alimDetay = com.irem.takip.model.SatisDetay(
                            productId = item.matchedProductId!!,
                            urunAd = item.matchedProductName ?: item.extractedName,
                            adet = adet,
                            birimFiyat = fiyat,
                            iskontoOran = 0.0,
                            iskontoTutar = 0.0,
                            satirToplam = item.extractedTotal.takeIf { it > 0 } ?: (adet * fiyat)
                        )
                        sepet.add(alimDetay)
                    } else if (item.isNewProduct) {
                        val adet = item.extractedQuantity.coerceAtLeast(1)
                        val fiyat = item.extractedPrice ?: 0.0
                        val alimDetay = com.irem.takip.model.SatisDetay(
                            productId = "NEW_${java.util.UUID.randomUUID()}",
                            urunAd = item.extractedName,
                            adet = adet,
                            birimFiyat = fiyat,
                            iskontoOran = 0.0,
                            iskontoTutar = 0.0,
                            satirToplam = item.extractedTotal.takeIf { it > 0 } ?: (adet * fiyat)
                        )
                        sepet.add(alimDetay)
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
                android.util.Log.e("AlimFragment", "OCR veri okuma hatası", e)
            }
        }
    }

    private fun setupTarih() {
        binding.tvTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(secilenTarih))
        binding.tvTarih.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, y, m, d ->
                Calendar.getInstance().apply { set(y, m, d) }.also {
                    secilenTarih = it.timeInMillis
                    binding.tvTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(secilenTarih))
                }
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }
    }

    private fun cariYukle() {
        lifecycleScope.launch {
            try {
                val list = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cariler").let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Cari>(it) }.filter { it.yil == FiscalYearManager.activeYear }
                if (_binding == null) return@launch
                cariList.clear()
                cariList.addAll(list)
                binding.acCari.setAdapter(TurkishAutoCompleteAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, cariList.map { it.name }))
                binding.acCari.setOnItemClickListener { _, _, _, _ ->
                    secilenCari = cariList.find { it.name == binding.acCari.text.toString() }
                    secilenCari?.let { c -> updateCariBakiye(c) }
                }
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Cari yükleme hatası: ${e.message}")
            }
        }
    }

    private fun updateCariBakiye(c: Cari) {
        lifecycleScope.launch {
            try {
                val updatedCari = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler") {
                    SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", c.id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                }.find { it.id == c.id && it.yil == FiscalYearManager.activeYear }

                if (_binding == null || updatedCari == null) return@launch
                val b = updatedCari.balance
                binding.tvCariBakiye.text = "Bakiye: ${b.fmt()} TL"
                binding.tvCariBakiye.setTextColor(if (b < 0) Color.RED else Color.parseColor("#2E7D32"))
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Bakiye alma hatası: ${e.message}")
            }
        }
    }

    private fun urunYukle() {
        lifecycleScope.launch {
            try {
                val list = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Product>("stoklar") {
                    SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                }.filter { it.yil == FiscalYearManager.activeYear }
                if (_binding == null) return@launch
                urunList.clear()
                urunList.addAll(list)
                binding.acUrun.setAdapter(TurkishAutoCompleteAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, urunList.map { it.name }))
                binding.acUrun.setOnItemClickListener { _, _, _, _ ->
                    urunList.find { it.name == binding.acUrun.text.toString() }?.let {
                        binding.etFiyat.setText(String.format(Locale.US, "%.2f", it.purchasePrice))
                    }
                }
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Ürün yükleme hatası: ${e.message}")
            }
        }
    }

    private fun loadFromTeklif(teklifId: String) {
        lifecycleScope.launch {
            try {
                val teklif = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Teklif>("teklifler") {
                    SupabaseClientProvider.client.postgrest["teklifler"].select { filter { eq("id", teklifId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Teklif>()
                }.find { it.id == teklifId && it.yil == FiscalYearManager.activeYear }

                if (_binding == null || teklif == null) return@launch
                binding.acCari.setText(teklif.cariAd, false)
                secilenCari = cariList.find { it.id == teklif.cariId }
                sepet.clear()

                val satisDetaylar = teklif.urunler.map { item ->
                    SatisDetay(
                        productId = item.productId,
                        urunAd = item.urunAd,
                        adet = item.adet,
                        birimFiyat = item.birimFiyat,
                        iskontoOran = item.iskontoOran,
                        iskontoTutar = item.iskontoTutar,
                        satirToplam = item.satirToplam
                    )
                }
                sepet.addAll(satisDetaylar)

                binding.etKdvOran.setText(teklif.kdvOran.toString())
                refreshSepet(); hesapla()
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Teklif yükleme hatası: ${e.message}")
            }
        }
    }

    private fun eskiAlimYukle(id: String) {
        lifecycleScope.launch {
            try {
                val s = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Satis>("alimlar") {
                    SupabaseClientProvider.client.postgrest["alimlar"].select { filter { eq("id", id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Satis>()
                }.find { it.id == id && it.yil == FiscalYearManager.activeYear }

                if (_binding == null || s == null) return@launch
                eskiAlim = s
                sepet.clear()
                sepet.addAll(s.urunler.map { if (it.urunAd.isEmpty()) it.copy(urunAd = "Ürün") else it })
                refreshSepet()
                binding.acCari.setText(s.cariAd, false)
                binding.cbMerkez.isChecked = s.depo != "ARAC"
                secilenTarih = s.tarih
                binding.tvTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(s.tarih))
                binding.etKdvOran.setText(s.kdvOran.toString())
                hesapla()

                val c = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler") {
                    SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", s.cariId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                }.find { it.id == s.cariId && it.yil == FiscalYearManager.activeYear }

                if (_binding == null || c == null) return@launch
                secilenCari = c
                updateCariBakiye(secilenCari!!)
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Eski Alım yükleme hatası: ${e.message}")
            }
        }
    }

    private fun sepeteEkle() {
        val urun = urunList.find { it.name == binding.acUrun.text.toString() } ?: return
        val adet = binding.etAdet.text.toString().toIntOrNull() ?: 1
        val fiyat = binding.etFiyat.text.toString().toD().let { if (it == 0.0) urun.purchasePrice else it }
        val iskOran = binding.etIskonto.text.toString().toD()
        val brut = adet * fiyat
        val iskTutar = brut * iskOran / 100.0

        sepet.add(SatisDetay(urun.id, urun.name, adet, fiyat, iskOran, iskTutar, brut - iskTutar))
        refreshSepet(); hesapla()
        binding.acUrun.text.clear(); binding.etAdet.text?.clear(); binding.etFiyat.text?.clear(); binding.etIskonto.text?.clear()
    }

    private fun setupSepetEvents() {
        binding.lvSepet.setOnItemLongClickListener { _, _, pos, _ ->
            AlertDialog.Builder(requireContext()).setTitle("Kaldır?")
                .setMessage(sepet[pos].urunAd)
                .setPositiveButton("Evet") { _, _ -> sepet.removeAt(pos); refreshSepet(); hesapla() }
                .setNegativeButton("Hayır", null).show()
            true
        }
    }

    private fun refreshSepet() {
        binding.lvSepet.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1,
            sepet.map { "${it.urunAd} | ${it.adet} Ad. = ${it.satirToplam.fmt()} TL" })
    }

    private fun hesapla() {
        val brut = sepet.sumOf { it.birimFiyat * it.adet }
        val satirIsk = sepet.sumOf { it.iskontoTutar }
        val kdvO = binding.etKdvOran.text.toString().toD()
        val genelIsk = binding.etGenelIskonto.text.toString().toD()
        val ara = brut - satirIsk
        val kdvT = ara * kdvO / 100.0
        val toplam = ara + kdvT - genelIsk

        binding.tvAraToplam.text = "Ara Toplam: ${ara.fmt()} TL"
        binding.tvIskontoToplam.text = "İskonto: -${(satirIsk + genelIsk).fmt()} TL"
        binding.tvKdvTutar.visibility = if (kdvO > 0) View.VISIBLE else View.GONE
        binding.tvKdvTutar.text = "KDV %${kdvO.toInt()}: +${kdvT.fmt()} TL"
        binding.tvGenelToplam.text = "GENEL TOPLAM: ${toplam.fmt()} TL"
    }

    private fun setupListeners() {
        val w = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { hesapla() }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        }
        binding.etKdvOran.addTextChangedListener(w)
        binding.etGenelIskonto.addTextChangedListener(w)
    }

    private fun alimKaydet() {
        val cari = secilenCari ?: run { Toast.makeText(context, "Cari seçin!", Toast.LENGTH_SHORT).show(); return }
        if (sepet.isEmpty()) { Toast.makeText(context, "Sepet boş!", Toast.LENGTH_SHORT).show(); return }
        if (kayitKilitli) return
        kayitKilitli = true; binding.btnSatisKaydet.isEnabled = false

        val brut = sepet.sumOf { it.birimFiyat * it.adet }
        val satirIsk = sepet.sumOf { it.iskontoTutar }
        val kdvO = binding.etKdvOran.text.toString().toD()
        val genelIsk = binding.etGenelIskonto.text.toString().toD()
        val kdvT = (brut - satirIsk) * kdvO / 100.0
        val toplam = brut - satirIsk + kdvT - genelIsk
        val odeme = binding.etTahsilat.text.toString().toD()

        val merkezSecili = binding.cbMerkez.isChecked
        val supabaseStokAlani = if (merkezSecili) "center_stock" else "vehicle_stock"

        val alimId = editAlimId ?: UUID.randomUUID().toString()

        // Yeni stokların kimliklerini taslak içinde oluştur. Veritabanı yazımı,
        // alım kaydıyla aynı coroutine içinde ve ondan önce beklenerek yapılacak.
        val yeniStoklar = mutableListOf<Product>()
        for (i in sepet.indices) {
            val item = sepet[i]
            if (item.productId.startsWith("NEW_")) {
                val yeniUrunId = UUID.randomUUID().toString()
                yeniStoklar += Product(
                    id = yeniUrunId,
                    name = item.urunAd,
                    category = "OCR",
                    centerStock = 0,
                    vehicleStock = 0,
                    purchasePrice = item.birimFiyat,
                    salePrice = item.birimFiyat * 1.2,
                    yil = FiscalYearManager.activeYear
                )
                // Sepetteki geçici ID'yi gerçek stok ID'siyle değiştir.
                sepet[i] = item.copy(productId = yeniUrunId)
            }
        }

        val alim = Satis(
            id = alimId,
            cariId = cari.id,
            cariAd = cari.name,
            tarih = secilenTarih,
            urunler = sepet.toList(),
            araToplam = brut - satirIsk,
            iskontoToplam = satirIsk,
            kdvOran = kdvO,
            kdvTutar = kdvT,
            genelToplam = toplam,
            alinanNakit = odeme,
            depo = if (merkezSecili) "MERKEZ" else "ARAC",
            yil = FiscalYearManager.activeYear
        )

        // Düzenlemede eski alımın hareketlerini ve bakiye etkisini geri al
        if (eskiAlim != null) {
            lifecycleScope.launch {
                try {
                    SupabaseClientProvider.client.postgrest["tahsilatlar"].delete {
                        filter { eq("ref_id", eskiAlim!!.id); eq("yil", FiscalYearManager.activeYear) }
                    }
                } catch (e: Exception) { Log.e("SupabaseError", "Eski hareket silme hatası", e) }
            }
        }

        // Stok güncellemelerini net etki olarak birleştir (Alım iptali stok azaltır, yeni alım stok artırır)
        val stokEtkileri = mutableMapOf<String, Pair<Int, Int>>() // productId -> (merkezEtki, aracEtki)

        eskiAlim?.urunler?.forEach { item ->
            val oldMerkezSecili = eskiAlim!!.depo != "ARAC"
            val mevcutEtki = stokEtkileri[item.productId] ?: Pair(0, 0)
            stokEtkileri[item.productId] = if (oldMerkezSecili) {
                Pair(mevcutEtki.first - item.adet, mevcutEtki.second)
            } else {
                Pair(mevcutEtki.first, mevcutEtki.second - item.adet)
            }
        }

        sepet.forEach { item ->
            val mevcutEtki = stokEtkileri[item.productId] ?: Pair(0, 0)
            stokEtkileri[item.productId] = if (merkezSecili) {
                Pair(mevcutEtki.first + item.adet, mevcutEtki.second)
            } else {
                Pair(mevcutEtki.first, mevcutEtki.second + item.adet)
            }
        }

        lifecycleScope.launch {
            try {
                yeniStoklar.forEach { yeniUrun ->
                    db.collection("Products").document(yeniUrun.id).set(yeniUrun).await()
                }
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("alimlar").document(alim.id).set(alim).await()

                val yeniBakiye = cari.balance + (eskiAlim?.genelToplam?.minus(eskiAlim!!.alinanNakit) ?: 0.0) - (toplam - odeme)
                val cariMap = mapOf("bakiye" to yeniBakiye)
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("cariler").document(cari.id).update(cariMap).await()

                stokEtkileri.forEach { (productId, etkiler) ->
                    val urun = SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("id", productId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                        .find { it.id == productId && it.yil == FiscalYearManager.activeYear }
                        
                    if (urun != null) {
                        val stokMap = mutableMapOf<String, Any?>()
                        if (etkiler.first != 0 || etkiler.second != 0) {
                            val yeniMerkez = urun.centerStock + etkiler.first
                            val yeniArac = urun.vehicleStock + etkiler.second
                            stokMap["center_stock"] = yeniMerkez
                            stokMap["merkez_miktar"] = yeniMerkez
                            stokMap["vehicle_stock"] = yeniArac
                            stokMap["arac_miktar"] = yeniArac
                            stokMap["miktar"] = (yeniMerkez + yeniArac)
                        }
                        
                        // Yeni alımsa, ürünün tedarikçi fiyat listesini ve genel alış fiyatını güncelle
                        val sepetUrunu = sepet.find { it.productId == productId }
                        if (sepetUrunu != null) {
                            val yeniTedarikciList = urun.tedarikciFiyatlari.toMutableList()
                            val tfIndex = yeniTedarikciList.indexOfFirst { it.tedarikciAd == cari.name }
                            
                            val yeniFiyat = sepetUrunu.birimFiyat
                            val yeniTf = com.irem.takip.model.TedarikciFiyat(cari.name, yeniFiyat, secilenTarih)
                            
                            if (tfIndex >= 0) {
                                yeniTedarikciList[tfIndex] = yeniTf
                            } else {
                                yeniTedarikciList.add(yeniTf)
                            }
                            
                            // Json formatına çevirip map'e ekle
                            val jsonArray = kotlinx.serialization.json.JsonArray(
                                yeniTedarikciList.map { 
                                    kotlinx.serialization.json.JsonObject(mapOf(
                                        "tedarikci_ad" to kotlinx.serialization.json.JsonPrimitive(it.tedarikciAd),
                                        "fiyat" to kotlinx.serialization.json.JsonPrimitive(it.fiyat),
                                        "son_alim_tarihi" to kotlinx.serialization.json.JsonPrimitive(it.sonAlimTarihi)
                                    ))
                                }
                            )
                            stokMap["tedarikci_fiyatlari"] = jsonArray
                            stokMap["alis_fiyati"] = yeniFiyat
                        }
                        
                        if (stokMap.isNotEmpty()) {
                            com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("stoklar").document(productId).update(stokMap).await()
                        }
                    }
                }
                val hareketAlim = com.irem.takip.model.CariHareket(UUID.randomUUID().toString(), cari.id, secilenTarih, "Mal Alım Faturası", "ALACAK", alimId, toplam, yil = FiscalYearManager.activeYear)
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("tahsilatlar").document(hareketAlim.id).set(hareketAlim).await()

                if (odeme > 0) {
                    val hareketOdeme = com.irem.takip.model.CariHareket(UUID.randomUUID().toString(), cari.id, secilenTarih, "Alım Ödemesi", "BORÇ", alimId, odeme, yil = FiscalYearManager.activeYear)
                    com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("tahsilatlar").document(hareketOdeme.id).set(hareketOdeme).await()
                }

                val updatedCari = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler", forceRefresh = true) {
                    SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", cari.id); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                }.find { it.id == cari.id && it.yil == FiscalYearManager.activeYear }

                val guncelBakiye = updatedCari?.balance ?: yeniBakiye

                if (isAdded && _binding != null) {
                    pdfUret(alim, odeme, genelIsk, guncelBakiye)
                    parentFragmentManager.popBackStack()
                }
            } catch (e: Exception) {
                Log.e("SupabaseError", "Alım stok/bakiye kayıt hatası", e)
                if (isAdded && _binding != null) {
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

    private fun pdfUret(s: Satis, odeme: Double, genelIsk: Double, nihaiBakiye: Double) {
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

            paint.isFakeBoldText = true; paint.textSize = if (isTermal) 18f else 20f
            canvas.drawText("ALIM FİŞİ", (pageWidth - paint.measureText("ALIM FİŞİ")) / 2, yPos, paint)

            yPos += 35f; paint.textSize = if(isTermal) 11f else 12f; paint.isFakeBoldText = false
            canvas.drawText("Tedarikçi: ${s.cariAd}", 10f, yPos, paint)
            yPos += 20f; canvas.drawText("Tarih: ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(s.tarih))}", 10f, yPos, paint)

            yPos += 15f; canvas.drawLine(5f, yPos, (pageWidth - 5).toFloat(), yPos, paint); yPos += 25f

            s.urunler.forEach { item ->
                paint.isFakeBoldText = true; paint.textSize = if(isTermal) 11f else 12f
                val urunAdi = if(isTermal && item.urunAd.length > 25) item.urunAd.take(23)+".." else item.urunAd
                canvas.drawText(urunAdi, 10f, yPos, paint)
                val sagTutar = (item.birimFiyat * item.adet).fmt() + " TL"
                canvas.drawText(sagTutar, (pageWidth - paint.measureText(sagTutar) - 10), yPos, paint)

                yPos += 18f; paint.isFakeBoldText = false; paint.textSize = if(isTermal) 10f else 11f
                canvas.drawText("${item.adet} Ad. x ${item.birimFiyat.fmt()} TL", 20f, yPos, paint)
                if (item.iskontoTutar > 0) {
                    yPos += 16f; paint.textSize = 9f
                    canvas.drawText("İsk.%${item.iskontoOran.toInt()}: -${item.iskontoTutar.fmt()} TL", 20f, yPos, paint)
                }
                yPos += 25f
            }

            yPos += 5f; canvas.drawLine(if(isTermal) 10f else 300f, yPos, (pageWidth - 10).toFloat(), yPos, paint); yPos += 30f

            val xLabel = if(isTermal) 10f else 320f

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
                yPos += 22f; canvas.drawText("KDV %${s.kdvOran.toInt()}:", xLabel, yPos, paint)
                val kdvStr = "+${s.kdvTutar.fmt()} TL"
                canvas.drawText(kdvStr, (pageWidth - paint.measureText(kdvStr) - 10), yPos, paint)
            }

            yPos += 35f; paint.isFakeBoldText = true; paint.textSize = if(isTermal) 13f else 15f
            canvas.drawText("FİŞ TOPLAMI:", xLabel, yPos, paint)
            val genTopStr = "${s.genelToplam.fmt()} TL"
            canvas.drawText(genTopStr, (pageWidth - paint.measureText(genTopStr) - 10), yPos, paint)

            // Eski bakiye yönü düzeltildi (Artık düşülen tutarı geri toplayarak gösteriyoruz)
            yPos += 30f; paint.isFakeBoldText = false; paint.textSize = if(isTermal) 10f else 12f
            val eskiBakiye = nihaiBakiye + (s.genelToplam - odeme)
            canvas.drawText("Eski Bakiye:", xLabel, yPos, paint)
            canvas.drawText("${eskiBakiye.fmt()} TL", (pageWidth - paint.measureText("${eskiBakiye.fmt()} TL") - 10), yPos, paint)

            if (odeme > 0) {
                yPos += 25f
                paint.isFakeBoldText = false
                paint.textSize = if (isTermal) 10f else 12f
                canvas.drawText("Yapılan Ödeme:", xLabel, yPos, paint)
                val odemeStr = "+${odeme.fmt()} TL"
                canvas.drawText(odemeStr, (pageWidth - paint.measureText(odemeStr) - 10), yPos, paint)
            }

            yPos += 40f; paint.isFakeBoldText = true; paint.textSize = if(isTermal) 14f else 16f
            canvas.drawText("GÜNCEL BAKİYE:", 10f, yPos, paint)
            val sonBakStr = "${nihaiBakiye.fmt()} TL"
            canvas.drawText(sonBakStr, (pageWidth - paint.measureText(sonBakStr) - 10), yPos, paint)

            pdf.finishPage(page)
            val file = File(requireContext().cacheDir, "Alim_${System.currentTimeMillis()}.pdf")
            pdf.writeTo(FileOutputStream(file)); pdf.close()
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Paylaş"))
        } catch (e: Exception) { pdf.close() }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
