package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.FiscalYearManager
import com.irem.takip.MainActivity
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.CariAdapter
import com.irem.takip.data.repository.SupabaseRepository
import com.irem.takip.databinding.DialogCariEkleBinding
import com.irem.takip.databinding.FragmentCariListeBinding
import com.irem.takip.model.Cari
import com.irem.takip.model.CariGroup
import com.irem.takip.model.CariHareket
import com.irem.takip.util.containsPartial
import kotlinx.coroutines.launch

class CariListeFragment : Fragment(R.layout.fragment_cari_liste) {
    private var _binding: FragmentCariListeBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance()
    private val repository = SupabaseRepository()
    private val tumCariler = mutableListOf<Cari>()
    private val gruplar = mutableListOf<CariGroup>()
    private lateinit var cariAdapter: CariAdapter
    private var spinnerHazir = false
    private var secilenGrup = "Tümü"

    // Supabase varsayılan olarak select() başına en fazla 1000 satır döndürür.
    // Büyük tablolar (cari_hareketler gibi) tek seferde tamamen çekilsin diye
    // geniş bir range kullanıyoruz.
    private val COK_BUYUK_RANGE = 0L..999999999L

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCariListeBinding.bind(view)

        cariAdapter = CariAdapter(mutableListOf(),
            onClick = { c ->
                val fragment = CariDetayFragment().apply {
                    arguments = Bundle().apply {
                        putString("cariId", c.id)
                        putString("name", c.name)
                        putString("cariAd", c.name)
                    }
                }
                (requireActivity() as MainActivity).loadFragment(fragment, c.name)
            },
            onEdit = { c -> cariDuzenleDialog(c) },
            onDelete = { c -> cariSilOnayi(c) }
        )

        binding.recyclerCari.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerCari.adapter = cariAdapter

        binding.fabCariEkle.setOnClickListener { cariEkleDialog() }

        binding.etArama.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { filtrele() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        grupYukleSupabase()
        verileriYukleSupabase()
    }

    private fun grupYukleSupabase() {
        lifecycleScope.launch {
            try {
                val list = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<CariGroup>("cari_gruplari") {
                    SupabaseClientProvider.client.postgrest["cari_gruplari"].select {
                        range(COK_BUYUK_RANGE.first, COK_BUYUK_RANGE.last)
                    }.decodeList<CariGroup>()
                }
                if (_binding == null || !isAdded) return@launch
                gruplar.clear()
                gruplar.addAll(list)
                gruplar.sortBy { it.name }
                spinnerKur()
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Gruplar yuklenemedi: ${e.message}")
            }
        }
    }

    private fun spinnerKur() {
        if (_binding == null || !isAdded) return
        val mevcutSecim = secilenGrup
        val items = mutableListOf("Tümü", "Grupsuz").also { it.addAll(gruplar.map { g -> g.name }) }

        spinnerHazir = false
        val adp = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, items)
        adp.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerGrupFiltre.adapter = adp

        val pos = items.indexOf(mevcutSecim)
        if (pos >= 0) binding.spinnerGrupFiltre.setSelection(pos)

        binding.spinnerGrupFiltre.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!spinnerHazir) { spinnerHazir = true; return }
                secilenGrup = items[pos]
                filtrele()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    // SUPABASE OKUMA: Sayfalı çekim ile tüm carileri ve hareketleri alıyoruz.
    // Not: Supabase/PostgREST tek istekte 1000 satır sınırına takılabilir.
    private suspend fun <T> veriSayfaliCek(
        decode: suspend (Long, Long) -> List<T>
    ): List<T> {
        val sonuc = mutableListOf<T>()
        var offset = 0L
        val pageSize = 1000L

        while (true) {
            val sayfa = decode(offset, offset + pageSize - 1)
            sonuc.addAll(sayfa)
            if (sayfa.size.toLong() < pageSize) break
            offset += pageSize
        }
        return sonuc
    }

    private fun verileriYukleSupabase() {
        lifecycleScope.launch {
            try {
                if (!com.irem.takip.data.repository.OfflineSyncManager.isNetworkAvailable(requireContext())) {
                    android.widget.Toast.makeText(requireContext(), "İnternet bağlantısı yok.", android.widget.Toast.LENGTH_SHORT).show()
                    return@launch
                }
                
                val carilerList = veriSayfaliCek<Cari> { bas, son ->
                    SupabaseClientProvider.client.postgrest["cariler"]
                        .select { filter { eq("yil", FiscalYearManager.activeYear) }; range(bas, son) }
                        .decodeList<Cari>()
                }.filter { it.yil == FiscalYearManager.activeYear }

                val hareketlerList = veriSayfaliCek<CariHareket> { bas, son ->
                    SupabaseClientProvider.client.postgrest["tahsilatlar"]
                        .select { filter { eq("yil", FiscalYearManager.activeYear) }; range(bas, son) }
                        .decodeList<CariHareket>()
                }.filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null || !isAdded) return@launch

                // 3. Detay ekranındaki hesaplama ile aynı mantık:
                // cari_hareketler.tutar değerlerinin tamamı toplanıyor.
                // Silinmiş (deleted=true) hareketler bakiyeye dahil edilmiyor.
                val hareketMap = hareketlerList
                    .filter { it.deleted != true }
                    .groupBy { it.cariId }

                tumCariler.clear()
                carilerList.forEach { cari ->
                    // cariler tablosundaki bakiye alanı artık devir bakiyesi + hareketlerin toplamını tutuyor
                    // Offline sync yapısına geçtiğimiz için bakiyeyi SupabaseDataStore zaten hareketlerle birlikte güncelliyor.
                    // Bu yüzden burada ekstra bir toplama ve oto-senkronizasyon döngüsüne girmemize gerek yok.
                    tumCariler.add(cari)
                }

                tumCariler.sortBy { it.name }
                filtrele()
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Cari listesi yuklenemedi: ${e.message}", e)
                if (_binding != null && isAdded) {
                    Toast.makeText(
                        requireContext(),
                        "Cari listesi yüklenemedi: ${e.message ?: "Bilinmeyen hata"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun filtrele() {
        if (_binding == null) return
        val q = binding.etArama.text.toString().trim()

        val liste = tumCariler.filter { c ->
            val aramaUygun = q.isEmpty() ||
                    c.name.containsPartial(q) ||
                    c.phone.containsPartial(q)

            val grupUygun = when (secilenGrup) {
                "Tümü" -> true
                "Grupsuz" -> c.groupName.isEmpty()
                else -> c.groupName == secilenGrup
            }
            aramaUygun && grupUygun
        }.sortedWith(compareBy(
            { it.balance == 0.0 },   // 0 bakiyeliler sona
            { -it.balance }          // bakiyeye göre büyükten küçüğe
        ))
        cariAdapter.updateList(liste)
    }

    private fun cariEkleDialog() {
        val dialogView = DialogCariEkleBinding.inflate(layoutInflater)
        setupGrupSpinner(dialogView)

        AlertDialog.Builder(requireContext())
            .setTitle("Yeni Cari Ekle")
            .setView(dialogView.root)
            .setPositiveButton("EKLE") { _, _ ->
                val name = dialogView.etCariAd.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(context, "Ad boş olamaz!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val type = when (dialogView.rgCariType.checkedRadioButtonId) {
                    R.id.rbTedarikci -> "Tedarikçi"
                    R.id.rbHerIkisi -> "Müşteri/Tedarikçi"
                    else -> "Müşteri"
                }
                val seciliGrup = gruplar.getOrNull(dialogView.spinnerCariGroup.selectedItemPosition - 1)
                val id = db.collection("Cariler").document().id
                val yeniCari = Cari(
                    id = id,
                    name = name,
                    phone = dialogView.etCariTelefon.text.toString().trim(),
                    address = dialogView.etCariAdres.text.toString().trim(),
                    groupName = if (dialogView.spinnerCariGroup.selectedItemPosition == 0) "" else seciliGrup?.name ?: "",
                    type = type,
                    balance = 0.0
                )

                db.collection("Cariler").document(id).set(yeniCari)
                    .addOnSuccessListener {
                        lifecycleScope.launch {
                            try {
                                repository.saveData("cariler", yeniCari.id, yeniCari)
                                if (_binding != null && isAdded) {
                                    Toast.makeText(context, "$name eklendi", Toast.LENGTH_SHORT).show()
                                }
                                verileriYukleSupabase()
                            } catch (e: Exception) {
                                Log.e("SupabaseError", "Cari Supabase kayit hatasi: ${e.message}")
                            }
                        }
                    }
            }
            .setNegativeButton("İptal", null).show()
    }

    private fun cariDuzenleDialog(cari: Cari) {
        val dialogView = DialogCariEkleBinding.inflate(layoutInflater)
        dialogView.etCariAd.setText(cari.name)
        dialogView.etCariTelefon.setText(cari.phone)
        dialogView.etCariAdres.setText(cari.address)
        setupGrupSpinner(dialogView, cari.groupName)

        val rbId = when (cari.type) {
            "Tedarikçi" -> R.id.rbTedarikci
            "Müşteri/Tedarikçi" -> R.id.rbHerIkisi
            else -> R.id.rbMusteri
        }
        dialogView.rgCariType.check(rbId)

        AlertDialog.Builder(requireContext())
            .setTitle("Cari Düzenle")
            .setView(dialogView.root)
            .setPositiveButton("GÜNCELLE") { _, _ ->
                val name = dialogView.etCariAd.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(context, "Ad boş olamaz!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val type = when (dialogView.rgCariType.checkedRadioButtonId) {
                    R.id.rbTedarikci -> "Tedarikçi"
                    R.id.rbHerIkisi -> "Müşteri/Tedarikçi"
                    else -> "Müşteri"
                }
                val seciliGrup = gruplar.getOrNull(dialogView.spinnerCariGroup.selectedItemPosition - 1)
                val groupNameVal = if (dialogView.spinnerCariGroup.selectedItemPosition == 0) "" else seciliGrup?.name ?: ""
                val phoneVal = dialogView.etCariTelefon.text.toString().trim()
                val addressVal = dialogView.etCariAdres.text.toString().trim()

                db.collection("Cariler").document(cari.id).update(
                    mapOf(
                        "name" to name,
                        "phone" to phoneVal,
                        "address" to addressVal,
                        "groupName" to groupNameVal,
                        "type" to type
                    )
                ).addOnSuccessListener {
                    lifecycleScope.launch {
                        try {
                            val map = mapOf(
                                "ad" to name,
                                "telefon" to phoneVal,
                                "adres" to addressVal,
                                "grup_adi" to groupNameVal,
                                "tip" to type
                            )
                            com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("cariler").document(cari.id).update(map).await()
                            if (_binding != null && isAdded) {
                                Toast.makeText(context, "Güncellendi", Toast.LENGTH_SHORT).show()
                            }
                            verileriYukleSupabase()
                        } catch (e: Exception) {
                            Log.e("SupabaseError", "Cari güncelleme hatası: ${e.message}")
                        }
                    }
                }
            }
            .setNegativeButton("İptal", null).show()
    }

    private fun setupGrupSpinner(dialogView: DialogCariEkleBinding, seciliGrupAdi: String = "") {
        val grupAdlari = mutableListOf("Grup Yok").also { it.addAll(gruplar.map { g -> g.name }) }
        val adp = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, grupAdlari)
        adp.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        dialogView.spinnerCariGroup.adapter = adp
        if (seciliGrupAdi.isNotEmpty()) {
            val pos = grupAdlari.indexOf(seciliGrupAdi)
            if (pos >= 0) dialogView.spinnerCariGroup.setSelection(pos)
        }
    }

    private fun cariSilOnayi(cari: Cari) {
        AlertDialog.Builder(requireContext())
            .setTitle("Cari Sil")
            .setMessage("\"${cari.name}\" silinecek.\n\nBu işlem geri alınamaz!")
            .setPositiveButton("SİL") { _, _ ->
                db.collection("Cariler").document(cari.id).delete()
                    .addOnSuccessListener {
                        lifecycleScope.launch {
                            try {
                                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("cariler").document(cari.id).delete().await()
                                if (_binding != null && isAdded) {
                                    Toast.makeText(context, "${cari.name} silindi", Toast.LENGTH_SHORT).show()
                                }
                                verileriYukleSupabase()
                            } catch (e: Exception) {
                                Log.e("SupabaseError", "Cari silme hatası: ${e.message}")
                            }
                        }
                    }
            }
            .setNegativeButton("İptal", null).show()
    }

    override fun onDestroyView() { 
        super.onDestroyView()
        _binding = null 
    }
}
