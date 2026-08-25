package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.FiscalYearManager
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.irem.takip.databinding.FragmentStokEkleBinding
import com.irem.takip.model.Category
import com.irem.takip.model.Product
import com.irem.takip.util.BarcodeScannerDialog
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.UUID

class StokEkleFragment : Fragment(R.layout.fragment_stok_ekle) {

    private var _binding: FragmentStokEkleBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance() // Supabase (Yedek/Geçiş Süreci)
    private var editProductId: String? = null

    companion object {
        private const val TAG = "StokEkleFragment"
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentStokEkleBinding.bind(view)

        editProductId = arguments?.getString("editProductId")

        // 1. SUPABASE'DEN KATEGORİLERİ YÜKLE
        kategorileriYukleFromSupabase()

        if (editProductId != null) {
            binding.btnSave.text = "GÜNCELLE"
            // 2. SUPABASE'DEN DÜZENLENECEK ÜRÜNÜ YÜKLE
            duzenleModuFromSupabase()
        }

        binding.btnAddCategory.setOnClickListener { kategoriEkleDialog() }
        binding.btnSave.setOnClickListener { kaydetVeyaGuncelle() }
        
        binding.btnScanBarcode.setOnClickListener {
            val scanner = BarcodeScannerDialog()
            scanner.onBarcodeScanned = { barcode ->
                binding.etBarcode.setText(barcode)
            }
            scanner.show(parentFragmentManager, "BarcodeScanner")
        }

        binding.btnPrintQr.setOnClickListener {
            yazdirQrEtiket()
        }
    }

    // ==========================================
    // 1. SUPABASE'DEN OKUMA KISIMLARI
    // ==========================================

    private fun duzenleModuFromSupabase() {
        val pId = editProductId ?: return
        lifecycleScope.launch {
            try {
                val p = SupabaseClientProvider.client.postgrest["stoklar"].select { filter { eq("id", pId); eq("yil", FiscalYearManager.activeYear) } }.decodeList<Product>()
                    .find { it.id == pId && it.yil == FiscalYearManager.activeYear }

                if (_binding == null || p == null) return@launch

                binding.etProductName.setText(p.name)
                binding.etBarcode.setText(p.barcode)
                binding.etCenterStock.setText(p.centerStock.toString())
                binding.etVehicleStock.setText(p.vehicleStock.toString())
                binding.etPurchasePrice.setText(p.purchasePrice.toString())
                binding.etSalePrice.setText(p.salePrice.toString())

                val adp = binding.spinnerCategory.adapter as? ArrayAdapter<String>
                adp?.getPosition(p.category)?.let { if (it >= 0) binding.spinnerCategory.setSelection(it) }
                
                binding.btnPrintQr.visibility = View.VISIBLE


            } catch (e: Exception) {
                Log.e(TAG, "Supabase Ürün Detay Yükleme Hatası", e)
                if (_binding != null && isAdded) {
                    Toast.makeText(context, "Ürün bilgileri çekilemedi: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun kategorileriYukleFromSupabase() {
        lifecycleScope.launch {
            try {
                val result = SupabaseClientProvider.client.postgrest["urun_gruplari"].select().decodeList<Category>()

                if (_binding == null || !isAdded) return@launch

                val cats = result.map { it.name }.toMutableList()
                if (cats.isEmpty()) cats.add("Genel")

                context?.let { ctx ->
                    val adp = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, cats)
                    adp.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    binding.spinnerCategory.adapter = adp
                }

            } catch (e: Exception) {
                Log.e(TAG, "Supabase Kategori Yükleme Hatası", e)
                if (_binding != null && isAdded) {
                    context?.let { ctx ->
                        val fallbackAdapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, mutableListOf("Genel"))
                        fallbackAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                        binding.spinnerCategory.adapter = fallbackAdapter
                    }
                }
            }
        }
    }

    // ==========================================
    // 2. KATEGORİ EKLEME (ÇİFT YAZMALI)
    // ==========================================

    private fun kategoriEkleDialog() {
        val input = EditText(requireContext()).apply {
            hint = "Kategori Adı"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val container = FrameLayout(requireContext()).apply {
            val p = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            p.setMargins(50, 20, 50, 20); input.layoutParams = p; addView(input)
        }
        AlertDialog.Builder(requireContext()).setTitle("Yeni Kategori").setView(container)
            .setPositiveButton("Ekle") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    kategoriKaydetRepository(name)
                }
            }.setNegativeButton("İptal", null).show()
    }

    private fun kategoriKaydetRepository(categoryName: String) {
        val catId = UUID.randomUUID().toString()
        val category = Category(id = catId, name = categoryName)

        lifecycleScope.launch {
            try {
                // OfflineSyncManager destekli kategori ekleme
                com.irem.takip.data.repository.SupabaseDataStore.getInstance().collection("urun_gruplari").document(category.id).set(category).await()
                

                if (_binding != null && isAdded) {
                    // Listeyi Supabase'den Yenile
                    kategorileriYukleFromSupabase()
                    Toast.makeText(context, "Kategori eklendi", Toast.LENGTH_SHORT).show()
                }

            } catch (e: Exception) {
                Log.e(TAG, "Kategori Ekleme Hatası", e)
                if (_binding != null && isAdded) {
                    Toast.makeText(context, "Kategori eklenirken hata: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ==========================================
    // 3. ÜRÜN KAYDET / GÜNCELLE (ÇİFT YAZMA)
    // ==========================================

    private fun kaydetVeyaGuncelle() {
        val name = binding.etProductName.text.toString().trim()
        if (name.isEmpty()) {
            Toast.makeText(context, "Ürün adı boş olamaz!", Toast.LENGTH_SHORT).show()
            return
        }

        val category = binding.spinnerCategory.selectedItem?.toString() ?: "Genel"
        val centerStock = binding.etCenterStock.text.toString().toIntOrNull() ?: 0
        val vehicleStock = binding.etVehicleStock.text.toString().toIntOrNull() ?: 0
        val purchasePrice = binding.etPurchasePrice.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
        val salePrice = binding.etSalePrice.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0

        binding.btnSave.isEnabled = false
        val id = editProductId ?: UUID.randomUUID().toString()

        val barcode = binding.etBarcode.text.toString().trim()
        val product = Product(
            id = id,
            name = name,
            category = category,
            centerStock = centerStock,
            vehicleStock = vehicleStock,
            purchasePrice = purchasePrice,
            salePrice = salePrice,
            barcode = barcode
        )

        lifecycleScope.launch {
            try {
                // Ürün yazımı merkezi normalizasyon katmanından geçer.
                // Böylece name/category alanları urun_adi/urun_grubu ve stok miktarı alanlarına da yazılır.
                db.collection("Products").document(id).set(product).await()
                

                if (_binding != null && isAdded) {
                    val msg = if (editProductId == null) "Ürün kaydedildi" else "Ürün güncellendi"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    
                    if (editProductId != null) {
                        parentFragmentManager.popBackStack()
                    } else {
                        alanlarTemizle()
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Ürün Kayıt/Güncelleme Hatası", e)
                if (_binding != null && isAdded) {
                    binding.btnSave.isEnabled = true
                    Toast.makeText(context, "Hata: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun alanlarTemizle() {
        binding.etProductName.text.clear()
        binding.etBarcode.text.clear()
        binding.btnPrintQr.visibility = View.GONE
        binding.etCenterStock.text.clear()
        binding.etVehicleStock.text.clear()
        binding.etPurchasePrice.text.clear()
        binding.etSalePrice.text.clear()
        binding.btnSave.isEnabled = true
    }

    private fun yazdirQrEtiket() {
        val pId = editProductId ?: return
        val pName = binding.etProductName.text.toString().trim()
        val pPrice = binding.etSalePrice.text.toString().trim()
        
        try {
            // 1. QR Kod Üret (UUID)
            val writer = QRCodeWriter()
            val bitMatrix = writer.encode(pId, BarcodeFormat.QR_CODE, 200, 200)
            val width = bitMatrix.width
            val height = bitMatrix.height
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
            for (x in 0 until width) {
                for (y in 0 until height) {
                    bitmap.setPixel(x, y, if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }

            // 2. Termal Etiket PDF Oluştur (Örn: 58mm rulo için ~226x300 piksel)
            val pdf = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(226, 300, 1).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas
            val paint = Paint()

            // QR Kodu çiz (Ortalayarak)
            val qrLeft = (226f - 200f) / 2f
            canvas.drawBitmap(bitmap, qrLeft, 10f, paint)

            // Ürün adını çiz (Uzunsa kırp)
            paint.isFakeBoldText = true
            paint.textSize = 14f
            paint.textAlign = Paint.Align.CENTER
            val shortName = if (pName.length > 20) pName.take(18) + ".." else pName
            canvas.drawText(shortName, 113f, 230f, paint)

            // Fiyatı çiz
            paint.textSize = 16f
            canvas.drawText("$pPrice TL", 113f, 260f, paint)

            pdf.finishPage(page)

            // 3. PDF'i kaydet ve Paylaş
            val file = File(requireContext().cacheDir, "Etiket_${pId}.pdf")
            pdf.writeTo(FileOutputStream(file))
            pdf.close()

            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Etiketi Yazdır/Paylaş"))

        } catch (e: Exception) {
            Log.e(TAG, "QR Etiket yazdırma hatası", e)
            Toast.makeText(requireContext(), "Etiket oluşturulamadı.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
