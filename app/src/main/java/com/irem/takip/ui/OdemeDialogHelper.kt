package com.irem.takip.ui

import com.irem.takip.FiscalYearManager

import io.github.jan.supabase.postgrest.postgrest

import android.app.DatePickerDialog
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.R
import com.irem.takip.data.repository.SupabaseRepository
import com.irem.takip.model.Odeme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class OdemeDialogHelper(private val fragment: Fragment) {

    private val db = SupabaseDataStore.getInstance()
    private val repository = SupabaseRepository()
    private val sdf = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR"))

    fun gosterOdemeDialog(
        cariId: String,
        cariAd: String,
        oncekiBakiye: Double,
        onOdemeKaydedildi: (Odeme) -> Unit
    ) {
        val context = fragment.context ?: return
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_odeme, null)

        val spOdemeTipi = dialogView.findViewById<Spinner>(R.id.spOdemeTipi)
        val etOdemeTutar = dialogView.findViewById<EditText>(R.id.etOdemeTutar)
        val tvOdemeTarih = dialogView.findViewById<TextView>(R.id.tvOdemeTarih)
        val etOdemeAciklama = dialogView.findViewById<EditText>(R.id.etOdemeAciklama)
        val layoutBanka = dialogView.findViewById<LinearLayout>(R.id.layoutBanka)
        val etBankaAdi = dialogView.findViewById<EditText>(R.id.etBankaAdi)
        val etHesapNo = dialogView.findViewById<EditText>(R.id.etHesapNo)
        val etReferansNo = dialogView.findViewById<EditText>(R.id.etReferansNo)
        val layoutKrediKarti = dialogView.findViewById<LinearLayout>(R.id.layoutKrediKarti)
        val etKartSonDort = dialogView.findViewById<EditText>(R.id.etKartSonDort)
        val etTaksitSayisi = dialogView.findViewById<EditText>(R.id.etTaksitSayisi)
        val etKomisyonOran = dialogView.findViewById<EditText>(R.id.etKomisyonOran)
        val layoutCekSenetUyari = dialogView.findViewById<LinearLayout>(R.id.layoutCekSenetUyari)

        var secilenTarih = FiscalYearManager.defaultDateMillis()
        tvOdemeTarih.text = sdf.format(Date(secilenTarih))

        // Ödeme tipi değişikliğinde görünürlük ayarla
        spOdemeTipi.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                when (position) {
                    0 -> { // NAKIT
                        layoutBanka.visibility = View.GONE
                        layoutKrediKarti.visibility = View.GONE
                        layoutCekSenetUyari.visibility = View.GONE
                    }
                    1 -> { // HAVALE
                        layoutBanka.visibility = View.VISIBLE
                        layoutKrediKarti.visibility = View.GONE
                        layoutCekSenetUyari.visibility = View.GONE
                    }
                    2 -> { // KREDI KARTI
                        layoutBanka.visibility = View.GONE
                        layoutKrediKarti.visibility = View.VISIBLE
                        layoutCekSenetUyari.visibility = View.GONE
                    }
                    3, 4 -> { // ÇEK, SENET
                        layoutBanka.visibility = View.GONE
                        layoutKrediKarti.visibility = View.GONE
                        layoutCekSenetUyari.visibility = View.VISIBLE
                    }
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        tvOdemeTarih.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(fragment.requireContext(), { _, year, month, day ->
                val secilenCal = Calendar.getInstance().apply { set(year, month, day) }
                secilenTarih = secilenCal.timeInMillis
                tvOdemeTarih.text = sdf.format(Date(secilenTarih))
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        AlertDialog.Builder(fragment.requireContext())
            .setTitle("Ödeme Ekle - $cariAd")
            .setView(dialogView)
            .setPositiveButton("KAYDET") { _, _ ->
                val tutarStr = etOdemeTutar.text.toString().replace(",", ".")
                val tutar = tutarStr.toDoubleOrNull()

                if (tutar == null || tutar <= 0) {
                    Toast.makeText(fragment.context, "Geçerli tutar girin", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val odemeTipi = when (spOdemeTipi.selectedItemPosition) {
                    0 -> "NAKIT"
                    1 -> "HAVALE"
                    2 -> "KREDI_KARTI"
                    3 -> "CEK"
                    4 -> "SENET"
                    else -> "NAKIT"
                }

                val docRef = db.collection("Odemeler").document()
                val odeme = Odeme(
                    id = docRef.id,
                    cariId = cariId,
                    cariAd = cariAd,
                    tutar = tutar,
                    tarih = secilenTarih,
                    odemeTipi = odemeTipi,
                    isBorc = false,
                    aciklama = etOdemeAciklama.text.toString().trim(),
                    bankaAdi = etBankaAdi.text.toString().trim(),
                    hesapNo = etHesapNo.text.toString().trim(),
                    referansNo = etReferansNo.text.toString().trim(),
                    kartSonDort = etKartSonDort.text.toString().trim(),
                    taksitSayisi = etTaksitSayisi.text.toString().toIntOrNull() ?: 0,
                    komisyonOran = etKomisyonOran.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
                )

                // TEK SUPABASE KAYDI: Hem uzak_veri Hem Supabase
                docRef.set(odeme).addOnSuccessListener {
                    fragment.lifecycleScope.launch {
                        try {
                            repository.saveData("odemeler", odeme.id, odeme)
                            if (fragment.isAdded) {
                                Toast.makeText(fragment.context, "Ödeme kaydedildi", Toast.LENGTH_SHORT).show()
                            }
                            onOdemeKaydedildi(odeme)
                        } catch (e: Exception) {
                            Log.e("SupabaseError", "Ödeme Supabase kayit hatasi: ${e.message}")
                            if (fragment.isAdded) {
                                Toast.makeText(fragment.context, "Ödeme kaydedildi (uzak_veri)", Toast.LENGTH_SHORT).show()
                            }
                            onOdemeKaydedildi(odeme)
                        }
                    }
                }.addOnFailureListener { e ->
                    if (fragment.isAdded) {
                        Toast.makeText(fragment.context, "Hata: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("İPTAL", null)
            .show()
    }
}
