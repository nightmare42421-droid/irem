package com.irem.takip.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import android.provider.MediaStore
import android.graphics.ImageDecoder
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.irem.takip.R
import com.irem.takip.adapter.OcrProductAdapter
import com.irem.takip.databinding.FragmentOcrScannerBinding
import com.irem.takip.model.OcrProductItem
import com.irem.takip.util.GeminiOcrHelper
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class OcrScannerFragment : Fragment(R.layout.fragment_ocr_scanner) {

    private var _binding: FragmentOcrScannerBinding? = null
    private val binding get() = _binding!!

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService

    private val ocrItems = mutableListOf<OcrProductItem>()
    private lateinit var adapter: OcrProductAdapter

    private val pickMultipleImagesLauncher = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            lifecycleScope.launch {
                if (_binding == null) return@launch
                binding.btnGalleryOcr.isEnabled = false
                binding.btnCaptureOcr.isEnabled = false
                Toast.makeText(requireContext(), "${uris.size} belge okunuyor...", Toast.LENGTH_SHORT).show()
                try {
                    val newItems = withContext(Dispatchers.Default) {
                        val bitmaps = uris.mapNotNull { uri ->
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                    val source = ImageDecoder.createSource(requireContext().contentResolver, uri)
                                    ImageDecoder.decodeBitmap(source)
                                } else {
                                    @Suppress("DEPRECATION")
                                    MediaStore.Images.Media.getBitmap(requireContext().contentResolver, uri)
                                }
                            } catch (e: Exception) {
                                null
                            }
                        }
                        // Gemini için şimdilik sadece ilk resmi işliyoruz (veya tümünü tek tek işleyip birleştirebiliriz)
                        if (bitmaps.isNotEmpty()) GeminiOcrHelper.processImage(bitmaps.first()) else emptyList()
                    }

                    if (_binding == null) return@launch
                    
                    // Taslağa atmadan önce stoklarla otomatik eşleştirmeyi dene
                    matchWithExistingStocks(newItems)
                    
                    ocrItems.addAll(newItems)
                    adapter.notifyDataSetChanged()
                    Toast.makeText(requireContext(), "${newItems.size} satır bulundu.", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Log.e("OCR", "Galeri resim işleme hatası", e)
                    if (_binding != null) {
                        Toast.makeText(requireContext(), e.message ?: "Resim işlenemedi", Toast.LENGTH_LONG).show()
                    }
                } finally {
                    _binding?.btnGalleryOcr?.isEnabled = true
                    _binding?.btnCaptureOcr?.isEnabled = true
                }
            }
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startCamera()
        } else {
            Toast.makeText(requireContext(), "Kamera izni gerekli.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentOcrScannerBinding.bind(view)

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupRecyclerView()

        // Kamera artık otomatik açılmıyor, sadece butona basıldığında çalışacak.

        binding.btnCaptureOcr.setOnClickListener {
            if (!com.irem.takip.data.repository.OfflineSyncManager.isNetworkAvailable(requireContext())) {
                Toast.makeText(requireContext(), "İnternet bağlantısı yok! Gemini OCR işlemi gerçekleştirilemez.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (allPermissionsGranted()) {
                if (imageCapture == null) {
                    startCamera()
                    Toast.makeText(requireContext(), "Kamera başlatılıyor, lütfen bekleyin ve tekrar basın.", Toast.LENGTH_SHORT).show()
                } else {
                    // Yeni okuma yapmadan önce sepeti temizle
                    ocrItems.clear()
                    adapter.notifyDataSetChanged()
                    takePhotoAndProcess()
                }
            } else {
                requestPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
        
        binding.btnGalleryOcr.setOnClickListener {
            if (!com.irem.takip.data.repository.OfflineSyncManager.isNetworkAvailable(requireContext())) {
                Toast.makeText(requireContext(), "İnternet bağlantısı yok! Gemini OCR işlemi gerçekleştirilemez.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            // Yeni okuma yapmadan önce sepeti temizle
            ocrItems.clear()
            adapter.notifyDataSetChanged()
            pickMultipleImagesLauncher.launch("image/*")
        }

        binding.btnAktar.setOnClickListener {
            if (ocrItems.isEmpty()) {
                Toast.makeText(requireContext(), "Sepet boş", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val islemSecimDialog = MaterialAlertDialogBuilder(requireContext())
                .setTitle("Nereye Aktarılsın?")
                .setItems(arrayOf("Satış Yap", "Mal Alımı", "Toplu Stok Girişi")) { _, which ->
                    val gson = com.google.gson.Gson()
                    val jsonItems = gson.toJson(ocrItems)
                    val bundle = Bundle().apply { putString("ocrItems", jsonItems) }
                    
                    val mainActivity = activity as? com.irem.takip.MainActivity ?: return@setItems
                    when (which) {
                        0 -> {
                            val fragment = SatisFragment().apply { arguments = bundle }
                            mainActivity.loadFragment(fragment, "Satış Yap")
                        }
                        1 -> {
                            val fragment = AlimFragment().apply { arguments = bundle }
                            mainActivity.loadFragment(fragment, "Mal Alımı")
                        }
                        2 -> {
                            // Toplu Stok Girişi: Yeni ürünleri kaydet, mevcutları atla.
                            lifecycleScope.launch {
                                try {
                                    var eklenen = 0
                                    for (item in ocrItems) {
                                        if (item.isNewProduct && item.matchedProductId == null) {
                                            val satisFiyat = if (item.extractedPrice != null && item.extractedPrice > 0) item.extractedPrice * 1.2 else 0.0
                                            val yeniUrun = com.irem.takip.model.Product(
                                                id = java.util.UUID.randomUUID().toString(),
                                                name = item.extractedName,
                                                category = "OCR",
                                                centerStock = item.extractedQuantity.coerceAtLeast(1),
                                                vehicleStock = 0,
                                                purchasePrice = item.extractedPrice ?: 0.0,
                                                salePrice = satisFiyat, // %20 varsayılan kâr
                                                yil = com.irem.takip.FiscalYearManager.activeYear
                                            )
                                            com.irem.takip.SupabaseClientProvider.client.postgrest["stoklar"].insert(yeniUrun)
                                            eklenen++
                                        }
                                    }
                                    Toast.makeText(requireContext(), "$eklenen yeni stok başarıyla açıldı.", Toast.LENGTH_LONG).show()
                                    ocrItems.clear()
                                    adapter.notifyDataSetChanged()
                                } catch (e: Exception) {
                                    Log.e("OCR", "Toplu stok kayıt hatası", e)
                                    Toast.makeText(requireContext(), "Stoklar kaydedilemedi: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                }
                .setNegativeButton("İptal", null)
                .create()
            islemSecimDialog.show()
        }
    }

    private fun setupRecyclerView() {
        adapter = OcrProductAdapter(
            ocrItems,
            onMatchClick = { item, position ->
                showMatchDialog(item, position)
            },
            onDeleteClick = { position ->
                ocrItems.removeAt(position)
                adapter.notifyItemRemoved(position)
            }
        )
        binding.rvOcrItems.layoutManager = LinearLayoutManager(requireContext())
        binding.rvOcrItems.adapter = adapter
    }

    private fun startCamera() {
        binding.viewFinder.visibility = View.VISIBLE
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()
            val preview = androidx.camera.core.Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(binding.viewFinder.surfaceProvider)
                }

            imageCapture = ImageCapture.Builder().build()

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    viewLifecycleOwner, cameraSelector, preview, imageCapture
                )
            } catch (exc: Exception) {
                Log.e("OCR", "Use case binding failed", exc)
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun takePhotoAndProcess() {
        val imageCapture = imageCapture ?: return

        imageCapture.takePicture(
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = image.toBitmap()
                    image.close()

                    lifecycleScope.launch {
                        if (_binding == null) return@launch
                        binding.btnCaptureOcr.isEnabled = false
                        binding.btnGalleryOcr.isEnabled = false
                        Toast.makeText(requireContext(), "Okunuyor...", Toast.LENGTH_SHORT).show()
                        
                        try {
                            val newItems = withContext(Dispatchers.Default) {
                                GeminiOcrHelper.processImage(bitmap)
                            }
                            
                            if (_binding == null) return@launch
                            
                            // Taslağa atmadan önce stoklarla otomatik eşleştirmeyi dene
                            matchWithExistingStocks(newItems)
                            
                            ocrItems.addAll(newItems)
                            adapter.notifyDataSetChanged()
                            Toast.makeText(requireContext(), "${newItems.size} satır bulundu.", Toast.LENGTH_SHORT).show()
                            
                            // Okuma bitince kamerayı kapat
                            binding.viewFinder.visibility = View.GONE
                            val cameraProvider = ProcessCameraProvider.getInstance(requireContext()).get()
                            cameraProvider.unbindAll()
                        } catch (e: Exception) {
                            Log.e("OCR", "Kamera resim işleme hatası", e)
                            if (_binding != null) {
                                Toast.makeText(requireContext(), e.message ?: "Resim işlenemedi", Toast.LENGTH_LONG).show()
                            }
                        } finally {
                            _binding?.btnCaptureOcr?.isEnabled = true
                            _binding?.btnGalleryOcr?.isEnabled = true
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("OCR", "Photo capture failed: ${exception.message}", exception)
                }
            }
        )
    }

    private fun normalizeString(input: String): String {
        return input.lowercase(java.util.Locale("tr", "TR"))
            .replace(Regex("[^a-z0-9çğıöşü ]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private suspend fun matchWithExistingStocks(newItems: List<OcrProductItem>) {
        try {
            val stoklar = com.irem.takip.SupabaseClientProvider.client.postgrest["stoklar"]
                .select { filter { eq("yil", com.irem.takip.FiscalYearManager.activeYear) } }
                .decodeList<com.irem.takip.model.Product>()
                
            val aliasStore = com.irem.takip.data.repository.SupabaseDataStore.collection("ocr_aliases")
            val aliases = try { aliasStore.get().await().toObjects<com.irem.takip.model.OcrAlias>() } catch (e: Exception) { emptyList() }
                
            if (stoklar.isEmpty()) return

            for (item in newItems) {
                val normalizedOcrName = normalizeString(item.extractedName)
                
                // 0. Öğrenilmiş Alias Eşleşmesi
                val aliasMatch = aliases.find { alias -> normalizeString(alias.aliasName) == normalizedOcrName }
                if (aliasMatch != null) {
                    val targetStock = stoklar.find { stok -> stok.id == aliasMatch.productId }
                    if (targetStock != null) {
                        item.matchedProductId = targetStock.id
                        item.matchedProductName = targetStock.name
                        item.extractedName = targetStock.name
                        item.isNewProduct = false
                        continue
                    }
                }
                
                // 1. Tam eşleşme (Büyük/küçük harf ve noktalama duyarsız)
                var bestMatch = stoklar.find { normalizeString(it.name) == normalizedOcrName }
                
                // 2. Kapsama eşleşmesi (OCR adı, stok adını içeriyorsa veya tam tersi)
                if (bestMatch == null) {
                    val possibleMatches = stoklar.filter { 
                        val normStok = normalizeString(it.name)
                        normStok.isNotEmpty() && normalizedOcrName.isNotEmpty() && 
                        (normStok.contains(normalizedOcrName) || normalizedOcrName.contains(normStok)) 
                    }
                    if (possibleMatches.size == 1) {
                        bestMatch = possibleMatches.first()
                    }
                }
                
                // 3. Kelime bazlı (Token) eşleşme: Örneğin "37x40 ağır hizmet kelepçe" ile "37x40 ideal ağır hizmet kelepçe"
                if (bestMatch == null) {
                    val ocrTokens = normalizedOcrName.split(" ").filter { it.length > 2 || it.contains(Regex("[0-9]")) }.toSet()
                    if (ocrTokens.isNotEmpty()) {
                        var maxScore = 0.0
                        var tokenMatch: com.irem.takip.model.Product? = null
                        
                        for (stok in stoklar) {
                            val stokTokens = normalizeString(stok.name).split(" ").toSet()
                            val intersection = ocrTokens.intersect(stokTokens).size
                            val union = ocrTokens.union(stokTokens).size
                            val score = intersection.toDouble() / union.toDouble()
                            
                            // Eğer kelimelerin en az %40'ı aynıysa ve en yüksek skorsa seç (örn: "37x40 ağır hizmet kelepçe" -> "37x40 ideal ağır hizmet kelepçe")
                            if (score >= 0.40 && score > maxScore) {
                                maxScore = score
                                tokenMatch = stok
                            }
                        }
                        bestMatch = tokenMatch
                    }
                }
                
                if (bestMatch != null) {
                    item.matchedProductId = bestMatch.id
                    item.matchedProductName = bestMatch.name
                    item.extractedName = bestMatch.name // Taslak sepetindeki metni de günceller
                    item.isNewProduct = false
                } else {
                    // Eşleşme yoksa yeni ürün olarak işaretle, kullanıcı isterse sonradan eşleştirebilir
                    item.isNewProduct = true
                }
            }
        } catch (e: Exception) {
            Log.e("OCR", "Otomatik stok eşleştirme hatası", e)
        }
    }

    private fun showMatchDialog(item: OcrProductItem, position: Int) {
        lifecycleScope.launch {
            try {
                val stoklar = com.irem.takip.SupabaseClientProvider.client.postgrest["stoklar"]
                    .select { filter { eq("yil", com.irem.takip.FiscalYearManager.activeYear) } }
                    .decodeList<com.irem.takip.model.Product>()

                val stokAdlar = stoklar.map { it.name }
                var secilenStokId: String? = null
                var secilenStokAd: String? = null

                val dv = com.irem.takip.databinding.DialogOcrMatchBinding.inflate(layoutInflater)
                dv.tvOcrName.text = "Okunan: ${item.extractedName}"

                val arrayAdapter = android.widget.ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, stokAdlar)
                dv.acMatchStok.setAdapter(arrayAdapter)
                
                // Eğer daha önce eşleşmişse veya benzer bir isim varsa önceden doldur
                val benzerStok = stoklar.find { it.name.contains(item.extractedName, ignoreCase = true) || item.extractedName.contains(it.name, ignoreCase = true) }
                if (item.matchedProductName != null) {
                    dv.acMatchStok.setText(item.matchedProductName, false)
                    secilenStokId = item.matchedProductId
                    secilenStokAd = item.matchedProductName
                } else if (benzerStok != null) {
                    dv.acMatchStok.setText(benzerStok.name, false)
                    secilenStokId = benzerStok.id
                    secilenStokAd = benzerStok.name
                }

                dv.acMatchStok.setOnItemClickListener { parent, _, pos, _ ->
                    val secilenAd = parent.getItemAtPosition(pos) as String
                    val stok = stoklar.find { it.name == secilenAd }
                    if (stok != null) {
                        secilenStokId = stok.id
                        secilenStokAd = stok.name
                    }
                }

                val dialog = MaterialAlertDialogBuilder(requireContext())
                    .setView(dv.root)
                    .create()

                dv.btnMatchSave.setOnClickListener {
                    // Kullanıcı listeden seçmeden elle yazdıysa
                    val yazilanAd = dv.acMatchStok.text.toString()
                    val eslesenStok = stoklar.find { it.name == yazilanAd }
                    if (eslesenStok != null) {
                        secilenStokId = eslesenStok.id
                        secilenStokAd = eslesenStok.name
                    }

                    if (secilenStokId != null) {
                        // Kullanıcının manuel seçimini öğren (Alias olarak kaydet)
                        val originalName = item.extractedName
                        item.matchedProductId = secilenStokId
                        item.matchedProductName = secilenStokAd
                        item.extractedName = secilenStokAd ?: originalName
                        item.isNewProduct = false
                        adapter.notifyItemChanged(position)
                        dialog.dismiss()
                        
                        // Arka planda Supabase'e alias ekle
                        lifecycleScope.launch(Dispatchers.IO) {
                            try {
                                val alias = com.irem.takip.model.OcrAlias(
                                    productId = secilenStokId!!,
                                    aliasName = originalName,
                                    yil = com.irem.takip.FiscalYearManager.activeYear
                                )
                                com.irem.takip.data.repository.SupabaseDataStore.collection("ocr_aliases")
                                    .document(alias.id)
                                    .set(alias)
                                    .await()
                            } catch (e: Exception) {
                                Log.e("OCR", "Alias kaydedilemedi", e)
                            }
                        }
                    } else {
                        Toast.makeText(requireContext(), "Lütfen listeden bir stok seçin veya Yeni Stok Aç deyin.", Toast.LENGTH_SHORT).show()
                    }
                }

                dv.btnNewStock.setOnClickListener {
                    item.matchedProductId = null
                    item.matchedProductName = item.extractedName // Kendi adıyla yeni açılacak
                    item.isNewProduct = true
                    adapter.notifyItemChanged(position)
                    dialog.dismiss()
                }

                dialog.show()
            } catch (e: Exception) {
                Log.e("OCR", "Stok yükleme hatası", e)
                Toast.makeText(requireContext(), "Stoklar yüklenemedi", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun allPermissionsGranted() = ContextCompat.checkSelfPermission(
        requireContext(), Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    override fun onDestroyView() {
        super.onDestroyView()
        cameraExecutor.shutdown()
        _binding = null
    }
}
