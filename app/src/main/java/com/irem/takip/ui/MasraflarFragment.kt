package com.irem.takip.ui

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.FiscalYearManager
import com.irem.takip.R
import com.irem.takip.adapter.MasrafAdapter
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.model.Masraf
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MasraflarFragment : Fragment(R.layout.fragment_masraflar) {

    private val db = SupabaseDataStore.getInstance()
    private val masraflarList = mutableListOf<Masraf>()
    private lateinit var adapter: MasrafAdapter

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val displayFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
    
    private var baslangicTarihi: Date? = null
    private var bitisTarihi: Date? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Varsayılan olarak bu ayın başı ve sonu
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        baslangicTarihi = cal.time
        cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
        bitisTarihi = cal.time

        updateDateButtons(view)

        adapter = MasrafAdapter(masraflarList, { masraf ->
            showMasrafDialog(masraf)
        }, { masraf ->
            deleteMasraf(masraf)
        })

        view.findViewById<RecyclerView>(R.id.rvMasraflar).apply {
            layoutManager = LinearLayoutManager(requireContext())
            this.adapter = this@MasraflarFragment.adapter
        }

        view.findViewById<View>(R.id.btnBaslangicTarihi).setOnClickListener {
            showDatePicker(baslangicTarihi) { date ->
                baslangicTarihi = date
                updateDateButtons(view)
                loadMasraflar()
            }
        }

        view.findViewById<View>(R.id.btnBitisTarihi).setOnClickListener {
            showDatePicker(bitisTarihi) { date ->
                bitisTarihi = date
                updateDateButtons(view)
                loadMasraflar()
            }
        }

        view.findViewById<View>(R.id.fabMasrafEkle).setOnClickListener {
            showMasrafDialog(null)
        }

        loadMasraflar()
    }

    private fun updateDateButtons(view: View) {
        val btnBaslangic = view.findViewById<android.widget.Button>(R.id.btnBaslangicTarihi)
        val btnBitis = view.findViewById<android.widget.Button>(R.id.btnBitisTarihi)
        btnBaslangic.text = baslangicTarihi?.let { displayFormat.format(it) } ?: "Başlangıç"
        btnBitis.text = bitisTarihi?.let { displayFormat.format(it) } ?: "Bitiş"
    }

    private fun showDatePicker(currentDate: Date?, onDateSelected: (Date) -> Unit) {
        val cal = Calendar.getInstance()
        currentDate?.let { cal.time = it }
        
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                cal.set(year, month, dayOfMonth)
                onDateSelected(cal.time)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun loadMasraflar() {
        lifecycleScope.launch {
            try {
                val snapshot = db.collection("masraflar").get().await()
                val allMasraflar = snapshot.toObjects<Masraf>()
                
                masraflarList.clear()
                
                // Tarih filtresi
                val filtered = allMasraflar.filter { masraf ->
                    try {
                        // DB'deki tarih formatı: "2026-05-22 10:10:38" veya "2026-05-22"
                        val mDateStr = masraf.tarih.substringBefore("T").substringBefore(" ")
                        val mDate = dateFormat.parse(mDateStr)
                        
                        if (mDate != null) {
                            val afterStart = baslangicTarihi == null || !mDate.before(dateFormat.parse(dateFormat.format(baslangicTarihi!!)))
                            val beforeEnd = bitisTarihi == null || !mDate.after(dateFormat.parse(dateFormat.format(bitisTarihi!!)))
                            afterStart && beforeEnd
                        } else true
                    } catch (e: Exception) {
                        true
                    }
                }.sortedByDescending { it.tarih }
                
                masraflarList.addAll(filtered)
                adapter.notifyDataSetChanged()
                
                val toplam = filtered.sumOf { it.tutar }
                view?.findViewById<android.widget.TextView>(R.id.tvToplamMasraf)?.text = 
                    String.format(Locale.US, "Toplam: %.2f ₺", toplam)
                    
            } catch (e: Exception) {
                if (!com.irem.takip.data.repository.OfflineSyncManager.isNetworkAvailable(requireContext())) {
                    Toast.makeText(requireContext(), "İnternet bağlantısı yok, masraflar yüklenemedi.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), "Masraflar yüklenemedi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showMasrafDialog(masraf: Masraf?) {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_masraf_ekle, null)
        val etBaslik = dialogView.findViewById<EditText>(R.id.etMasrafBaslik)
        val etTutar = dialogView.findViewById<EditText>(R.id.etMasrafTutar)
        val etAciklama = dialogView.findViewById<EditText>(R.id.etMasrafAciklama)
        val etTarih = dialogView.findViewById<EditText>(R.id.etMasrafTarih)

        var selectedDate = masraf?.tarih?.substringBefore(" ") ?: dateFormat.format(Date())
        etTarih.setText(selectedDate)

        etTarih.setOnClickListener {
            val cal = Calendar.getInstance()
            try { cal.time = dateFormat.parse(selectedDate)!! } catch (e: Exception) {}
            DatePickerDialog(requireContext(), { _, y, m, d ->
                cal.set(y, m, d)
                selectedDate = dateFormat.format(cal.time)
                etTarih.setText(selectedDate)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        if (masraf != null) {
            etBaslik.setText(masraf.baslik)
            etTutar.setText(masraf.tutar.toString())
            etAciklama.setText(masraf.aciklama)
        }

        AlertDialog.Builder(requireContext())
            .setTitle(if (masraf == null) "Yeni Masraf" else "Masraf Düzenle")
            .setView(dialogView)
            .setPositiveButton("Kaydet") { _, _ ->
                val baslik = etBaslik.text.toString().trim()
                val tutarStr = etTutar.text.toString().replace(",", ".")
                val tutar = tutarStr.toDoubleOrNull() ?: 0.0
                val aciklama = etAciklama.text.toString().trim()

                if (baslik.isEmpty() || tutar <= 0) {
                    Toast.makeText(requireContext(), "Başlık ve tutar zorunludur", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val yeniMasraf = Masraf(
                    id = masraf?.id ?: java.util.UUID.randomUUID().toString(),
                    baslik = baslik,
                    tutar = tutar,
                    tarih = selectedDate + " 12:00:00", // Saat çok önemli değil
                    aciklama = aciklama,
                    yil = FiscalYearManager.activeYear
                )

                lifecycleScope.launch {
                    try {
                        db.collection("masraflar").document(yeniMasraf.id).set(yeniMasraf).await()
                        Toast.makeText(requireContext(), "Masraf kaydedildi", Toast.LENGTH_SHORT).show()
                        loadMasraflar()
                    } catch (e: Exception) {
                        Toast.makeText(requireContext(), "Hata: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun deleteMasraf(masraf: Masraf) {
        AlertDialog.Builder(requireContext())
            .setTitle("Sil")
            .setMessage("${masraf.baslik} silinecek. Emin misiniz?")
            .setPositiveButton("Evet") { _, _ ->
                lifecycleScope.launch {
                    try {
                        db.collection("masraflar").document(masraf.id).delete().await()
                        Toast.makeText(requireContext(), "Silindi", Toast.LENGTH_SHORT).show()
                        loadMasraflar()
                    } catch (e: Exception) {
                        Toast.makeText(requireContext(), "Silinemedi", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Hayır", null)
            .show()
    }
}
