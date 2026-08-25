package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.irem.takip.FiscalYearManager
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.databinding.FragmentRaporlarBinding
import com.irem.takip.model.Cari
import com.irem.takip.model.CariGroup
import com.irem.takip.model.CariHareket
import com.irem.takip.model.Category
import com.irem.takip.model.Satis
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*
import java.time.Instant
import android.graphics.Color
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.ValueFormatter

class RaporlarFragment : Fragment(R.layout.fragment_raporlar) {
    private var _binding: FragmentRaporlarBinding? = null
    private val binding get() = _binding!!
    
    private val gruplar = mutableListOf<CariGroup>()
    private var baslangicTarih = 0L
    private var bitisTarih = 0L
    private val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
    
    // Triple: UrunAdi, Adet, Tutar
    private var urunRaporSonuclari = listOf<Triple<String, Int, Double>>() 

    private fun Double.fmt(): String {
        val symbols = DecimalFormatSymbols(Locale("tr", "TR"))
        symbols.groupingSeparator = '.'
        symbols.decimalSeparator = ','
        return DecimalFormat("#,##0.00", symbols).format(this)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentRaporlarBinding.bind(view)

        setupFiscalYearControls()

        initializeReportDates()
        tarihleriGuncelle()
        
        // Supabase'den Select İşlemleri
        loadGruplarSupabase()
        loadUrunGruplariSupabase()

        binding.btnBaslangicTarih.setOnClickListener { tarihSec(true) }
        binding.btnBitisTarih.setOnClickListener { tarihSec(false) }
        binding.btnRaporla.setOnClickListener { raporuHesaplaSupabase() }
        binding.btnUrunRaporPdf.setOnClickListener { urunRaporPdfUret() }
    }

    private fun tarihSec(isBaslangic: Boolean) {
        val cal = Calendar.getInstance()
        cal.timeInMillis = if (isBaslangic) baslangicTarih else bitisTarih
        DatePickerDialog(requireContext(), { _, y, m, d ->
            val nCal = Calendar.getInstance()
            nCal.set(y, m, d)
            if (isBaslangic) {
                nCal.set(Calendar.HOUR_OF_DAY, 0); nCal.set(Calendar.MINUTE, 0)
                baslangicTarih = nCal.timeInMillis
            } else {
                nCal.set(Calendar.HOUR_OF_DAY, 23); nCal.set(Calendar.MINUTE, 59)
                bitisTarih = nCal.timeInMillis
            }
            tarihleriGuncelle()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun initializeReportDates() {
        val now = Calendar.getInstance()
        if (FiscalYearManager.activeYear == now.get(Calendar.YEAR)) {
            now.set(Calendar.DAY_OF_MONTH, 1)
            now.set(Calendar.HOUR_OF_DAY, 0)
            now.set(Calendar.MINUTE, 0)
            now.set(Calendar.SECOND, 0)
            now.set(Calendar.MILLISECOND, 0)
            baslangicTarih = now.timeInMillis
            bitisTarih = System.currentTimeMillis()
        } else {
            val first = Calendar.getInstance().apply {
                clear()
                set(FiscalYearManager.activeYear, Calendar.JANUARY, 1, 0, 0, 0)
            }
            val last = Calendar.getInstance().apply {
                clear()
                set(FiscalYearManager.activeYear, Calendar.DECEMBER, 31, 23, 59, 59)
            }
            baslangicTarih = first.timeInMillis
            bitisTarih = last.timeInMillis
        }
    }

    private fun supabaseTimestamp(millis: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(millis))

    private fun tarihleriGuncelle() {
        binding.btnBaslangicTarih.text = sdf.format(Date(baslangicTarih))
        binding.btnBitisTarih.text = sdf.format(Date(bitisTarih))
    }

    private fun setupFiscalYearControls() {
        val activeYear = FiscalYearManager.activeYear
        binding.tvAktifMaliYil.text = "Aktif mali yıl: $activeYear"
        val targetYears = FiscalYearManager.availableYears().filter { it != activeYear }
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, targetYears.map { it.toString() })
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerDevirYil.adapter = adapter
        binding.btnDevirYap.setOnClickListener {
            val targetYear = targetYears.getOrNull(binding.spinnerDevirYil.selectedItemPosition) ?: return@setOnClickListener
            AlertDialog.Builder(requireContext())
                .setTitle("Mali yıl devri")
                .setMessage("$activeYear yılındaki cari bakiyeleri ve stok miktarlarını $targetYear yılına açılış değeri olarak aktaralım mı? İşlem tekrar çalıştırılırsa kayıtlar çoğaltılmaz.")
                .setNegativeButton("VAZGEÇ", null)
                .setPositiveButton("DEVRET") { _, _ -> devirYap(activeYear, targetYear) }
                .show()
        }
    }

    private fun devirYap(kaynakYil: Int, hedefYil: Int) {
        binding.btnDevirYap.isEnabled = false
        lifecycleScope.launch {
            try {
                SupabaseClientProvider.client.postgrest.rpc(
                    "devret_yil",
                    buildJsonObject {
                        put("p_kaynak_yil", kaynakYil)
                        put("p_hedef_yil", hedefYil)
                    }
                )
                if (_binding != null) {
                    Toast.makeText(requireContext(), "$kaynakYil → $hedefYil devir işlemi tamamlandı", Toast.LENGTH_LONG).show()
                    binding.btnDevirYap.isEnabled = true
                }
            } catch (e: Exception) {
                if (_binding != null) {
                    binding.btnDevirYap.isEnabled = true
                    Toast.makeText(requireContext(), "Devir yapılamadı: ${e.message}", Toast.LENGTH_LONG).show()
                }
                Log.e("SupabaseError", "Mali yıl devri hatası", e)
            }
        }
    }

    // 1. SUPABASE OKUMA: Cari Gruplar
    private fun loadGruplarSupabase() {
        lifecycleScope.launch {
            try {
                val res = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cari_gruplari").let { com.irem.takip.data.repository.OfflineSyncManager.parseList<CariGroup>(it) }
                if (_binding == null) return@launch
                gruplar.clear()
                gruplar.add(CariGroup("all", "Tüm Gruplar"))
                gruplar.addAll(res)
                
                val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, gruplar.map { it.name })
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                binding.spinnerRaporGrup.adapter = adapter
            } catch (e: Exception) {
                Log.e("SupabaseError", "Gruplar yüklenemedi: ${e.message}")
            }
        }
    }

    // 2. SUPABASE OKUMA: Ürün Grupları (Kategoriler)
    private fun loadUrunGruplariSupabase() {
        lifecycleScope.launch {
            try {
                val res = com.irem.takip.data.repository.OfflineSyncManager.getCollection("urun_gruplari").let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Category>(it) }
                if (_binding == null) return@launch
                
                val urunGruplari = mutableListOf<String>()
                urunGruplari.add("Tüm Kategoriler")
                urunGruplari.addAll(res.map { it.name })
                
                val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, urunGruplari)
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                binding.spinnerUrunGrup.adapter = adapter
            } catch (e: Exception) {
                Log.e("SupabaseError", "Kategoriler yüklenemedi: ${e.message}")
            }
        }
    }

    // 3. FİLTRELİ & HATA VERMEYEN RAPOR HESAPLAMA
    private fun raporuHesaplaSupabase() {
        lifecycleScope.launch {
            try {
                // --- A) CARİ GRUP FİLTRESİ ---
                val selectedGroupIndex = binding.spinnerRaporGrup.selectedItemPosition
                var gecerliCariIdleri: Set<String>? = null

                if (selectedGroupIndex > 0 && selectedGroupIndex < gruplar.size) {
                    val secilenGrup = gruplar[selectedGroupIndex]
                    try {
                        val cariler = SupabaseClientProvider.client.postgrest["cariler"].select {
                            filter {
                            eq("yil", FiscalYearManager.activeYear)
                                or {
                                    eq("grup_id", secilenGrup.id)
                                    eq("grup_adi", secilenGrup.name)
                                }
                            }
                        }.decodeList<Cari>()
                        gecerliCariIdleri = cariler.mapNotNull { it.id }.toSet()
                    } catch (e: Exception) {
                        Log.e("SupabaseError", "Grup carileri filtreleme hatası: ${e.message}")
                    }
                }

                // --- B) CARİ HAREKETLERİNİ ÇEKME VE SÜZME ---
                val hareketler = SupabaseClientProvider.client.postgrest["tahsilatlar"].select {
                    filter {
                            eq("yil", FiscalYearManager.activeYear)
                        gte("tarih", supabaseTimestamp(baslangicTarih))
                        lte("tarih", supabaseTimestamp(bitisTarih))
                    }
                }.decodeList<CariHareket>()

                if (_binding == null) return@launch

                val gecerliHareketler = hareketler.filter { h ->
                    if (h.deleted == true) return@filter false
                    if (gecerliCariIdleri != null) {
                        val cId = h.cariId ?: ""
                        gecerliCariIdleri.contains(cId)
                    } else {
                        true
                    }
                }

                var toplamSatis = 0.0
                var toplamAlim = 0.0
                var toplamTahsilat = 0.0
                var toplamIndirim = 0.0
                var toplamIslemSayisi = 0

                gecerliHareketler.forEach { h ->
                    val tutar = h.signedTutar
                    val aciklama = (h.aciklama ?: "").lowercase(Locale("tr", "TR")).trim()
                    val tur = (h.tur ?: "").lowercase(Locale("tr", "TR")).trim()
                    val hasRef = !h.refId.isNullOrBlank()

                    // Belge ve ödeme hareketlerini açıklamadan ayır. Böylece "Satış Tahsilatı"
                    // satış toplamına, "Alım Ödemesi" alım toplamına yanlışlıkla eklenmez.
                    val isAlimFaturasi = aciklama.contains("mal alım faturası") ||
                            aciklama.contains("mal alim faturasi")
                    val isAlimOdeme = aciklama.contains("alım ödemesi") ||
                            aciklama.contains("alim odemesi")
                    val isSatisFaturasi = aciklama.contains("satış fişi") ||
                            aciklama.contains("satis fisi")
                    val isSatisTahsilati = aciklama.contains("satış tahsilatı") ||
                            aciklama.contains("satis tahsilati")
                    val isManuelTahsilat = !hasRef && (
                            tur.contains("tahsilat") || tur.contains("alacak") || tutar < 0
                    )

                    when {
                        isAlimFaturasi && !isAlimOdeme -> {
                            toplamAlim += kotlin.math.abs(tutar)
                            toplamIslemSayisi++
                        }
                        isSatisFaturasi && !isSatisTahsilati -> {
                            toplamSatis += kotlin.math.abs(tutar)
                            toplamIslemSayisi++
                        }
                        isSatisTahsilati || isManuelTahsilat -> {
                            toplamTahsilat += kotlin.math.abs(tutar)
                            toplamIndirim += h.indirimTutari
                            toplamIslemSayisi++
                        }
                    }
                }

                binding.tvToplamSatis.text = "${toplamSatis.fmt()} ₺"
                binding.tvToplamAlim.text = "${toplamAlim.fmt()} ₺"
                binding.tvToplamTahsilat.text = "${toplamTahsilat.fmt()} ₺"
                
                val brutKar = toplamSatis - toplamAlim
                binding.tvNetKar.text = "${brutKar.fmt()} ₺"
                binding.tvNetKar.setTextColor(if (brutKar < 0) Color.parseColor("#E53935") else Color.parseColor("#2E7D32"))

                setupPieChart(toplamSatis, toplamAlim, toplamTahsilat)

                // --- C) ÜRÜN BAZLI DETAY RAPORU ---
                try {
                    val satislar = SupabaseClientProvider.client.postgrest["satislar"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Satis>()
                        .filter { it.yil == FiscalYearManager.activeYear && it.deleted != true && (it.tarih) in baslangicTarih..bitisTarih }

                    val selectedCategory = binding.spinnerUrunGrup.selectedItem?.toString().orEmpty()
                    val allowedProductIds: Set<String>? = if (selectedCategory.isNotBlank() && selectedCategory != "Tüm Kategoriler") {
                        SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<com.irem.takip.model.Product>()
                        .filter { it.yil == FiscalYearManager.activeYear && it.category == selectedCategory }
                        .map { it.id }.toSet()
                    } else null

                    val urunMap = mutableMapOf<String, Pair<Int, Double>>()

                    satislar.forEach { s ->
                        // Grup filtresi varsa satışın carisini kontrol et
                        if (gecerliCariIdleri != null) {
                            val cId = s.cariId ?: ""
                            if (cId.isNotEmpty() && !gecerliCariIdleri.contains(cId)) {
                                return@forEach
                            }
                        }

                        // Sadece "satis_" ile başlayan veya tutarı 0'dan büyük olan belgeleri ürün satış raporuna dahil et
                        val docId = s.id ?: ""
                        val isSatis = docId.startsWith("satis_") || docId.startsWith("satislar_")
                        if (!isSatis && docId.startsWith("alim_")) return@forEach

                        s.urunler.orEmpty().forEach { u ->
                            val urunAd = u.urunAd ?: return@forEach
                            if (allowedProductIds != null && u.productId !in allowedProductIds) return@forEach
                            val m = urunMap[urunAd] ?: Pair(0, 0.0)
                            urunMap[urunAd] = Pair(m.first + u.adet, m.second + u.satirToplam)
                        }
                    }

                    urunRaporSonuclari = urunMap.map { Triple(it.key, it.value.first, it.value.second) }
                        .sortedByDescending { it.second }

                    if (urunRaporSonuclari.isNotEmpty()) {
                        binding.btnUrunRaporPdf.visibility = View.VISIBLE
                        setupBarChart(urunRaporSonuclari.take(5))
                        
                        val sb = StringBuilder()
                        urunRaporSonuclari.take(25).forEach { 
                            sb.append("${it.first}: ${it.second} Adet - ${it.third.fmt()} TL\n")
                        }
                        if (urunRaporSonuclari.size > 25) sb.append("\n... (Tüm liste için PDF oluşturun)")
                        binding.tvUrunSatisRaporu.text = sb.toString()
                    } else {
                        binding.btnUrunRaporPdf.visibility = View.GONE
                        binding.barChartUrunler.clear()
                        binding.tvUrunSatisRaporu.text = "Seçilen kriterlerde satış bulunamadı."
                    }
                } catch (e: Exception) {
                    Log.e("SupabaseError", "Ürün detay raporu hatası: ${e.message}")
                    if (_binding != null) {
                        binding.tvUrunSatisRaporu.text = "Ürün detayları yüklenemedi."
                    }
                }

            } catch (e: Exception) {
                if (_binding != null) {
                    Toast.makeText(requireContext(), "Rapor hatası: ${e.message}", Toast.LENGTH_SHORT).show()
                }
                Log.e("SupabaseError", "Rapor hesaplama hatası: ${e.message}")
            }
        }
    }

    private fun setupPieChart(satis: Double, alim: Double, tahsilat: Double) {
        val entries = ArrayList<PieEntry>()
        if (satis > 0) entries.add(PieEntry(satis.toFloat(), "Satış"))
        if (alim > 0) entries.add(PieEntry(alim.toFloat(), "Alım"))
        if (tahsilat > 0) entries.add(PieEntry(tahsilat.toFloat(), "Tahsilat"))

        if (entries.isEmpty()) {
            binding.pieChartRapor.clear()
            return
        }

        val dataSet = PieDataSet(entries, "")
        dataSet.colors = listOf(
            Color.parseColor("#2196F3"), // Satış (primary)
            Color.parseColor("#E53935"), // Alım (color_borc)
            Color.parseColor("#2E7D32")  // Tahsilat (color_alacak)
        )
        dataSet.valueTextSize = 12f
        dataSet.valueTextColor = Color.WHITE
        
        val data = PieData(dataSet)
        binding.pieChartRapor.data = data
        binding.pieChartRapor.description.isEnabled = false
        binding.pieChartRapor.centerText = "Finansal Dağılım"
        binding.pieChartRapor.setCenterTextSize(14f)
        binding.pieChartRapor.setEntryLabelColor(Color.WHITE)
        binding.pieChartRapor.animateY(1000)
        binding.pieChartRapor.invalidate()
    }

    private fun setupBarChart(topProducts: List<Triple<String, Int, Double>>) {
        val entries = ArrayList<BarEntry>()
        val labels = ArrayList<String>()

        topProducts.forEachIndexed { index, triple ->
            entries.add(BarEntry(index.toFloat(), triple.third.toFloat()))
            labels.add(if (triple.first.length > 10) triple.first.take(8) + ".." else triple.first)
        }

        val dataSet = BarDataSet(entries, "En Çok Ciro Yapan 5 Ürün")
        dataSet.color = Color.parseColor("#64B5F6") // primary_light
        dataSet.valueTextSize = 10f

        val data = BarData(dataSet)
        binding.barChartUrunler.data = data
        binding.barChartUrunler.description.isEnabled = false
        
        val xAxis = binding.barChartUrunler.xAxis
        xAxis.valueFormatter = object : ValueFormatter() {
            override fun getFormattedValue(value: Float): String {
                val index = value.toInt()
                return if (index >= 0 && index < labels.size) labels[index] else ""
            }
        }
        xAxis.position = com.github.mikephil.charting.components.XAxis.XAxisPosition.BOTTOM
        xAxis.granularity = 1f
        xAxis.setDrawGridLines(false)

        binding.barChartUrunler.axisLeft.axisMinimum = 0f
        binding.barChartUrunler.axisRight.isEnabled = false
        binding.barChartUrunler.animateY(1000)
        binding.barChartUrunler.invalidate()
    }

    // MULTI-PAGE (Çok Sayfalı) PDF ÜRETİMİ
    private fun urunRaporPdfUret() {
        if (urunRaporSonuclari.isEmpty()) return
        
        val pdf = PdfDocument()
        val paint = Paint()
        var pageNum = 1
        var pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNum).create()
        var page = pdf.startPage(pageInfo)
        var canvas = page.canvas
        var yPos = 50f

        fun drawHeader() {
            paint.isFakeBoldText = true; paint.textSize = 16f
            canvas.drawText("ÜRÜN BAZINDA SATIŞ RAPORU", 180f, yPos, paint)
            yPos += 40f
            paint.textSize = 12f; paint.isFakeBoldText = false
            canvas.drawText("Tarih Aralığı: ${sdf.format(Date(baslangicTarih))} - ${sdf.format(Date(bitisTarih))}", 50f, yPos, paint)
            yPos += 30f

            paint.isFakeBoldText = true
            canvas.drawText("Ürün Adı", 50f, yPos, paint)
            canvas.drawText("Adet", 370f, yPos, paint)
            canvas.drawText("Tutar", 440f, yPos, paint)
            yPos += 20f
            canvas.drawLine(40f, yPos, 555f, yPos, paint)
            yPos += 25f
            paint.isFakeBoldText = false
        }

        drawHeader()

        var gAdet = 0
        var gTutar = 0.0

        urunRaporSonuclari.forEach { (ad, adet, tutar) ->
            if (yPos > 780f) {
                pdf.finishPage(page)
                pageNum++
                pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNum).create()
                page = pdf.startPage(pageInfo)
                canvas = page.canvas
                yPos = 50f
                drawHeader()
            }
            
            val adKisa = if (ad.length > 30) ad.take(28) + ".." else ad
            canvas.drawText(adKisa, 50f, yPos, paint)
            canvas.drawText(adet.toString(), 370f, yPos, paint)
            canvas.drawText("${tutar.fmt()} TL", 440f, yPos, paint)
            yPos += 22f
            
            gAdet += adet
            gTutar += tutar
        }

        if (yPos > 760f) {
            pdf.finishPage(page)
            pageNum++
            pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNum).create()
            page = pdf.startPage(pageInfo)
            canvas = page.canvas
            yPos = 50f
        }

        yPos += 15f
        canvas.drawLine(40f, yPos, 555f, yPos, paint)
        yPos += 25f
        paint.isFakeBoldText = true
        canvas.drawText("GENEL TOPLAM:", 50f, yPos, paint)
        canvas.drawText("$gAdet", 370f, yPos, paint)
        canvas.drawText("${gTutar.fmt()} TL", 440f, yPos, paint)

        pdf.finishPage(page)

        try {
            val file = File(requireContext().cacheDir, "UrunRaporu_${System.currentTimeMillis()}.pdf")
            pdf.writeTo(FileOutputStream(file))
            pdf.close()
            
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Paylaş"))
        } catch (e: Exception) { 
            pdf.close() 
            Log.e("PDFError", "PDF oluşturma hatası: ${e.message}")
        }
    }

    override fun onDestroyView() { 
        super.onDestroyView()
        _binding = null 
    }
}
