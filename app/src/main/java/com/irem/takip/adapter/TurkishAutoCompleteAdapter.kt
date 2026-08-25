package com.irem.takip.adapter

import android.content.Context
import android.widget.ArrayAdapter
import android.widget.Filter
import com.irem.takip.util.containsPartial

/**
 * Türkçe karakter hassasiyeti olmayan ve parçalı arama yapan AutoComplete adapter
 */
class TurkishAutoCompleteAdapter(
    context: Context,
    resource: Int,
    private val items: List<String>
) : ArrayAdapter<String>(context, resource, items) {

    private val filteredItems = mutableListOf<String>()

    init {
        filteredItems.addAll(items)
    }

    override fun getCount(): Int = filteredItems.size

    override fun getItem(position: Int): String? = filteredItems.getOrNull(position)

    override fun getFilter(): Filter {
        return object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                val query = constraint?.toString() ?: ""
                val results = FilterResults()

                if (query.isEmpty()) {
                    results.values = items
                    results.count = items.size
                } else {
                    val filtered = items.filter { it.containsPartial(query) }
                    results.values = filtered
                    results.count = filtered.size
                }

                return results
            }

            @Suppress("UNCHECKED_CAST")
            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                filteredItems.clear()
                if (results != null && results.count > 0) {
                    filteredItems.addAll(results.values as List<String>)
                }
                notifyDataSetChanged()
            }
        }
    }
}
