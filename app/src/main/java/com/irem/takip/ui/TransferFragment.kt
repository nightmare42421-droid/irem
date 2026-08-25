package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope

import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.FiscalYearManager
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.databinding.FragmentTransferBinding
import com.irem.takip.model.Product
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

class TransferFragment : Fragment(R.layout.fragment_transfer) {

    private var _binding: FragmentTransferBinding? = null
    private val binding get() = _binding!!

    private val db = SupabaseDataStore.getInstance()
    private val urunler = mutableListOf<Product>()
    private var secilenUrun: Product? = null

    companion object {
        private const val TAG = "TransferFragment"
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentTransferBinding.bind(view)

        // Okuma Supabase üzerinden yapılıyor
        urunleriYukleFromSupabase()

        binding.acTransferProduct.setOnItemClickListener { _, _, position, _ ->
            val adapter = binding.acTransferProduct.adapter
            val productName = adapter.getItem(position) as String
            secilenUrun = urunler.find { it.name == productName }
            secilenUrun?.let {
                binding.tvTransferStockInfo.text = "Stok: Merkez: ${it.centerStock} | Araç: ${it.vehicleStock}"
            }
        }

        binding.btnTransfer.setOnClickListener { transferYapRepository() }
    }

    // ==========================================
    // 1. SUPABASE'DEN OKUMA KISMI
    // ==========================================

    private fun urunleriYukleFromSupabase() {
        lifecycleScope.launch {
            try {
                val result = SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                    .filter { it.yil == FiscalYearManager.activeYear }

                if (_binding == null) return@launch

                urunler.clear()
                urunler.addAll(result)
                urunler.sortBy { it.name }

                val adapter = ArrayAdapter(
                    requireContext(),
                    android.R.layout.simple_dropdown_item_1line,
                    urunler.map { it.name }
                )
                binding.acTransferProduct.setAdapter(adapter)

            } catch (e: Exception) {
                Log.e(TAG, "Supabase Ürün Yükleme Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Ürünler yüklenemedi: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ==========================================
    // 2. ÇİFT STOK GÜNCELLEMESİ (DUAL-WRITE)
    // ==========================================

    private fun transferYapRepository() {
        val urun = secilenUrun ?: run {
            Toast.makeText(context, "Ürün seçin!", Toast.LENGTH_SHORT).show()
            return
        }

        val miktar = binding.etQuantity.text.toString().toIntOrNull() ?: 0
        if (miktar <= 0) {
            Toast.makeText(context, "Geçerli miktar girin!", Toast.LENGTH_SHORT).show()
            return
        }

        val merkezdenAraca = binding.rbToVehicle.isChecked

        if (merkezdenAraca && urun.centerStock < miktar) {
            Toast.makeText(context, "Merkez stok yetersiz! Mevcut: ${urun.centerStock}", Toast.LENGTH_LONG).show()
            return
        }
        if (!merkezdenAraca && urun.vehicleStock < miktar) {
            Toast.makeText(context, "Araç stok yetersiz! Mevcut: ${urun.vehicleStock}", Toast.LENGTH_LONG).show()
            return
        }

        binding.btnTransfer.isEnabled = false

        val yeniMerkezStok = if (merkezdenAraca) urun.centerStock - miktar else urun.centerStock + miktar
        val yeniAracStok = if (merkezdenAraca) urun.vehicleStock + miktar else urun.vehicleStock - miktar

        lifecycleScope.launch {
            try {
                val map = mapOf(
                    "center_stock" to yeniMerkezStok,
                    "merkez_miktar" to yeniMerkezStok,
                    "vehicle_stock" to yeniAracStok,
                    "arac_miktar" to yeniAracStok,
                    "miktar" to (yeniMerkezStok + yeniAracStok)
                )
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("stoklar").document(urun.id).update(map).await()
                

                if (_binding != null) {
                    val yon = if (merkezdenAraca) "Merkez → Araç" else "Araç → Merkez"
                    Toast.makeText(context, "$miktar adet ${urun.name} transferi yapıldı ($yon)", Toast.LENGTH_LONG).show()

                    // Arayüz ve Seçim Temizliği
                    binding.acTransferProduct.text.clear()
                    binding.etQuantity.text?.clear()
                    binding.tvTransferStockInfo.text = "Stok: Merkez: - | Araç: -"
                    secilenUrun = null

                    // Liste Stoklarını Yeniden Yükle
                    urunleriYukleFromSupabase()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Transfer İşlemi Hatası", e)
                if (_binding != null) {
                    Toast.makeText(context, "Hata oluştu: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            } finally {
                _binding?.btnTransfer?.isEnabled = true
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
