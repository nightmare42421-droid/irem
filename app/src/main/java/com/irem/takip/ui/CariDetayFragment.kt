package com.irem.takip.ui

import com.irem.takip.FiscalYearManager

import io.github.jan.supabase.postgrest.postgrest

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.app.DatePickerDialog
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager

import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.data.repository.DbValue
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.HareketAdapter
import com.irem.takip.data.repository.SupabaseRepository
import com.irem.takip.databinding.DialogNakitBinding
import com.irem.takip.databinding.FragmentCariDetayBinding
import com.irem.takip.model.Cari
import com.irem.takip.model.CariHareket
import com.irem.takip.model.Satis
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

class CariDetayFragment : Fragment(R.layout.fragment_cari_detay) {
    private var _binding: FragmentCariDetayBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance()
    private val repository = SupabaseRepository()
    private val hareketler = mutableListOf<CariHareket>()
    private var cariId = ""
    private var cariAd = ""
    private var adapter: HareketAdapter? = null
    private var guncelBakiye = 0.0

    private fun Double.fmt(): String {
        val symbols = DecimalFormatSymbols(Locale("tr", "TR"))
        symbols.groupingSeparator = '.'
        symbols.decimalSeparator = ','
        return DecimalFormat("#,##0.00", symbols).format(this)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCariDetayBinding.bind(view)

        cariId = arguments?.getString("cariId") ?: ""
        cariAd = arguments?.getString("name") ?: arguments?.getString("cariAd") ?: ""

        lifecycleScope.launch {
            try {
                val c = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler") {
                    SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", cariId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                }.find { it.id == cariId && it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch

                if (c != null) {
                    if (cariAd.isEmpty()) cariAd = c.name
                    binding.tvDetayCariAd.text = cariAd
                    setupWhatsapp(c.phone)
                } else {
                    binding.tvDetayCariAd.text = cariAd
                }
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Cari detay okunurken hata: ${e.message}")
            }
        }

        binding.rvCariHareketler.layoutManager = LinearLayoutManager(requireContext())

        adapter = HareketAdapter(hareketler,
            onEdit = { h -> hareketDuzenleDialog(h) },
            onDelete = { h -> hareketSilOnayi(h) },
            onPdf = { h ->
                val tur = h.tur ?: ""
                val aciklama = h.aciklama ?: ""
                val tutar = h.signedTutar
                if (h.refId != null && (aciklama.contains("Satış", ignoreCase = true) || tur.equals("BORÇ", ignoreCase = true))) {
                    pdfSecimDialog(h)
                } else {
                    tekPdfUret(tutar, aciklama.ifEmpty { tur }, guncelBakiye, h.indirimTutari)
                }
            }
        )
        binding.rvCariHareketler.adapter = adapter

        verileriYukleSupabase()

        binding.btnTahsilatEkle.setOnClickListener { nakitDialog(false) }
        binding.btnBorcEkle.setOnClickListener { nakitDialog(true) }
        binding.btnEkstre.setOnClickListener { ekstreTarihDialog() }
    }

    override fun onResume() {
        super.onResume()
        verileriYukleSupabase()
    }

    private fun setupWhatsapp(telefon: String) {
        if (_binding == null) return
        if (telefon.isNotEmpty()) {
            binding.btnWhatsappDetay.visibility = View.VISIBLE
            binding.btnWhatsappDetay.setOnClickListener {
                val numara = telefon.replace("[^0-9]".toRegex(), "")
                val turNumara = when {
                    numara.startsWith("90") -> numara
                    numara.startsWith("0") -> "90${numara.substring(1)}"
                    else -> "90$numara"
                }
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$turNumara")))
            }
        } else {
            binding.btnWhatsappDetay.visibility = View.GONE
        }
    }

    private fun verileriYukleSupabase() {
        if (cariId.isEmpty()) return

        lifecycleScope.launch {
            try {
                val cari = SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", cariId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                    .find { it.id == cariId && it.yil == FiscalYearManager.activeYear }
                val list = SupabaseClientProvider.client.postgrest["tahsilatlar"].select { filter { eq("cari_id", cariId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<CariHareket>()
                    .filter { it.cariId == cariId && it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch

                hareketler.clear()
                hareketler.addAll(list)
                hareketler.sortByDescending { it.tarih }

                // cariler tablosundaki bakiye alanı tüm işlemler sonucunda SupabaseDataStore tarafından güncel tutulur.
                guncelBakiye = cari?.balance ?: 0.0

                adapter?.notifyDataSetChanged()
                binding.tvDetayBakiye.text = "${guncelBakiye.fmt()} TL"

                if (guncelBakiye < 0) {
                    binding.tvDetayBakiye.setTextColor(Color.RED)
                } else if (guncelBakiye > 0) {
                    binding.tvDetayBakiye.setTextColor(Color.parseColor("#1976D2"))
                } else {
                    binding.tvDetayBakiye.setTextColor(Color.BLACK)
                }

            } catch (e: Exception) {
                Log.e("SupabaseRead", "Cari Hareketler yuklenemedi: ${e.message}")
            }
        }
    }

    private fun nakitDialog(borclandirma: Boolean) {
        val dv = DialogNakitBinding.inflate(layoutInflater)
        var secilenTarih = FiscalYearManager.defaultDateMillis()
        dv.tvDialogTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(secilenTarih))

        dv.tvDialogBakiye.visibility = View.VISIBLE
        dv.tvDialogBakiye.text = "Mevcut Bakiye: ${guncelBakiye.fmt()} TL"
        dv.tvDialogBakiye.setTextColor(if (guncelBakiye < 0) Color.RED else if (guncelBakiye > 0) Color.parseColor("#1976D2") else Color.BLACK)

        dv.tvDialogTarih.setOnClickListener {
            val c = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, y, m, d ->
                val cal = Calendar.getInstance().apply { set(y, m, d) }
                secilenTarih = cal.timeInMillis
                dv.tvDialogTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(secilenTarih))
            }, c.get(Calendar.YEAR),
            c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
        }

        AlertDialog.Builder(requireContext())
            .setTitle(if (borclandirma) "Borçlandır" else "Tahsilat Ekle")
            .setView(dv.root)
            .setPositiveButton("KAYDET") { _, _ ->
                val tutarStr = dv.etDialogTutar.text.toString().replace(",", ".")
                val tutar = tutarStr.toDoubleOrNull() ?: 0.0
                if (tutar <= 0) return@setPositiveButton

                val indirimStr = dv.etDialogIndirim.text.toString().replace(",", ".")
                val indirim = indirimStr.toDoubleOrNull() ?: 0.0

                val finalTutar = if (borclandirma) tutar else -(tutar + indirim)
                val dbTutar = tutar
                val aciklama = dv.etDialogAciklama.text.toString().trim().ifEmpty {
                    if (borclandirma) "Borçlandırma" else "Tahsilat"
                }

                val hareketId = UUID.randomUUID().toString()
                val hareket = CariHareket(
                    id = hareketId,
                    cariId = cariId,
                    tarih = secilenTarih,
                    aciklama = aciklama,
                    tur = if (borclandirma) "BORÇ" else "TAHSİLAT",
                    tutar = dbTutar,
                    yil = FiscalYearManager.activeYear,
                    indirimStr = if (indirim > 0) indirim.toString() else null
                )

                val anlikMevcutBakiye = hareketler.filter { it.deleted != true }.sumOf { it.signedTutar - it.indirimTutari }
                val makbuzBakiyesi = anlikMevcutBakiye + finalTutar

                lifecycleScope.launch {
                    try {
                        com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("tahsilatlar").document(hareket.id).set(hareket).await()
                        val cari = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Cari>("cariler", forceRefresh = true) {
                            SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", cariId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Cari>()
                        }.find { it.id == cariId && it.yil == FiscalYearManager.activeYear }
                        if (cari != null) {
                            val map = mapOf("bakiye" to cari.balance + finalTutar)
                            com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("cariler").document(cariId).update(map).await()
                        }
                        verileriYukleSupabase()
                        // PDF'de kullanıcının girdiği tahsilat tutarını göster; indirim ayrıca gösterilir.
                        tekPdfUret(if (borclandirma) dbTutar else -dbTutar, aciklama, makbuzBakiyesi, indirim)
                    } catch (e: Exception) {
                        Log.e("SupabaseError", "Nakit hareketi Supabase kayit hatasi: ${e.message}")
                        Toast.makeText(context, "Hareket kaydedilemedi: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }.setNegativeButton("İptal", null).show()
    }

    private fun ekstreTarihDialog() {
        if (hareketler.isEmpty()) {
            Toast.makeText(context, "Hareket bulunamadı!", Toast.LENGTH_SHORT).show()
            return
        }
        val secenekler = arrayOf("Tüm Hareketler", "Bu Ay", "Bu Yıl", "Tarih Aralığı Seç")
        AlertDialog.Builder(requireContext())
            .setTitle("Ekstre Aralığı")
            .setItems(secenekler) { _, which ->
                val cal = Calendar.getInstance()
                when (which) {
                    0 -> ekstrePdfUret(null, null)
                    1 -> {
                        cal.set(Calendar.DAY_OF_MONTH, 1)
                        cal.set(Calendar.HOUR_OF_DAY, 0)
                        cal.set(Calendar.MINUTE, 0)
                        ekstrePdfUret(cal.timeInMillis, System.currentTimeMillis())
                    }
                    2 -> {
                        cal.set(Calendar.DAY_OF_YEAR, 1)
                        cal.set(Calendar.HOUR_OF_DAY, 0)
                        cal.set(Calendar.MINUTE, 0)
                        ekstrePdfUret(cal.timeInMillis, System.currentTimeMillis())
                    }
                    3 -> tarihAralığiSec()
                }
            }.setNegativeButton("İptal", null).show()
    }

    private fun tarihAralığiSec() {
        val cal = Calendar.getInstance()
        DatePickerDialog(requireContext(), { _, y, m, d ->
            cal.set(y, m, d, 0, 0, 0)
            val baslangic = cal.timeInMillis
            val cal2 = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, y2, m2, d2 ->
                cal2.set(y2, m2, d2, 23, 59, 59)
                ekstrePdfUret(baslangic, cal2.timeInMillis)
            }, cal2.get(Calendar.YEAR), cal2.get(Calendar.MONTH), cal2.get(Calendar.DAY_OF_MONTH)).apply { setTitle("Bitiş Tarihi") }.show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply { setTitle("Başlangıç Tarihi") }.show()
    }

    private fun ekstrePdfUret(baslangicTarih: Long?, bitisTarih: Long?) {
        if (hareketler.isEmpty()) return
        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        val pdf = PdfDocument()
        val paint = Paint()
        val pageWidth = 595
        val pageHeight = 842
        val maxSatirPerPage = 24

        val tumHareketler = hareketler.sortedBy { it.tarih }

        val oncekiBakiye = if (baslangicTarih != null) {
            tumHareketler.filter { it.tarih < baslangicTarih && it.deleted != true }.sumOf { it.signedTutar - it.indirimTutari }
        } else 0.0

        val filtreliHareketler = if (baslangicTarih != null && bitisTarih != null) {
            tumHareketler.filter { it.tarih in baslangicTarih..bitisTarih }
        } else tumHareketler

        var currentPage = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPage).create())
        var canvas = page.canvas
        var yPos = 60f

        fun drawHeader() {
            paint.isFakeBoldText = true
            paint.textSize = 22f; paint.color = Color.BLACK
            canvas.drawText("HESAP EKSTRESİ", 180f, yPos, paint)
            yPos += 45f
            paint.textSize = 13f
            paint.isFakeBoldText = false
            canvas.drawText("Müşteri: $cariAd", 40f, yPos, paint)
            paint.textSize = 11f
            canvas.drawText("Tarih: ${sdf.format(Date())}", 440f, yPos, paint)
            yPos += 20f
            if (baslangicTarih != null && bitisTarih != null) {
                paint.textSize = 10f
                paint.color = Color.DKGRAY
                canvas.drawText("Dönem: ${sdf.format(Date(baslangicTarih as Long))} - ${sdf.format(Date(bitisTarih as Long))}", 40f, yPos, paint)
                yPos += 15f
                paint.color = Color.BLACK
            }
            if (baslangicTarih != null && oncekiBakiye != 0.0) {
                paint.textSize = 11f
                paint.isFakeBoldText = true
                paint.color = if (oncekiBakiye > 0) Color.RED else Color.parseColor("#2E7D32")
                canvas.drawText("Önceki Bakiye: ${oncekiBakiye.fmt()} TL", 40f, yPos, paint)
                yPos += 20f
                paint.color = Color.BLACK
            }
            yPos += 5f
            paint.isFakeBoldText = true; paint.strokeWidth = 1f; paint.textSize = 10f
            canvas.drawLine(40f, yPos, 555f, yPos, paint)
            yPos += 15f

            canvas.drawText("TARİH", 40f, yPos, paint)
            canvas.drawText("AÇIKLAMA", 120f, yPos, paint)
            canvas.drawText("BORÇ", 310f, yPos, paint)
            canvas.drawText("TAHSİLAT", 390f, yPos, paint)
            canvas.drawText("BAKİYE", 480f, yPos, paint)

            yPos += 15f
            canvas.drawLine(40f, yPos, 555f, yPos, paint)
            yPos += 25f
        }

        drawHeader()
        paint.isFakeBoldText = false
        paint.textSize = 10f

        var tBorc = 0.0
        var tTahsilat = 0.0
        var tIndirim = 0.0
        var satirSayisi = 0

        var anlikHareketliBakiye = oncekiBakiye

        filtreliHareketler.forEach { h ->
            if (satirSayisi >= maxSatirPerPage) {
                pdf.finishPage(page)
                currentPage++; satirSayisi = 0
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPage).create())
                canvas = page.canvas
                yPos = 60f; drawHeader(); paint.isFakeBoldText = false; paint.textSize = 10f
                paint.color = Color.BLACK
            }

            val tutar = h.signedTutar
            val indirim = h.indirimTutari
            val aciklamaBase = h.aciklama ?: ""
            val aciklama = aciklamaBase + if (indirim > 0) " (İnd: ${indirim.fmt()})" else ""

            anlikHareketliBakiye += (tutar - indirim)

            canvas.drawText(SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(h.tarih)), 40f, yPos, paint)
            canvas.drawText(if (aciklama.length > 25) aciklama.take(23) + "..." else aciklama, 120f, yPos, paint)

            if (tutar > 0) {
                canvas.drawText(tutar.fmt(), 310f, yPos, paint)
                tBorc += tutar
            } else {
                canvas.drawText(abs(tutar).fmt(), 390f, yPos, paint)
                tTahsilat += abs(tutar)
                tIndirim += indirim
            }

            canvas.drawText("${anlikHareketliBakiye.fmt()} TL", 480f, yPos, paint)

            yPos += 20f
            satirSayisi++
        }

        yPos += 15f
        canvas.drawLine(280f, yPos, 555f, yPos, paint); yPos += 25f
        paint.isFakeBoldText = true
        paint.color = Color.BLACK
        canvas.drawText("TOPLAM BORÇ:", 280f, yPos, paint); canvas.drawText("${tBorc.fmt()} TL", 450f, yPos, paint)
        yPos += 20f
        canvas.drawText("TOPLAM TAHSİLAT:", 280f, yPos, paint); canvas.drawText("${tTahsilat.fmt()} TL", 450f, yPos, paint)
        if (tIndirim > 0) {
            yPos += 15f
            canvas.drawText("TOPLAM İNDİRİM:", 280f, yPos, paint); canvas.drawText("${tIndirim.fmt()} TL", 450f, yPos, paint)
        }
        yPos += 25f
        val donemSonuBakiye = oncekiBakiye + tBorc - tTahsilat - tIndirim
        paint.textSize = 14f
        paint.color = if (donemSonuBakiye < 0) Color.RED else Color.parseColor("#1976D2")
        canvas.drawText("DÖNEM SONU BAKİYE:", 250f, yPos, paint)
        canvas.drawText("${donemSonuBakiye.fmt()} TL", 450f, yPos, paint)

        pdf.finishPage(page)
        paylasPdf(pdf, "Ekstre_${cariAd.replace(" ", "_")}")
    }

    private fun tekPdfUret(tutar: Double, not: String, bakiye: Double, indirim: Double = 0.0) {
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 450, 1).create())
        val canvas = page.canvas
        val paint = Paint()
        paint.isFakeBoldText = true
        paint.textSize = 17f
        canvas.drawText("TAHSİLAT MAKBUZU", 60f, 50f, paint)
        paint.isFakeBoldText = false
        paint.textSize = 11f
        var y = 100f
        canvas.drawText("Müşteri: $cariAd", 25f, y, paint)
        y += 30f
        canvas.drawText("İşlem: ${if(tutar < 0) "Tahsilat" else "Borçlandırma"}", 25f, y, paint)
        y += 30f
        // tutar, veritabanındaki tahsilat ana tutarıdır; indirim burada tekrar düşülmez.
        val anaTutar = abs(tutar)
        val tutarEtiketi = if (tutar < 0) "Tahsilat Tutarı" else "Borç Tutarı"
        canvas.drawText("$tutarEtiketi: ${anaTutar.fmt()} TL", 25f, y, paint)
        if (indirim > 0) {
            y += 30f
            canvas.drawText("İndirim: ${indirim.fmt()} TL", 25f, y, paint)
            y += 30f
            canvas.drawText("Bakiye Etkisi: ${(anaTutar + indirim).fmt()} TL", 25f, y, paint)
        }
        y += 30f
        canvas.drawText("Açıklama: $not", 25f, y, paint)
        y += 40f
        paint.isFakeBoldText = true
        paint.textSize = 13f
        paint.color = if (bakiye < 0) Color.RED else Color.parseColor("#1976D2")
        canvas.drawText("GÜNCEL BAKİYE: ${bakiye.fmt()} TL", 25f, y, paint)
        pdf.finishPage(page)
        paylasPdf(pdf, "Makbuz_${System.currentTimeMillis()}")
    }

    private fun paylasPdf(pdf: PdfDocument, isim: String) {
        try {
            val file = File(requireContext().cacheDir, "$isim.pdf")
            pdf.writeTo(FileOutputStream(file)); pdf.close()
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "application/pdf"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "Paylaş"))
        } catch (e: Exception) { Log.e("PDF_HATA", e.message ?: "") }
    }

    private fun hareketDuzenleDialog(h: CariHareket) {
        val dv = DialogNakitBinding.inflate(layoutInflater)
            val mevcutTutar = h.tutar ?: 0.0
            val isAlacak = h.tur?.equals("TAHSİLAT", ignoreCase = true) == true || h.tur?.equals("ALACAK", ignoreCase = true) == true
        dv.etDialogTutar.setText(abs(mevcutTutar).toString())
        if (h.indirimTutari > 0) dv.etDialogIndirim.setText(h.indirimTutari.toString())
        dv.etDialogAciklama.setText(h.aciklama ?: "")
        var secilenTarih = h.tarih
        dv.tvDialogTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(h.tarih))
        dv.tvDialogTarih.setOnClickListener {
            val c = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, y, m, d ->
                val cal = Calendar.getInstance().apply { set(y, m, d) }
                secilenTarih = cal.timeInMillis
                dv.tvDialogTarih.text = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(secilenTarih))
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
        }
        AlertDialog.Builder(requireContext()).setTitle("Hareketi Düzenle").setView(dv.root).setPositiveButton("GÜNCELLE") { _, _ ->
            val tutarStr = dv.etDialogTutar.text.toString().replace(",", ".")
            val tutar = tutarStr.toDoubleOrNull() ?: 0.0
            val finalTutar = tutar

            val indirimStrInput = dv.etDialogIndirim.text.toString().replace(",", ".")
            val indirim = indirimStrInput.toDoubleOrNull() ?: 0.0

            lifecycleScope.launch {
                try {
                    val isoTarih = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }.format(java.util.Date(secilenTarih))

                    val updateMap = mapOf(
                        "tutar" to finalTutar,
                        "aciklama" to dv.etDialogAciklama.text.toString(),
                        "tarih" to isoTarih,
                        "islem_turu" to if (isAlacak) "TAHSİLAT" else "BORÇ",
                        "odeme_turu" to if (indirim > 0) indirim.toString() else ""
                    )
                    com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                        .collection("tahsilatlar")
                        .document(h.id)
                        .update(updateMap)
                        .await()
                    
                    // Bakiyeyi de güncellememiz gerekir (Eski tutar ile yeni tutar farkı kadar)
                    val fark = finalTutar - (h.tutar ?: 0.0)
                    val bakiyeFarki = if (isAlacak) -fark else fark
                    
                    val cari = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cariler")
                        .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Cari>(it) }
                        .find { it.id == h.cariId && it.yil == FiscalYearManager.activeYear }
                        
                    if (cari != null && bakiyeFarki != 0.0) {
                        com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                            .collection("cariler")
                            .document(h.cariId)
                            .update(mapOf("bakiye" to cari.balance + bakiyeFarki))
                            .await()
                    }
                    
                    verileriYukleSupabase()
                } catch (e: Exception) {
                    Log.e("SupabaseError", "Hareket güncelleme hatası: ${e.message}")
                    Toast.makeText(context, "Hareket güncellenemedi: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }.setNegativeButton("İptal", null).show()
    }

    private fun hareketSilOnayi(h: CariHareket) {
        val mesaj = when {
            h.aciklama?.contains("Satış Fişi", ignoreCase = true) == true || h.id.startsWith("SATIS_") -> "Bu satış silinecek ve stoklar geri yüklenecek. Emin misiniz?"
            h.aciklama?.contains("Mal Alım Faturası", ignoreCase = true) == true || h.id.startsWith("ALIM_") -> "Bu alım silinecek ve stoklar geri alınacak. Emin misiniz?"
            else -> "Bu hareket silinecek. Emin misiniz?"
        }
        AlertDialog.Builder(requireContext()).setTitle("Sil").setMessage(mesaj).setPositiveButton("SİL") { _, _ ->
            val docId = h.id
            if (h.aciklama?.contains("Satış Fişi", ignoreCase = true) == true || docId.startsWith("SATIS_")) {
                val satisId = h.refId ?: docId.removePrefix("SATIS_")
                lifecycleScope.launch { satisiSupabaseSilVeStokIadeEt(satisId, h.cariId) }
                return@setPositiveButton

            } else if (h.aciklama?.contains("Mal Alım Faturası", ignoreCase = true) == true || docId.startsWith("ALIM_")) {
                val alimId = h.refId ?: docId.replace("ALIM_", "")
                lifecycleScope.launch {
                    try {
                        val alim = com.irem.takip.data.repository.OfflineSyncManager.getCollection("alimlar")
                            .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Satis>(it) }
                            .find { it.id == alimId && it.yil == FiscalYearManager.activeYear }
                        if (alim == null) {
                            Toast.makeText(requireContext(), "Alım kaydı bulunamadı", Toast.LENGTH_LONG).show()
                            return@launch
                        }

                        alim.urunler.forEach { item ->
                            val urun = com.irem.takip.data.repository.OfflineSyncManager.getCollection("stoklar")
                                .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<com.irem.takip.model.Product>(it) }
                                .find { it.id == item.productId && it.yil == FiscalYearManager.activeYear }
                            if (urun != null) {
                                val oldDepo = alim.depo
                                val oldMerkezSecili = oldDepo != "ARAC"
                                val geriAlinmisStok = (if (oldMerkezSecili) urun.centerStock else urun.vehicleStock) - item.adet
                                val stokUpdate = mutableMapOf<String, Any>(
                                    "miktar" to (urun.centerStock + urun.vehicleStock - item.adet)
                                )
                                if (oldMerkezSecili) {
                                    stokUpdate["center_stock"] = geriAlinmisStok
                                    stokUpdate["merkez_miktar"] = geriAlinmisStok
                                } else {
                                    stokUpdate["vehicle_stock"] = geriAlinmisStok
                                    stokUpdate["arac_miktar"] = geriAlinmisStok
                                }
                                com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                                    .collection("stoklar")
                                    .document(item.productId)
                                    .update(stokUpdate)
                                    .await()
                            }
                        }

                        val cari = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cariler")
                            .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Cari>(it) }
                            .find { it.id == h.cariId && it.yil == FiscalYearManager.activeYear }
                        if (cari != null) {
                            val netEtki = alim.genelToplam - alim.alinanNakit
                            com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                                .collection("cariler")
                                .document(h.cariId)
                                .update(mapOf("bakiye" to cari.balance + netEtki))
                                .await()
                        }

                        com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                            .collection("alimlar")
                            .document(alimId)
                            .delete()
                            .await()
                            
                        // Tahsilatları ref_id ile silmek SupabaseDataStore'da direkt desteklenmiyor,
                        // Bu yüzden önce ref_id'si alimId olanları bulup id ile siliyoruz.
                        val tahsilatlar = com.irem.takip.data.repository.OfflineSyncManager.getCollection("tahsilatlar")
                            .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<CariHareket>(it) }
                            .filter { it.refId == alimId && it.yil == FiscalYearManager.activeYear }
                            
                        tahsilatlar.forEach { t ->
                            com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                                .collection("tahsilatlar")
                                .document(t.id)
                                .delete()
                                .await()
                        }
                        verileriYukleSupabase()
                    } catch (e: Exception) {
                        Log.e("SupabaseError", "Alım silme hatası", e)
                        Toast.makeText(context, "Alım silinemedi: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                lifecycleScope.launch {
                    try {
                        val cari = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cariler")
                            .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Cari>(it) }
                            .find { it.id == h.cariId && it.yil == FiscalYearManager.activeYear }
                        if (cari != null) {
                            com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                                .collection("cariler")
                                .document(h.cariId)
                                .update(mapOf("bakiye" to cari.balance - h.signedTutar))
                                .await()
                        }
                        com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                            .collection("tahsilatlar")
                            .document(docId)
                            .delete()
                            .await()
                        verileriYukleSupabase()
                    } catch (e: Exception) {
                        Log.e("SupabaseError", "Hareket silme hatası", e)
                        Toast.makeText(context, "Hareket silinemedi: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }.setNegativeButton("İptal", null).show()
    }

    private fun satisiSupabaseSilVeStokIadeEt(satisId: String, cariId: String) {
        lifecycleScope.launch {
            try {
                val satis = com.irem.takip.data.repository.OfflineSyncManager.getCollection("satislar")
                    .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Satis>(it) }
                    .find { it.id == satisId && it.yil == FiscalYearManager.activeYear }
                if (satis == null) {
                    Toast.makeText(requireContext(), "Satış kaydı bulunamadı", Toast.LENGTH_LONG).show()
                    return@launch
                }

                satis.urunler.forEach { item ->
                    val urun = com.irem.takip.data.repository.OfflineSyncManager.getCollection("stoklar")
                        .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<com.irem.takip.model.Product>(it) }
                        .find { it.id == item.productId && it.yil == FiscalYearManager.activeYear }
                    if (urun != null) {
                        val oldDepo = satis.depo
                        val oldMerkezSecili = oldDepo != "ARAC"
                        val geriAlinmisStok = (if (oldMerkezSecili) urun.centerStock else urun.vehicleStock) + item.adet
                        val stokUpdate = mutableMapOf<String, Any>(
                            "miktar" to (urun.centerStock + urun.vehicleStock + item.adet)
                        )
                        if (oldMerkezSecili) {
                            stokUpdate["center_stock"] = geriAlinmisStok
                            stokUpdate["merkez_miktar"] = geriAlinmisStok
                        } else {
                            stokUpdate["vehicle_stock"] = geriAlinmisStok
                            stokUpdate["arac_miktar"] = geriAlinmisStok
                        }
                        com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                            .collection("stoklar")
                            .document(item.productId)
                            .update(stokUpdate)
                            .await()
                    }
                }

                val cari = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cariler")
                    .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Cari>(it) }
                    .find { it.id == cariId && it.yil == FiscalYearManager.activeYear }
                if (cari != null) {
                    val netEtki = satis.genelToplam - satis.alinanNakit
                    com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                        .collection("cariler")
                        .document(cariId)
                        .update(mapOf("bakiye" to cari.balance - netEtki))
                        .await()
                }

                com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                    .collection("satislar")
                    .document(satisId)
                    .delete()
                    .await()
                    
                val tahsilatlar = com.irem.takip.data.repository.OfflineSyncManager.getCollection("tahsilatlar")
                    .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<CariHareket>(it) }
                    .filter { it.refId == satisId && it.yil == FiscalYearManager.activeYear }
                    
                tahsilatlar.forEach { t ->
                    com.irem.takip.data.repository.SupabaseDataStore.getInstance()
                        .collection("tahsilatlar")
                        .document(t.id)
                        .delete()
                        .await()
                }
                Toast.makeText(requireContext(), "Satış silindi, stoklar geri yüklendi", Toast.LENGTH_SHORT).show()
                verileriYukleSupabase()
            } catch (e: Exception) {
                Log.e("SupabaseDelete", "Satış silme/stok iade hatası", e)
                Toast.makeText(requireContext(), "Satış silinemedi: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun pdfSecimDialog(h: CariHareket) {
        val secenekler = arrayOf("Normal PDF (A4)", "Termal PDF (80mm)")
        AlertDialog.Builder(requireContext())
            .setTitle("PDF Formatı Seçin")
            .setItems(secenekler) { _, which ->
                val isTermal = (which == 1)
                satisVerisiniCekVePdfUret(h, isTermal)
            }.show()
    }

    private fun satisVerisiniCekVePdfUret(h: CariHareket, isTermal: Boolean) {
        val satisId = h.refId ?: h.id.replace("SATIS_", "").replace("TAHSILAT_", "")
        lifecycleScope.launch {
            try {
                val satis = com.irem.takip.data.repository.OfflineSyncManager.getCollection("satislar")
                    .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Satis>(it) }
                    .find { it.id == satisId && it.yil == FiscalYearManager.activeYear }

                if (satis != null) {
                    val tahsilatHareket = com.irem.takip.data.repository.OfflineSyncManager.getCollection("tahsilatlar")
                        .let { com.irem.takip.data.repository.OfflineSyncManager.parseList<CariHareket>(it) }
                        .find { it.refId == satisId && it.yil == FiscalYearManager.activeYear && it.aciklama == "Satış Tahsilatı" }

                    val tahsilat = abs(tahsilatHareket?.tutar ?: 0.0)
                    pdfUret(satis, isTermal, tahsilat)
                } else {
                    Toast.makeText(context, "Satış detayı bulunamadı!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("SupabaseRead", "PDF verisi çekilemedi: ${e.message}")
            }
        }
    }

    private fun pdfUret(s: Satis, isTermal: Boolean, tahsilat: Double) {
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
            canvas.drawText("SATIŞ FİŞİ", (pageWidth - paint.measureText("SATIŞ FİŞİ")) / 2, yPos, paint)

            yPos += 35f
            paint.textSize = if(isTermal) 11f else 12f; paint.isFakeBoldText = false
            canvas.drawText("Müşteri: ${s.cariAd}", 10f, yPos, paint)
            yPos += 20f
            canvas.drawText("Tarih: ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(s.tarih))}", 10f, yPos, paint)

            yPos += 15f
            canvas.drawLine(5f, yPos, (pageWidth - 5).toFloat(), yPos, paint); yPos += 25f

            s.urunler.forEach { item ->
                paint.isFakeBoldText = true
                paint.textSize = if(isTermal) 11f else 12f
                val urunAdi = if(isTermal && item.urunAd.length > 25) item.urunAd.take(23)+".." else item.urunAd
                canvas.drawText(urunAdi, 10f, yPos, paint)
                val sagTutar = item.satirToplam.fmt() + " TL"
                canvas.drawText(sagTutar, (pageWidth - paint.measureText(sagTutar) - 10), yPos, paint)

                yPos += 18f
                paint.isFakeBoldText = false; paint.textSize = if(isTermal) 10f else 11f
                canvas.drawText("${item.adet} Ad. x ${item.birimFiyat.fmt()} TL", 20f, yPos, paint)
                if (item.iskontoTutar > 0) {
                    yPos += 16f
                    paint.textSize = 9f
                    canvas.drawText("İsk.%${item.iskontoOran.toInt()}: -${item.iskontoTutar.fmt()} TL", 20f, yPos, paint)
                }
                yPos += 25f
            }

            yPos += 5f
            canvas.drawLine(if(isTermal) 10f else 300f, yPos, (pageWidth - 10).toFloat(), yPos, paint)
            yPos += 30f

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

            if (s.iskontoToplam > 0) {
                yPos += 22f
                canvas.drawText("İndirim:", xLabel, yPos, paint)
                val indStr = "-${s.iskontoToplam.fmt()} TL"
                canvas.drawText(indStr, (pageWidth - paint.measureText(indStr) - 10), yPos, paint)
            }

            if (s.kdvOran > 0) {
                yPos += 22f
                canvas.drawText("KDV %${s.kdvOran.toInt()}:", xLabel, yPos, paint)
                val kdvStr = "+${s.kdvTutar.fmt()} TL"
                canvas.drawText(kdvStr, (pageWidth - paint.measureText(kdvStr) - 10), yPos, paint)
            }

            yPos += 35f
            paint.isFakeBoldText = true; paint.textSize = if(isTermal) 13f else 15f
            canvas.drawText("FİŞ TOPLAMI:", xLabel, yPos, paint)
            val genTopStr = "${s.genelToplam.fmt()} TL"
            canvas.drawText(genTopStr, (pageWidth - paint.measureText(genTopStr) - 10), yPos, paint)

            yPos += 30f
            paint.isFakeBoldText = false; paint.textSize = if(isTermal) 10f else 12f
            val eskiBakiye = guncelBakiye - (s.genelToplam - tahsilat)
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
            paint.isFakeBoldText = true; paint.textSize = if(isTermal) 14f else 16f; paint.color = Color.RED
            canvas.drawText("TOPLAM BORÇ:", 10f, yPos, paint)
            val sonBakStr = "${guncelBakiye.fmt()} TL"
            canvas.drawText(sonBakStr, (pageWidth - paint.measureText(sonBakStr) - 10), yPos, paint)
            paint.color = Color.BLACK

            pdf.finishPage(page)

            val file = File(requireContext().cacheDir, "Fis_${System.currentTimeMillis()}.pdf")
            pdf.writeTo(FileOutputStream(file))
            pdf.close()
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Paylaş"))
        } catch (e: Exception) { pdf.close() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
