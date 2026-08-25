package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.FiscalYearManager
import com.irem.takip.MainActivity
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.adapter.ProductAdapter
import com.irem.takip.databinding.FragmentStokListesiBinding
import com.irem.takip.model.Product
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

class StokListesiFragment : Fragment(R.layout.fragment_stok_listesi) {
    private var _binding: FragmentStokListesiBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance() // Supabase (Yedek/Geçiş Süreci)
    private val tumUrunler = mutableListOf<Product>()
    private lateinit var adapter: ProductAdapter

    // Filtreleme için gerekli değişken
    private var secilenGrup: String = "Tüm Gruplar"

    companion object {
        private const val TAG = "StokListesiFragment"
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentStokListesiBinding.bind(view)

        adapter = ProductAdapter(
            mutableListOf(),
            onEdit = { p ->
                (requireActivity() as MainActivity).loadFragment(
                    StokEkleFragment().apply {
                        arguments = Bundle().apply { putString("editProductId", p.id) }
                    },
                    "Ürün Düzenle"
                )
            },
            onDelete = { p -> silOnayi(p) }
        )
        binding.rvProducts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvProducts.adapter = adapter

        // --- OKUMAYI SUPABASE'DEN YAPIYORUZ ---
        loadUrunlerFromSupabase()
        setupFiltreleme()
    }

    // ==========================================
    // 1. SUPABASE'DEN OKUMA KISMI
    // ==========================================

    private fun loadUrunlerFromSupabase() {
        lifecycleScope.launch {
            try {
                // OfflineSyncManager üzerinden cache destekli okuma
                val result = com.irem.takip.data.repository.OfflineSyncManager.fetchWithFallback<Product>("stoklar") {
                    SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                }.filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch

                tumUrunler.clear()
                tumUrunler.addAll(result)

                val gruplarSet = mutableSetOf<String>()
                gruplarSet.add("Tüm Gruplar")

                result.forEach { product ->
                    if (product.category.isNotEmpty()) {
                        gruplarSet.add(product.category)
                    }
                }

                // Spinner'ı güncelle
                val grupListesi = gruplarSet.toList()
                val spinnerAdapter = ArrayAdapter(
                    requireContext(),
                    android.R.layout.simple_spinner_dropdown_item,
                    grupListesi
                )
                binding.spGroup.adapter = spinnerAdapter

                filtrele()

            } catch (e: Exception) {
                Log.e(TAG, "Supabase Stok Listesi Yükleme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Stok listesi çekilemedi: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun setupFiltreleme() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { filtrele() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        binding.btnFavoriFiltre.setOnCheckedChangeListener { _, _ -> filtrele() }
        binding.btnKritikStok.setOnCheckedChangeListener { _, _ -> filtrele() }

        binding.spGroup.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                secilenGrup = parent?.getItemAtPosition(position).toString()
                filtrele()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun filtrele() {
        if (_binding == null) return
        val q = binding.etSearch.text.toString().trim().lowercase()
        val sadeceFavoriler = binding.btnFavoriFiltre.isChecked
        val sadeceKritik = binding.btnKritikStok.isChecked

        val liste = tumUrunler.filter {
            val aramaTutar = q.isEmpty() || it.name.lowercase().contains(q) || it.category.lowercase().contains(q)
            val favoriTutar = !sadeceFavoriler || it.isFavorite
            val grupTutar = secilenGrup == "Tüm Gruplar" || it.category == secilenGrup
            val kritikTutar = !sadeceKritik || (it.centerStock + it.vehicleStock <= 5)

            aramaTutar && favoriTutar && grupTutar && kritikTutar
        }
        adapter.updateList(liste)
    }

    // ==========================================
    // 2. ÇİFT SİLME (TEK SUPABASE SİLMESİ) KISMI
    // ==========================================

    private fun silOnayi(p: Product) {
        AlertDialog.Builder(requireContext())
            .setTitle("Ürünü Sil")
            .setMessage("\"${p.name}\" silinecek. Emin misiniz?")
            .setPositiveButton("SİL") { _, _ ->
                urunSilRepository(p)
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun urunSilRepository(p: Product) {
        lifecycleScope.launch {
            try {
                // OfflineSyncManager üzerinden cache destekli silme (çevrimdışıysa kuyruğa atar)
                val supabaseJob = async {
                    com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("stoklar").document(p.id).delete().await()
                }

                // B) Supabase'dan Sil


                supabaseJob.await()
                

                if (_binding != null) {
                    Toast.makeText(context, "Ürün silindi", Toast.LENGTH_SHORT).show()
                    // Silindikten sonra listeyi Supabase'den tazeliyoruz
                    loadUrunlerFromSupabase()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Ürün Silme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Silme hatası: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
