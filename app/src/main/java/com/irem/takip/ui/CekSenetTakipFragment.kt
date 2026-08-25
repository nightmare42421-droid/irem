package com.irem.takip.ui

import com.irem.takip.FiscalYearManager

import io.github.jan.supabase.postgrest.postgrest

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.CekSenetAdapter
import com.irem.takip.data.repository.SupabaseRepository
import com.irem.takip.model.Cari
import com.irem.takip.model.CekSenet
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

class CekSenetTakipFragment : Fragment(R.layout.fragment_cek_senet_takip) {

    private val db = SupabaseDataStore.getInstance()
    private val repository = SupabaseRepository()
    private lateinit var adapter: CekSenetAdapter
    private var tumListe = mutableListOf<CekSenet>()
    private var filtreliListe = mutableListOf<CekSenet>()
    private var tipFiltre = "TUMU" // TUMU, CEK, SENET
    private var yonFiltre = "HEPSI" // HEPSI, ALACAK, BORC
    private var durumFiltre: String? = null // null, PORTFOYDE, BANKADA, TAHSIL_EDILDI, CIRODA
    private val nf = NumberFormat.getCurrencyInstance(Locale("tr", "TR"))
    
    private var secilenCariId = ""
    private val cariMap = mutableMapOf<String, String>()

    private lateinit var tvAlacakToplam: TextView
    private lateinit var tvBorcToplam: TextView
    private lateinit var tvGenelToplam: TextView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        val lvCekSenetler = view.findViewById<ListView>(R.id.lvCekSenetler)
        val btnYeniCek = view.findViewById<Button>(R.id.btnYeniCek)
        val btnYeniSenet = view.findViewById<Button>(R.id.btnYeniSenet)
        
        // Filtre butonları
        val btnFiltreTumu = view.findViewById<Button>(R.id.btnFiltreTumu)
        val btnFiltreCek = view.findViewById<Button>(R.id.btnFiltreCek)
        val btnFiltreSenet = view.findViewById<Button>(R.id.btnFiltreSenet)
        val btnFiltreHepsi = view.findViewById<Button>(R.id.btnFiltreHepsi)
        val btnFiltreAlacak = view.findViewById<Button>(R.id.btnFiltreAlacak)
        val btnFiltreBorc = view.findViewById<Button>(R.id.btnFiltreBorc)
        val btnFiltrePortfoy = view.findViewById<Button>(R.id.btnFiltrePortfoy)
        val btnFiltreBanka = view.findViewById<Button>(R.id.btnFiltreBanka)
        val btnFiltreTahsil = view.findViewById<Button>(R.id.btnFiltreTahsil)
        val btnFiltreCiro = view.findViewById<Button>(R.id.btnFiltreCiro)
        
        tvAlacakToplam = view.findViewById(R.id.tvAlacakToplam)
        tvBorcToplam = view.findViewById(R.id.tvBorcToplam)
        tvGenelToplam = view.findViewById(R.id.tvGenelToplam)

        adapter = CekSenetAdapter(
            filtreliListe,
            onDetay = { item -> detayGoster(item) },
            onDurumDegistir = { item -> durumDegistirDialog(item) },
            onSil = { item -> silOnayi(item) }
        )
        lvCekSenetler.adapter = adapter

        // Tip filtreleri
        btnFiltreTumu.setOnClickListener {
            tipFiltre = "TUMU"
            filtreUygula()
        }
        btnFiltreCek.setOnClickListener {
            tipFiltre = "CEK"
            filtreUygula()
        }
        btnFiltreSenet.setOnClickListener {
            tipFiltre = "SENET"
            filtreUygula()
        }

        // Yön filtreleri
        btnFiltreHepsi.setOnClickListener {
            yonFiltre = "HEPSI"
            filtreUygula()
        }
        btnFiltreAlacak.setOnClickListener {
            yonFiltre = "ALACAK"
            filtreUygula()
        }
        btnFiltreBorc.setOnClickListener {
            yonFiltre = "BORC"
            filtreUygula()
        }

        // Durum filtreleri
        btnFiltrePortfoy.setOnClickListener {
            durumFiltre = if (durumFiltre == "PORTFOYDE") null else "PORTFOYDE"
            filtreUygula()
        }
        btnFiltreBanka.setOnClickListener {
            durumFiltre = if (durumFiltre == "BANKADA") null else "BANKADA"
            filtreUygula()
        }
        btnFiltreTahsil.setOnClickListener {
            durumFiltre = if (durumFiltre == "TAHSIL_EDILDI") null else "TAHSIL_EDILDI"
            filtreUygula()
        }
        btnFiltreCiro.setOnClickListener {
            durumFiltre = if (durumFiltre == "CIRODA") null else "CIRODA"
            filtreUygula()
        }

        btnYeniCek.setOnClickListener { cekSenetEkleDialog("CEK") }
        btnYeniSenet.setOnClickListener { cekSenetEkleDialog("SENET") }

        cariYukleSupabase()
        verileriYukleSupabase()
    }

    // SUPABASE OKUMA: Carileri Çekiyoruz
    private fun cariYukleSupabase() {
        lifecycleScope.launch {
            try {
                val list = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cariler").let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Cari>(it) }.filter { it.yil == FiscalYearManager.activeYear }
                if (!isAdded) return@launch
                cariMap.clear()
                for (cari in list) {
                    cariMap[cari.name] = cari.id
                }
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Cariler yuklenemedi: ${e.message}")
            }
        }
    }

    // SUPABASE OKUMA: Çek/Senet Verilerini Çekip Hesaplıyoruz
    private fun verileriYukleSupabase() {
        lifecycleScope.launch {
            try {
                val list = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cek_senetler").let { com.irem.takip.data.repository.OfflineSyncManager.parseList<CekSenet>(it) }.filter { it.yil == FiscalYearManager.activeYear }
                if (!isAdded) return@launch

                tumListe.clear()
                tumListe.addAll(list.sortedBy { it.vadetarihi ?: 0L })

                // Toplamları hesapla
                var alacakToplam = 0.0
                var borcToplam = 0.0

                tumListe.filter { it.durum != "TAHSIL_EDILDI" && it.durum != "KARSILIKISIZ" }.forEach {
                    val tutar = it.tutar ?: 0.0
                    if (it.isAlacak == true) alacakToplam += tutar
                    else borcToplam += tutar
                }

                tvAlacakToplam.text = nf.format(alacakToplam)
                tvBorcToplam.text = nf.format(borcToplam)
                tvGenelToplam.text = nf.format(alacakToplam - borcToplam)

                filtreUygula()
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Cek/Senet yuklenemedi: ${e.message}")
            }
        }
    }

    private fun filtreUygula() {
        filtreliListe.clear()
        filtreliListe.addAll(tumListe.filter { item ->
            val tipOk = when (tipFiltre) {
                "CEK" -> item.tip == "CEK"
                "SENET" -> item.tip == "SENET"
                else -> true
            }

            val yonOk = when (yonFiltre) {
                "ALACAK" -> item.isAlacak == true
                "BORC" -> item.isAlacak != true
                else -> true
            }

            val durumOk = durumFiltre?.let { item.durum == it } ?: true

            tipOk && yonOk && durumOk
        })

        adapter.updateList(filtreliListe)
    }

    private fun cekSenetEkleDialog(tip: String) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_cek_senet_ekle, null)

        val tvBaslik = dialogView.findViewById<TextView>(R.id.tvCekSenetTipBaslik)
        val spAlacakBorc = dialogView.findViewById<Spinner>(R.id.spAlacakBorc)
        val acCari = dialogView.findViewById<AutoCompleteTextView>(R.id.acCekSenetCari)
        val etTutar = dialogView.findViewById<EditText>(R.id.etCekSenetTutar)
        val tvVadeTarih = dialogView.findViewById<TextView>(R.id.tvCekSenetVadeTarih)
        val etSeriNo = dialogView.findViewById<EditText>(R.id.etCekSenetSeriNo)
        val etBanka = dialogView.findViewById<EditText>(R.id.etCekSenetBanka)
        val etSube = dialogView.findViewById<EditText>(R.id.etCekSenetSube)
        val etHesapNo = dialogView.findViewById<EditText>(R.id.etCekSenetHesapNo)
        val etAciklama = dialogView.findViewById<EditText>(R.id.etCekSenetAciklama)

        tvBaslik.text = if (tip == "CEK") "Yeni Çek Ekle" else "Yeni Senet Ekle"

        // Alacak/Borç spinner
        ArrayAdapter.createFromResource(
            requireContext(),
            R.array.alacak_borc_tipleri,
            android.R.layout.simple_spinner_item
        ).also { adapter ->
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spAlacakBorc.adapter = adapter
        }

        // Cari adapter
        val cariAdlar = cariMap.keys.toList()
        val cariAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, cariAdlar)
        acCari.setAdapter(cariAdapter)
        acCari.setOnItemClickListener { _, _, position, _ ->
            val secilenAd = cariAdlar[position]
            secilenCariId = cariMap[secilenAd] ?: ""
        }

        // Vade tarihi seçimi
        var vadeTarih = FiscalYearManager.defaultDateMillis()
        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        tvVadeTarih.text = sdf.format(Date(vadeTarih))

        tvVadeTarih.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, y, m, d ->
                val selectedCal = Calendar.getInstance().apply { set(y, m, d) }
                vadeTarih = selectedCal.timeInMillis
                tvVadeTarih.text = sdf.format(Date(vadeTarih))
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .setPositiveButton("KAYDET") { _, _ ->
                val tutar = etTutar.text.toString().toDoubleOrNull()
                val seriNo = etSeriNo.text.toString()
                val cariAd = acCari.text.toString()

                if (tutar == null || tutar <= 0) {
                    Toast.makeText(context, "Geçerli bir tutar girin", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                if (seriNo.isEmpty()) {
                    Toast.makeText(context, "Seri no girin", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                if (cariAd.isEmpty() || secilenCariId.isEmpty()) {
                    Toast.makeText(context, "Cari seçin", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val isAlacak = spAlacakBorc.selectedItemPosition == 0
                val generatedId = db.collection("CekSenet").document().id

                val cekSenet = CekSenet(
                    id = generatedId,
                    tip = tip,
                    durum = "PORTFOYDE",
                    cariId = secilenCariId,
                    cariAd = cariAd,
                    tutar = tutar,
                    vadetarihi = vadeTarih,
                    seriNo = seriNo,
                    bankaAdi = etBanka.text.toString(),
                    subeAdi = etSube.text.toString(),
                    hesapNo = etHesapNo.text.toString(),
                    aciklama = etAciklama.text.toString(),
                    isAlacak = isAlacak
                )

                // TEK SUPABASE KAYDI: Hem uzak_veri Hem Supabase Kaydı
                db.collection("CekSenet").document(generatedId).set(cekSenet)
                    .addOnSuccessListener {
                        lifecycleScope.launch {
                            try {
                                repository.saveData("cek_senetler", cekSenet.id, cekSenet)
                                if (isAdded) {
                                    Toast.makeText(context, "$tip kaydedildi", Toast.LENGTH_SHORT).show()
                                }
                                secilenCariId = ""
                                verileriYukleSupabase()
                            } catch (e: Exception) {
                                Log.e("SupabaseError", "Cek/Senet Supabase kayit hatasi: ${e.message}")
                            }
                        }
                    }
                    .addOnFailureListener {
                        Toast.makeText(context, "Hata: ${it.message}", Toast.LENGTH_SHORT).show()
                    }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun detayGoster(item: CekSenet) {
        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        val vade = item.vadetarihi
        val mesaj = buildString {
            append("Tip: ${if (item.tip == "CEK") "Çek" else "Senet"}\n")
            append("Tür: ${if (item.isAlacak == true) "Alacak" else "Borç"}\n")
            append("Cari: ${item.cariAd ?: ""}\n")
            append("Tutar: ${nf.format(item.tutar ?: 0.0)}\n")
            append("Seri No: ${item.seriNo ?: ""}\n")
            append("Banka: ${item.bankaAdi ?: ""}\n")
            if (!item.subeAdi.isNullOrEmpty()) append("Şube: ${item.subeAdi}\n")
            if (!item.hesapNo.isNullOrEmpty()) append("Hesap No: ${item.hesapNo}\n")
            append("Vade: ${if (vade == null || vade == 0L) "-" else sdf.format(Date(vade))}\n")
            append("Durum: ${durumMetni(item.durum)}\n")
            if (!item.aciklama.isNullOrEmpty()) append("\nAçıklama: ${item.aciklama}")
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Detay")
            .setMessage(mesaj)
            .setPositiveButton("Tamam", null)
            .show()
    }

    private fun durumDegistirDialog(item: CekSenet) {
        val durumlar = arrayOf("Portföyde", "Bankada", "Tahsil Edildi", "İade", "Ciroda", "Karşılıksız")
        val durumKeys = arrayOf("PORTFOYDE", "BANKADA", "TAHSIL_EDILDI", "IADE", "CIRODA", "KARSILIKISIZ")

        AlertDialog.Builder(requireContext())
            .setTitle("Durum Değiştir")
            .setItems(durumlar) { _, which ->
                val yeniDurum = durumKeys[which]
                val nowMillis = System.currentTimeMillis()

                val updateMapuzak_veri = mutableMapOf<String, Any>("durum" to yeniDurum)
                if (yeniDurum == "TAHSIL_EDILDI") {
                    updateMapuzak_veri["tahsilTarihi"] = nowMillis
                }

                // TEK SUPABASE GÜNCELLEMESİ: Hem uzak_veri hem Supabase Güncelleme
                db.collection("CekSenet").document(item.id).update(updateMapuzak_veri)
                    .addOnSuccessListener {
                        lifecycleScope.launch {
                            try {
                                SupabaseClientProvider.client.postgrest["cek_senetler"].update({
                                    set("durum", yeniDurum)
                                    if (yeniDurum == "TAHSIL_EDILDI") {
                                        val isoTarih = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                                        }.format(java.util.Date(nowMillis))
                                        set("tahsil_tarihi", isoTarih)
                                    }
                                }) {
                                    filter {
                                        eq("id", item.id)
                                    }
                                }
                                if (isAdded) {
                                    Toast.makeText(context, "Durum güncellendi", Toast.LENGTH_SHORT).show()
                                }
                                verileriYukleSupabase()
                            } catch (e: Exception) {
                                Log.e("SupabaseError", "Durum güncelleme hatası: ${e.message}")
                            }
                        }
                    }
            }
            .show()
    }

    private fun silOnayi(item: CekSenet) {
        AlertDialog.Builder(requireContext())
            .setTitle("Sil")
            .setMessage("Bu ${if (item.tip == "CEK") "çeki" else "senedi"} silmek istediğinizden emin misiniz?")
            .setPositiveButton("Evet") { _, _ ->
                // TEK SUPABASE SİLMESİ: Hem uzak_veri hem Supabase Silme
                db.collection("CekSenet").document(item.id).delete()
                    .addOnSuccessListener {
                        lifecycleScope.launch {
                            try {
                                SupabaseClientProvider.client.postgrest["cek_senetler"].delete {
                                    filter {
                                        eq("id", item.id)
                                    }
                                }
                                if (isAdded) {
                                    Toast.makeText(context, "Silindi", Toast.LENGTH_SHORT).show()
                                }
                                verileriYukleSupabase()
                            } catch (e: Exception) {
                                Log.e("SupabaseError", "Çek/Senet silme hatası: ${e.message}")
                            }
                        }
                    }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun durumMetni(durum: String?): String {
        return when (durum) {
            "PORTFOYDE" -> "Portföyde"
            "BANKADA" -> "Bankada"
            "TAHSIL_EDILDI" -> "Tahsil Edildi"
            "IADE" -> "İade"
            "CIRODA" -> "Ciroda"
            "KARSILIKISIZ" -> "Karşılıksız"
            else -> durum ?: "-"
        }
    }
}
