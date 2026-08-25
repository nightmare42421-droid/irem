package com.irem.takip.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.irem.takip.databinding.ItemCariGroupBinding
import com.irem.takip.model.CariGroup

class CariGroupAdapter(
    private var list: MutableList<CariGroup>,
    private val onEdit: (CariGroup) -> Unit,
    private val onDelete: (CariGroup) -> Unit
) : RecyclerView.Adapter<CariGroupAdapter.VH>() {

    inner class VH(val b: ItemCariGroupBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(ItemCariGroupBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(h: VH, pos: Int) {
        val g = list[pos]
        h.b.tvGroupName.text = g.name

        // Senin XML'deki buton isimlerine göre ayarlandı:
        h.b.btnGroupDuzenle.setOnClickListener { onEdit(g) }
        h.b.btnGroupSil.setOnClickListener { onDelete(g) }
    }

    override fun getItemCount() = list.size

    fun updateList(newList: List<CariGroup>) {
        list.clear()
        list.addAll(newList)
        notifyDataSetChanged()
    }
}