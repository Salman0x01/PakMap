package pk.pakmap.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import pk.pakmap.R
import pk.pakmap.core.location.LatLon
import pk.pakmap.feature.navigation.Instructions
import pk.pakmap.feature.search.Place

/**
 * Left-side search panel: text field, Home/Work shortcuts and a result list.
 * Pure view logic; searching itself is done by the caller through [Callbacks.onQuery].
 */
class SearchPanel(private val root: View, private val callbacks: Callbacks) {

    interface Callbacks {
        fun onQuery(text: String)
        fun onPlaceChosen(place: Place)
        fun onHome()
        fun onWork()
        fun onClosed()
    }

    private val input: EditText = root.findViewById(R.id.search_input)
    private val list: ListView = root.findViewById(R.id.search_results)
    private val empty: TextView = root.findViewById(R.id.search_empty)
    private val adapter = PlaceAdapter(root.context)
    private val imm = root.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    /** Shown in the header ("Add a stop") or null for a normal search. */
    var hint: CharSequence? = null
        set(value) {
            field = value
            input.hint = value ?: root.context.getString(R.string.search_hint)
        }

    val isShown: Boolean get() = root.visibility == View.VISIBLE

    init {
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> callbacks.onPlaceChosen(adapter.getItem(position)) }
        root.findViewById<View>(R.id.btn_close_search).setOnClickListener { hide(); callbacks.onClosed() }
        root.findViewById<View>(R.id.btn_go_home).setOnClickListener { callbacks.onHome() }
        root.findViewById<View>(R.id.btn_go_work).setOnClickListener { callbacks.onWork() }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                val text = s.toString()
                if (text.isBlank()) setResults(emptyList(), null) else callbacks.onQuery(text)
            }
        })
        input.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                callbacks.onQuery(v.text.toString())
                imm.hideSoftInputFromWindow(v.windowToken, 0)
                true
            } else {
                false
            }
        }
    }

    fun show() {
        root.visibility = View.VISIBLE
        input.requestFocus()
        imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hide() {
        imm.hideSoftInputFromWindow(input.windowToken, 0)
        root.visibility = View.GONE
        hint = null
    }

    /** Clears the text so the next search starts fresh. */
    fun reset() {
        input.setText("")
        setResults(emptyList(), null)
    }

    fun setResults(places: List<Place>, near: LatLon?) {
        adapter.update(places, near)
        val typed = input.text.isNotBlank()
        empty.visibility = if (typed && places.isEmpty()) View.VISIBLE else View.GONE
        empty.setText(R.string.search_no_results)
        list.setSelection(0)
    }

    /** Shown instead of results when the search database is missing. */
    fun showUnavailable() {
        empty.visibility = View.VISIBLE
        empty.setText(R.string.search_unavailable)
    }

    private class PlaceAdapter(context: Context) : BaseAdapter() {
        private val inflater = LayoutInflater.from(context)
        private var places: List<Place> = emptyList()
        private var near: LatLon? = null

        fun update(list: List<Place>, near: LatLon?) {
            places = list
            this.near = near
            notifyDataSetChanged()
        }

        override fun getCount() = places.size
        override fun getItem(position: Int) = places[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: inflater.inflate(R.layout.item_place, parent, false)
            val p = places[position]
            v.findViewById<TextView>(R.id.place_name).text = p.name
            v.findViewById<TextView>(R.id.place_subtitle).text = p.subtitle
            v.findViewById<TextView>(R.id.place_distance).text =
                near?.let { Instructions.distance(it.distanceTo(p.position)) } ?: ""
            return v
        }
    }
}
