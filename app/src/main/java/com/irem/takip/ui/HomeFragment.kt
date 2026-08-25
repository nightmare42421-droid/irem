package com.irem.takip.ui

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.irem.takip.FiscalYearManager
import com.irem.takip.MainActivity
import com.irem.takip.R
import com.irem.takip.databinding.FragmentHomeBinding
import androidx.lifecycle.lifecycleScope
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.launch

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentHomeBinding.bind(view)

        setupYearSelector()
        setupClickListeners()
    }

    private fun setupYearSelector() {
        val years = FiscalYearManager.availableYears()
        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_item,
            years.map { it.toString() }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerActiveYear.adapter = adapter
        binding.spinnerActiveYear.setSelection(years.indexOf(FiscalYearManager.activeYear).coerceAtLeast(0))
        binding.spinnerActiveYear.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit

            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedYear = years[position]
                if (selectedYear != FiscalYearManager.activeYear) {
                    FiscalYearManager.setActiveYear(selectedYear)
                    Toast.makeText(requireContext(), "$selectedYear mali yılı seçildi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun setupClickListeners() {
        val mainActivity = activity as? MainActivity ?: return

        // Ana Kart Butonları
        binding.cardSatis.setOnClickListener {
            mainActivity.loadFragment(SatisFragment(), "Satış Yap")
        }
        binding.cardAlim.setOnClickListener {
            mainActivity.loadFragment(AlimFragment(), "Mal Alımı")
        }
        binding.cardCari.setOnClickListener {
            mainActivity.loadFragment(CariListeFragment(), "Cariler")
        }
        binding.cardStok.setOnClickListener {
            mainActivity.loadFragment(StokListesiFragment(), "Stok Listesi")
        }

        // Diğer İşlemler Butonları
        binding.cardHizliTahsilat.setOnClickListener {
            hizliTahsilatDialogGoster()
        }
        binding.cardOcrScanner.setOnClickListener {
            // OCR ve CameraX sınıfları ana ekran açılırken yüklenmesin.
            // Böylece OCR tarafındaki bir sınıf/SDK problemi ana menünün açılışını bozmaz.
            try {
                val ocrClass = Class.forName("com.irem.takip.ui.OcrScannerFragment")
                val ocrFragment = ocrClass.getDeclaredConstructor().newInstance() as Fragment
                mainActivity.loadFragment(ocrFragment, "OCR ile Oku")
            } catch (e: Exception) {
                android.util.Log.e("HomeFragment", "OCR ekranı açılamadı", e)
                Toast.makeText(requireContext(), "OCR ekranı şu anda açılamıyor.", Toast.LENGTH_LONG).show()
            }
        }
        binding.cardStokEkle.setOnClickListener {
            mainActivity.loadFragment(StokEkleFragment(), "Stok Ekle")
        }
        binding.cardTransfer.setOnClickListener {
            mainActivity.loadFragment(TransferFragment(), "Stok Transfer")
        }
        binding.cardTeklifler.setOnClickListener {
            mainActivity.loadFragment(TekliflerFragment(), "Teklifler")
        }
        binding.cardCekSenet.setOnClickListener {
            mainActivity.loadFragment(CekSenetTakipFragment(), "Çek / Senet")
        }
        binding.cardCariGruplari.setOnClickListener {
            mainActivity.loadFragment(CariGruplariFragment(), "Cari Grupları")
        }
        binding.cardUrunGruplari.setOnClickListener {
            mainActivity.loadFragment(GruplarFragment(), "Ürün Grupları")
        }
        binding.cardRaporlar.setOnClickListener {
            mainActivity.loadFragment(RaporlarFragment(), "Raporlar")
        }
        binding.cardMasraflar.setOnClickListener {
            mainActivity.loadFragment(MasraflarFragment(), "Masraflar")
        }
    }

    private fun hizliTahsilatDialogGoster() {
        lifecycleScope.launch {
            try {
                val cariler = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<com.irem.takip.model.Cari>("cariler") {
                    com.irem.takip.SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("yil", com.irem.takip.FiscalYearManager.activeYear) } }.decodeList<com.irem.takip.model.Cari>()
                }.filter { it.yil == com.irem.takip.FiscalYearManager.activeYear }

                if (cariler.isEmpty()) {
                    android.widget.Toast.makeText(requireContext(), "Önce cari eklemelisiniz.", android.widget.Toast.LENGTH_SHORT).show()
                    return@launch
                }

                val cariAdlar = cariler.map { it.name }
                var secilenCariId = ""
                var secilenCariAd = ""

                val dv = com.irem.takip.databinding.DialogNakitBinding.inflate(layoutInflater)
                dv.acDialogCari.visibility = android.view.View.VISIBLE

                val adapter = android.widget.ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, cariAdlar)
                dv.acDialogCari.setAdapter(adapter)
                dv.acDialogCari.setOnItemClickListener { parent, _, position, _ ->
                    val secilenAd = parent.getItemAtPosition(position) as String
                    val cari = cariler.find { it.name == secilenAd }
                    if (cari != null) {
                        secilenCariId = cari.id
                        secilenCariAd = cari.name

                        dv.tvDialogBakiye.visibility = android.view.View.VISIBLE
                        val bakiyeStr = java.text.DecimalFormat("#,##0.00", java.text.DecimalFormatSymbols(java.util.Locale("tr", "TR")).apply { groupingSeparator = '.'; decimalSeparator = ',' }).format(cari.balance)
                        dv.tvDialogBakiye.text = "Mevcut Bakiye: $bakiyeStr TL"
                        dv.tvDialogBakiye.setTextColor(if (cari.balance < 0) android.graphics.Color.RED else if (cari.balance > 0) android.graphics.Color.parseColor("#1976D2") else android.graphics.Color.BLACK)
                    }
                }

                var secilenTarih = com.irem.takip.FiscalYearManager.defaultDateMillis()
                dv.tvDialogTarih.text = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date(secilenTarih))
                dv.tvDialogTarih.setOnClickListener {
                    val c = java.util.Calendar.getInstance()
                    android.app.DatePickerDialog(requireContext(), { _, y, m, d ->
                        val cal = java.util.Calendar.getInstance().apply { set(y, m, d) }
                        secilenTarih = cal.timeInMillis
                        dv.tvDialogTarih.text = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date(secilenTarih))
                    }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show()
                }

                android.app.AlertDialog.Builder(requireContext())
                    .setTitle("Hızlı Tahsilat")
                    .setView(dv.root)
                    .setPositiveButton("KAYDET") { _, _ ->
                        val yazilanCariAd = dv.acDialogCari.text.toString()
                        val eslesenCari = cariler.find { it.name == yazilanCariAd }
                        if (eslesenCari != null) {
                            secilenCariId = eslesenCari.id
                            secilenCariAd = eslesenCari.name
                        }

                        if (secilenCariId.isEmpty() || eslesenCari == null) {
                            android.widget.Toast.makeText(requireContext(), "Lütfen listeden geçerli bir cari seçin", android.widget.Toast.LENGTH_SHORT).show()
                            return@setPositiveButton
                        }

                        val tutarStr = dv.etDialogTutar.text.toString().replace(",", ".")
                        val tutar = tutarStr.toDoubleOrNull() ?: 0.0
                        if (tutar <= 0) return@setPositiveButton

                        val indirimStr = dv.etDialogIndirim.text.toString().replace(",", ".")
                        val indirim = indirimStr.toDoubleOrNull() ?: 0.0

                        val finalTutar = -(tutar + indirim)
                        val dbTutar = tutar
                        val aciklama = dv.etDialogAciklama.text.toString().trim()

                        val hareket = com.irem.takip.model.CariHareket(
                            id = java.util.UUID.randomUUID().toString(),
                            cariId = secilenCariId,
                            tarih = secilenTarih,
                            aciklama = aciklama,
                            tur = "TAHSİLAT",
                            tutar = dbTutar,
                            yil = com.irem.takip.FiscalYearManager.activeYear,
                            indirimStr = if (indirim > 0) indirim.toString() else null
                        )

                        lifecycleScope.launch {
                            try {
                                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("tahsilatlar").document(hareket.id).set(hareket).await()

                                val guncelCari = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<com.irem.takip.model.Cari>("cariler", forceRefresh = true) {
                                    com.irem.takip.SupabaseClientProvider.client.postgrest["cariler"].select { filter { eq("id", secilenCariId); eq("yil", com.irem.takip.FiscalYearManager.activeYear) } }.decodeList<com.irem.takip.model.Cari>()
                                }.find { it.id == secilenCariId && it.yil == com.irem.takip.FiscalYearManager.activeYear }

                                if (guncelCari != null) {
                                    val map = mapOf("bakiye" to guncelCari.balance + finalTutar)
                                    com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("cariler").document(secilenCariId).update(map).await()

                                    android.widget.Toast.makeText(requireContext(), "Tahsilat kaydedildi", android.widget.Toast.LENGTH_SHORT).show()
                                    // PDF'de ana tahsilat tutarı gösterilir; indirim ayrıca yazılır.
                                    tekPdfUret(secilenCariAd, -tutar, aciklama, guncelCari.balance + finalTutar, indirim)
                                } else {
                                    android.widget.Toast.makeText(requireContext(), "Cari bulunamadı, bakiye güncellenemedi.", android.widget.Toast.LENGTH_LONG).show()
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("SupabaseError", "Hızlı tahsilat hatası", e)
                                android.widget.Toast.makeText(requireContext(), "Hata: ${e.localizedMessage}", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    .setNegativeButton("İptal", null)
                    .show()

            } catch (e: Exception) {
                android.util.Log.e("SupabaseError", "Cari yükleme hatası", e)
            }
        }
    }

    private fun tekPdfUret(cariAd: String, tutar: Double, not: String, bakiye: Double, indirim: Double = 0.0) {
        val pdf = android.graphics.pdf.PdfDocument()
        val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(300, 450, 1).create())
        val canvas = page.canvas
        val paint = android.graphics.Paint()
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
        // Veritabanındaki ana tahsilat tutarını göster; indirim burada tekrar düşülmez.
        val anaTutar = Math.abs(tutar)
        val para = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("tr", "TR"))
        canvas.drawText("Tahsilat Tutarı: ${para.format(anaTutar)}", 25f, y, paint)
        if (indirim > 0) {
            y += 30f
            canvas.drawText("İndirim: ${para.format(indirim)}", 25f, y, paint)
            y += 30f
            canvas.drawText("Bakiye Etkisi: ${para.format(anaTutar + indirim)}", 25f, y, paint)
        }
        y += 30f
        canvas.drawText("Açıklama: $not", 25f, y, paint)
        y += 40f
        paint.isFakeBoldText = true
        paint.textSize = 13f
        paint.color = if (bakiye < 0) android.graphics.Color.RED else android.graphics.Color.parseColor("#1976D2")
        canvas.drawText("GÜNCEL BAKİYE: ${java.text.NumberFormat.getCurrencyInstance(java.util.Locale("tr", "TR")).format(bakiye)}", 25f, y, paint)
        pdf.finishPage(page)

        try {
            val file = java.io.File(requireContext().cacheDir, "Makbuz_${System.currentTimeMillis()}.pdf")
            pdf.writeTo(java.io.FileOutputStream(file))
            pdf.close()
            val uri = androidx.core.content.FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, "Paylaş"))
        } catch (e: Exception) { android.util.Log.e("PDF_HATA", e.message ?: "") }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
