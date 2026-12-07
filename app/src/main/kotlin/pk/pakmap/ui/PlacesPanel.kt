package pk.pakmap.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import pk.pakmap.R
import pk.pakmap.core.location.LatLon
import pk.pakmap.feature.navigation.Instructions
import pk.pakmap.feature.search.Place
import pk.pakmap.feature.search.PoiFilter

/**
 * Left-side Places panel: toggle chips for place types (highlighted on the map) and a list of
 * the nearest matching places, closest first. Searching is done by the caller.
 */
class PlacesPanel(private val root: View, private val callbacks: Callbacks) {

    interface Callbacks {
        /** Highlight selection changed (also persist it). */
        fun onSelectionChanged(selected: Set<PoiFilter>)
        fun onPlaceChosen(place: Place)
    }

    private val chips: ViewGroup = root.findViewById(R.id.places_chips)
    private val list: ListView = root.findViewById(R.id.places_list)
    private val empty: View = root.findViewById(R.id.places_empty)
    private val adapter = Adapter()
    private var selected: Set<PoiFilter> = emptySet()

    val isShown: Boolean get() = root.visibility == View.VISIBLE

    init {
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> callbacks.onPlaceChosen(adapter.getItem(position)) }
        root.findViewById<View>(R.id.btn_close_places).setOnClickListener { hide() }
        val inflater = LayoutInflater.from(root.context)
        for (f in PoiFilter.entries) {
            val chip = inflater.inflate(R.layout.item_chip, chips, false) as TextView
            chip.text = f.label
            chip.tag = f
            chip.setOnClickListener {
                selected = if (f in selected) selected - f else selected + f
                renderChips()
                callbacks.onSelectionChanged(selected)
            }
            chips.addView(chip)
        }
    }

    fun show(current: Set<PoiFilter>) {
        selected = current
        renderChips()
        root.visibility = View.VISIBLE
    }

    fun hide() {
        root.visibility = View.GONE
    }

    fun setResults(places: List<Place>, near: LatLon?) {
        adapter.places = places
        adapter.near = near
        adapter.notifyDataSetChanged()
        empty.visibility = if (selected.isNotEmpty() && places.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun renderChips() {
        for (i in 0 until chips.childCount) {
            val chip = chips.getChildAt(i)
            val on = chip.tag in selected
            chip.setBackgroundResource(if (on) R.drawable.card_button_primary else R.drawable.card_button)
        }
    }

    private inner class Adapter : BaseAdapter() {
        var places: List<Place> = emptyList()
        var near: LatLon? = null
        private val inflater = LayoutInflater.from(root.context)

        override fun getCount() = places.size
        override fun getItem(position: Int) = places[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: inflater.inflate(R.layout.item_place, parent, false)
            val p = places[position]
            v.findViewById<TextView>(R.id.place_name).text = p.name
            v.findViewById<TextView>(R.id.place_subtitle).text = p.subtitle
            v.findViewById<TextView>(R.id.place_distance).text = near?.let { Instructions.distance(it.distanceTo(p.position)) } ?: ""
            return v
        }
    }
}
