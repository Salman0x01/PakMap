package pk.pakmap.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.ListView
import android.widget.TextView
import pk.pakmap.R
import pk.pakmap.feature.navigation.NavigationSession

/**
 * Left-side trip panel: the stops of the current trip (each removable), plus
 * "+ Stop", "Re-route" and "Overview" buttons and the avoid-tolls option.
 */
class TripPanel(private val root: View, private val callbacks: Callbacks) {

    interface Callbacks {
        fun onRemoveStop(index: Int)
        fun onAddStop()
        fun onReroute()
        fun onOverview()
        fun onAvoidTolls(avoid: Boolean)
    }

    private val summary: TextView = root.findViewById(R.id.trip_summary)
    private val list: ListView = root.findViewById(R.id.trip_stops)
    private val avoidTolls: CheckBox = root.findViewById(R.id.trip_avoid_tolls)
    private val adapter = StopAdapter()
    private var updating = false

    val isShown: Boolean get() = root.visibility == View.VISIBLE

    init {
        list.adapter = adapter
        root.findViewById<View>(R.id.btn_close_trip).setOnClickListener { hide() }
        root.findViewById<View>(R.id.btn_trip_add_stop).setOnClickListener { hide(); callbacks.onAddStop() }
        root.findViewById<View>(R.id.btn_trip_reroute).setOnClickListener { hide(); callbacks.onReroute() }
        root.findViewById<View>(R.id.btn_trip_overview).setOnClickListener { hide(); callbacks.onOverview() }
        avoidTolls.setOnCheckedChangeListener { _, checked -> if (!updating) callbacks.onAvoidTolls(checked) }
    }

    fun show() {
        root.visibility = View.VISIBLE
    }

    fun hide() {
        root.visibility = View.GONE
    }

    fun update(stops: List<NavigationSession.Stop>, summaryText: CharSequence, avoid: Boolean) {
        adapter.stops = stops
        adapter.notifyDataSetChanged()
        summary.text = summaryText
        updating = true
        avoidTolls.isChecked = avoid
        updating = false
    }

    private inner class StopAdapter : BaseAdapter() {
        var stops: List<NavigationSession.Stop> = emptyList()
        private val inflater = LayoutInflater.from(root.context)

        override fun getCount() = stops.size
        override fun getItem(position: Int) = stops[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: inflater.inflate(R.layout.item_stop, parent, false)
            val isDestination = position == stops.lastIndex
            v.findViewById<TextView>(R.id.stop_marker).text = if (isDestination) "★" else (position + 1).toString()
            v.findViewById<TextView>(R.id.stop_name).text = stops[position].name
            v.findViewById<View>(R.id.stop_remove).setOnClickListener { callbacks.onRemoveStop(position) }
            return v
        }
    }
}
