package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest

import android.app.AlertDialog
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.CariGroupAdapter
import com.irem.takip.data.repository.SupabaseRepository
import com.irem.takip.databinding.FragmentCariGruplariBinding
import com.irem.takip.model.CariGroup
import kotlinx.coroutines.launch

class CariGruplariFragment : Fragment(R.layout.fragment_cari_gruplari) {
    private var _binding: FragmentCariGruplariBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance()
    private val repository = SupabaseRepository()
    private lateinit var adapter: CariGroupAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCariGruplariBinding.bind(view)

        // Adapter başlatma
        adapter = CariGroupAdapter(
            mutableListOf(),
            onEdit = { grup -> duzenleDialog(grup) },
            onDelete = { grup -> silOnayi(grup) }
        )

        binding.rvCariGroups.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@CariGruplariFragment.adapter
        }

        binding.btnGrupEkle.setOnClickListener {
            val ad = binding.etGrupAdi.text.toString().trim()
            if (ad.isEmpty()) {
                Toast.makeText(context, "Grup adı boş olamaz!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val docRef = db.collection("CariGroups").document()
            val yeniGrup = CariGroup(id = docRef.id, name = ad)

            // TEK SUPABASE KAYDI: Hem uzak_veri Hem Supabase Kaydı
            docRef.set(yeniGrup).addOnSuccessListener {
                lifecycleScope.launch {
                    try {
                        repository.saveData("cari_gruplari", yeniGrup.id, yeniGrup)
                        if (_binding != null) {
                            binding.etGrupAdi.text.clear()
                            Toast.makeText(context, "$ad eklendi", Toast.LENGTH_SHORT).show()
                        }
                        verileriYukleSupabase()
                    } catch (e: Exception) {
                        Log.e("SupabaseError", "Cari Grup Supabase kayit hatasi: ${e.message}")
                    }
                }
            }
        }

        verileriYukleSupabase()
    }

    // SUPABASE OKUMA: Cari Gruplarını Supabase'den Çekip Listeliyoruz
    private fun verileriYukleSupabase() {
        lifecycleScope.launch {
            try {
                val list = com.irem.takip.data.repository.OfflineSyncManager.getCollection("cari_gruplari").let { com.irem.takip.data.repository.OfflineSyncManager.parseList<CariGroup>(it) }
                if (_binding == null) return@launch

                val gelenGruplar = list.toMutableList()
                gelenGruplar.sortBy { it.name }
                adapter.updateList(gelenGruplar)
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Cari gruplari yuklenemedi: ${e.message}")
            }
        }
    }

    private fun duzenleDialog(g: CariGroup) {
        val input = EditText(requireContext()).apply {
            setText(g.name)
            setSelection(g.name.length)
        }
        val container = FrameLayout(requireContext()).apply {
            val p = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            p.setMargins(60, 20, 60, 20)
            input.layoutParams = p
            addView(input)
        }

        AlertDialog.Builder(requireContext())
            .setTitle("Grubu Düzenle")
            .setView(container)
            .setPositiveButton("GÜNCELLE") { _, _ ->
                val yeniAd = input.text.toString().trim()
                if (yeniAd.isNotEmpty()) {
                    // TEK SUPABASE GÜNCELLEMESİ: Hem uzak_veri hem Supabase
                    db.collection("CariGroups").document(g.id).update("name", yeniAd).addOnSuccessListener {
                        lifecycleScope.launch {
                            try {
                                SupabaseClientProvider.client.postgrest["cari_gruplari"].update({
                                    set("ad", yeniAd)
                                }) {
                                    filter {
                                        eq("id", g.id)
                                    }
                                }
                                verileriYukleSupabase()
                            } catch (e: Exception) {
                                Log.e("SupabaseError", "Cari Grup güncelleme hatası: ${e.message}")
                            }
                        }
                    }
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun silOnayi(g: CariGroup) {
        AlertDialog.Builder(requireContext())
            .setTitle("Grup Sil")
            .setMessage("\"${g.name}\" grubunu silmek istediğinize emin misiniz?")
            .setPositiveButton("SİL") { _, _ ->
                // TEK SUPABASE SİLMESİ: Hem uzak_veri hem Supabase
                db.collection("CariGroups").document(g.id).delete().addOnSuccessListener {
                    lifecycleScope.launch {
                        try {
                            SupabaseClientProvider.client.postgrest["cari_gruplari"].delete {
                                filter {
                                    eq("id", g.id)
                                }
                            }
                            verileriYukleSupabase()
                        } catch (e: Exception) {
                            Log.e("SupabaseError", "Cari Grup silme hatası: ${e.message}")
                        }
                    }
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
