package com.irem.takip.ui

import io.github.jan.supabase.postgrest.postgrest
import android.app.AlertDialog
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.data.repository.SupabaseDataStore
import com.irem.takip.R
import com.irem.takip.SupabaseClientProvider
import com.irem.takip.data.repository.SupabaseRepository
import com.irem.takip.databinding.FragmentGruplarBinding
import com.irem.takip.model.Category
import kotlinx.coroutines.launch

class GruplarFragment : Fragment(R.layout.fragment_gruplar) {
    private var _binding: FragmentGruplarBinding? = null
    private val binding get() = _binding!!
    private val db = SupabaseDataStore.getInstance()
    private val repository = SupabaseRepository()
    private val categoryList = mutableListOf<Category>()
    private lateinit var adapter: CategoryRecyclerAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentGruplarBinding.bind(view)

        adapter = CategoryRecyclerAdapter(categoryList,
            onEdit = { id, name -> duzenleDialog(id, name) },
            onDelete = { id, name -> silOnayi(id, name) }
        )
        binding.rvUrunGruplari.layoutManager = LinearLayoutManager(requireContext())
        binding.rvUrunGruplari.adapter = adapter

        binding.btnAddCategory.setOnClickListener {
            val name = binding.etCategoryName.text.toString().trim()
            if (name.isEmpty()) {
                Toast.makeText(context, "Grup adı boş olamaz!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val generatedId = db.collection("Categories").document().id
            val newCat = Category(id = generatedId, name = name)

            // TEK SUPABASE KAYDI: Hem uzak_veri Hem Supabase Kaydı
            db.collection("Categories").document(generatedId).set(mapOf("name" to name))
                .addOnSuccessListener {
                    lifecycleScope.launch {
                        try {
                            repository.saveData("categories", newCat.id, newCat)
                            if (_binding != null && isAdded) {
                                binding.etCategoryName.text.clear()
                                Toast.makeText(context, "$name eklendi", Toast.LENGTH_SHORT).show()
                            }
                            verileriYukleSupabase()
                        } catch (e: Exception) {
                            Log.e("SupabaseError", "Kategori Supabase kayit hatasi: ${e.message}")
                        }
                    }
                }
        }

        verileriYukleSupabase()
    }

    // SUPABASE OKUMA: Ürün Gruplarını (Kategorileri) Supabase'den Çekiyoruz
    private fun verileriYukleSupabase() {
        lifecycleScope.launch {
            try {
                val list = com.irem.takip.data.repository.OfflineSyncManager.getCollection("urun_gruplari").let { com.irem.takip.data.repository.OfflineSyncManager.parseList<Category>(it) }
                if (_binding == null) return@launch
                categoryList.clear()
                categoryList.addAll(list.sortedBy { it.name })
                adapter.notifyDataSetChanged()
            } catch (e: Exception) {
                Log.e("SupabaseRead", "Kategoriler yuklenemedi: ${e.message}")
            }
        }
    }

    private fun duzenleDialog(id: String, mevcutAd: String) {
        val input = EditText(requireContext()).apply { setText(mevcutAd) }
        val container = android.widget.FrameLayout(requireContext()).apply {
            val p = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            p.setMargins(50, 20, 50, 20)
            input.layoutParams = p
            addView(input)
        }
        AlertDialog.Builder(requireContext())
            .setTitle("Grubu Düzenle")
            .setView(container)
            .setPositiveButton("Güncelle") { _, _ ->
                val yeniAd = input.text.toString().trim()
                if (yeniAd.isNotEmpty()) {
                    // TEK SUPABASE GÜNCELLEMESİ: Hem uzak_veri hem Supabase Güncelleme
                    db.collection("Categories").document(id).update("name", yeniAd)
                        .addOnSuccessListener {
                            lifecycleScope.launch {
                                try {
                                    SupabaseClientProvider.client.postgrest["urun_gruplari"].update({
                                        set("ad", yeniAd)
                                    }) {
                                        filter {
                                            eq("id", id)
                                        }
                                    }
                                    if (isAdded) {
                                        Toast.makeText(context, "Güncellendi", Toast.LENGTH_SHORT).show()
                                    }
                                    verileriYukleSupabase()
                                } catch (e: Exception) {
                                    Log.e("SupabaseError", "Kategori güncelleme hatası: ${e.message}")
                                }
                            }
                        }
                }
            }
            .setNegativeButton("İptal", null).show()
    }

    private fun silOnayi(id: String, name: String) {
        AlertDialog.Builder(requireContext())
            .setTitle("Grubu Sil")
            .setMessage("'$name' grubunu silmek istediğinize emin misiniz?\n\nBu gruptaki ürünler etkilenmez.")
            .setPositiveButton("SİL") { _, _ ->
                // TEK SUPABASE SİLMESİ: Hem uzak_veri hem Supabase Silme
                db.collection("Categories").document(id).delete()
                    .addOnSuccessListener {
                        lifecycleScope.launch {
                            try {
                                SupabaseClientProvider.client.postgrest["urun_gruplari"].delete {
                                    filter {
                                        eq("id", id)
                                    }
                                }
                                if (isAdded) {
                                    Toast.makeText(context, "$name silindi", Toast.LENGTH_SHORT).show()
                                }
                                verileriYukleSupabase()
                            } catch (e: Exception) {
                                Log.e("SupabaseError", "Kategori silme hatası: ${e.message}")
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

    // RecyclerView Adapter
    inner class CategoryRecyclerAdapter(
        private val list: List<Category>,
        private val onEdit: (String, String) -> Unit,
        private val onDelete: (String, String) -> Unit
    ) : RecyclerView.Adapter<CategoryRecyclerAdapter.VH>() {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvCategoryName)
            val btnEdit: ImageButton = view.findViewById(R.id.btnEdit)
            val btnDelete: ImageButton = view.findViewById(R.id.btnDelete)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.list_item_group, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(h: VH, pos: Int) {
            val cat = list[pos]
            h.tvName.text = cat.name
            h.btnEdit.setOnClickListener { onEdit(cat.id, cat.name) }
            h.btnDelete.setOnClickListener { onDelete(cat.id, cat.name) }
        }

        override fun getItemCount() = list.size
    }
}
