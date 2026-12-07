package pk.pakmap

import kotlin.math.roundToInt
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import org.oscim.android.MapView
import pk.pakmap.core.database.PakMapDatabase
import pk.pakmap.core.database.SavedPlace
import pk.pakmap.core.database.SavedPlacesDao
import pk.pakmap.core.database.TripDao
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.GpsSource
import pk.pakmap.core.location.LatLon
import pk.pakmap.core.location.SunTimes
import pk.pakmap.core.settings.DriveSettings
import pk.pakmap.core.settings.MapSource
import pk.pakmap.core.settings.MapViewMode
import pk.pakmap.core.settings.NightMode
import pk.pakmap.core.settings.SettingsStore
import pk.pakmap.core.storage.PakMapFiles
import pk.pakmap.feature.logbook.BackgroundTripStore
import pk.pakmap.feature.logbook.TripRecorder
import pk.pakmap.feature.map.MapController
import pk.pakmap.feature.map.MapController.BaseMap
import pk.pakmap.feature.map.ZoomLabel
import pk.pakmap.feature.map.online.OnlineMapClient
import pk.pakmap.feature.map.online.TileUrl
import pk.pakmap.nav.NoRoadNames
import java.io.File
import pk.pakmap.feature.map.MapController.MapStyle
import pk.pakmap.feature.map.MapController.ViewMode
import pk.pakmap.feature.map.alert.AlertAudio
import pk.pakmap.feature.map.road.OverspeedMonitor
import pk.pakmap.feature.map.road.RoadInfo
import pk.pakmap.feature.map.road.RoadLookup
import pk.pakmap.feature.map.road.RoadMatcher
import pk.pakmap.feature.map.road.RoadSnapper
import pk.pakmap.feature.navigation.NavigationSession
import pk.pakmap.feature.navigation.RouteEngine
import pk.pakmap.feature.navigation.Speaker
import pk.pakmap.feature.search.Place
import pk.pakmap.feature.search.PoiFilter
import pk.pakmap.feature.search.SearchRepository
import pk.pakmap.nav.BuiltInVoice
import pk.pakmap.nav.GuidanceVoice
import pk.pakmap.nav.MapRoadNames
import pk.pakmap.nav.NavigationUi
import pk.pakmap.nav.SpeedPolicy
import pk.pakmap.settings.PhoneApps
import pk.pakmap.settings.SettingsActivity
import pk.pakmap.ui.PlaceBadges
import pk.pakmap.ui.PlacesPanel
import pk.pakmap.ui.SearchPanel
import pk.pakmap.ui.SpeedGaugeView
import pk.pakmap.ui.TripMeterPanel

/**
 * The drive screen: map, GTA-style HUD, search, places and navigation.
 * This class only wires components together and applies [DriveSettings];
 * logic lives in the feature/core modules.
 */
class DriveActivity : Activity(), GpsSource.Listener {

    private lateinit var prefs: Prefs
    private lateinit var settingsStore: SettingsStore
    private var settings = DriveSettings()
    private lateinit var files: PakMapFiles
    private lateinit var gps: GpsSource
    private lateinit var mapController: MapController
    private lateinit var tripStore: BackgroundTripStore
    private lateinit var tripRecorder: TripRecorder
    private lateinit var alertAudio: AlertAudio
    private lateinit var speaker: Speaker
    private lateinit var builtInVoice: BuiltInVoice
    private lateinit var guidanceVoice: GuidanceVoice
    private lateinit var savedPlaces: SavedPlacesDao
    private lateinit var searchPanel: SearchPanel
    private lateinit var placesPanel: PlacesPanel
    private val overspeed = OverspeedMonitor()
    private var roadLookup: RoadLookup? = null
    /** The matched road's shape, for drawing the car on it. */
    private var roadShape: RoadMatcher.Match? = null
    private var search: SearchRepository? = null
    private var session: NavigationSession? = null
    private var navigation: NavigationUi? = null

    private lateinit var speedGauge: SpeedGaugeView
    private lateinit var tripMeter: TripMeterPanel
    private lateinit var roadView: TextView
    private lateinit var limitSign: View
    private lateinit var limitValue: TextView
    private lateinit var gpsStatus: TextView
    private lateinit var recStatus: TextView
    private lateinit var overspeedFrame: View
    private lateinit var recenterButton: View
    private lateinit var viewButton: TextView
    private val cockpitView by lazy { findViewById<ImageView>(R.id.cockpit) }
    private lateinit var themeButton: TextView
    private lateinit var messageView: TextView
    private lateinit var routeCard: View
    private lateinit var placeMenu: View
    private lateinit var placeTitle: TextView

    private val ui = Handler(Looper.getMainLooper())
    private var mapReady = false
    private var currentRoad: RoadInfo? = null
    private var currentLimit: Int? = null
    private var lastFix: Fix? = null
    private var lastFixElapsed = 0L
    private var lastRoadLookupElapsed = 0L
    private var gpsEnabled = true
    private var addingStop = false
    private var menuPlace: LatLon? = null
    private var menuPlaceName: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        settingsStore = SettingsStore(this)
        settings = settingsStore.load()
        MapController.configureRendering(settings.textSize.scale) // before the MapView is inflated
        setContentView(R.layout.activity_drive)
        bindViews()

        prefs = Prefs(this)
        files = PakMapFiles(this)
        gps = GpsSource(this).apply { seedHeading(prefs.lastHeading()) }
        alertAudio = AlertAudio(this)
        speaker = Speaker(this) { alertAudio.beep() }
        builtInVoice = BuiltInVoice(this, alertAudio)
        guidanceVoice = GuidanceVoice(speaker)
        val db = PakMapDatabase.get(this)
        tripStore = BackgroundTripStore(TripDao(db))
        tripRecorder = TripRecorder(tripStore)
        savedPlaces = SavedPlacesDao(db)
        mapController = MapController(findViewById<MapView>(R.id.map)).apply {
            attachRadar(findViewById(R.id.minimap_frame))
            // Always there; dimmed while already following (a tap then just resets the zoom).
            onFollowChanged = { following -> recenterButton.alpha = if (following) RECENTER_IDLE_ALPHA else 1f }
            onCockpitChanged = ::showCockpit
            onLongPress = ::showPlaceMenu
            onZoomChanged = ::showZoom
        }
        searchPanel = SearchPanel(findViewById(R.id.search_panel), searchCallbacks)
        placesPanel = PlacesPanel(findViewById(R.id.places_panel), placesCallbacks)

        bindButtons()
        if (hasAllPermissions()) openData() else requestPermissions(REQUIRED_PERMISSIONS, REQ_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode != REQ_PERMISSIONS) return
        if (!mapReady) openData()
        startGps()
    }

    override fun onResume() {
        super.onResume()
        applySettings(settingsStore.load()) // pick up changes made in Settings
        mapController.onResume()
        startGps()
        ui.post(statusTicker)
    }

    override fun onPause() {
        ui.removeCallbacks(statusTicker)
        gps.stop()
        tripRecorder.flush()
        tripMeter.save()
        lastFix?.let {
            prefs.saveLastPosition(it.lat, it.lon)
            prefs.saveLastHeading(it.headingDeg)
            gps.seedHeading(it.headingDeg) // a parked car still points the same way on resume
        }
        mapController.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        tripRecorder.close()
        tripStore.shutdown()
        session?.close()
        speaker.close()
        search?.close()
        roadLookup?.close()
        onlineClient?.close()
        alertAudio.close()
        mapController.onDestroy()
        super.onDestroy()
    }

    /**
     * Back key closes panels first. The app targets Android 6 head units and does not opt in to
     * predictive back (no enableOnBackInvokedCallback), so onBackPressed is always delivered.
     */
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Activity back handling on Android 6")
    override fun onBackPressed() {
        when {
            searchPanel.isShown -> { searchPanel.hide(); addingStop = false }
            placesPanel.isShown -> placesPanel.hide()
            navigation?.closePanels() == true -> Unit
            placeMenu.visibility == View.VISIBLE -> placeMenu.visibility = View.GONE
            routeCard.visibility == View.VISIBLE -> session?.stop()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // --- Settings --------------------------------------------------------------

    private fun applySettings(s: DriveSettings) {
        val textChanged = s.textSize != settings.textSize
        val sourceChanged = s.mapSource != settings.mapSource || s.onlineCacheMb != settings.onlineCacheMb
        settings = s
        overspeed.toleranceKmh = s.overspeedToleranceKmh
        overspeed.beepSlowMs = s.beepSlowSec * 1000L
        overspeed.beepMidMs = s.beepMidSec * 1000L
        overspeed.beepFastMs = s.beepFastSec * 1000L
        overspeed.voiceMs = s.voiceRepeatSec * 1000L
        mapController.autoRecenterMs = s.autoRecenterSec * 1000L
        mapController.recenterResetsZoom = s.recenterAutoZoom
        mapController.maxZoom = s.maxZoom
        alertAudio.duckOthersForVoice = s.duckMusicForVoice
        updateMiniMap()
        findViewById<View>(R.id.btn_phone).visibility = if (s.phoneAppPackage != null) View.VISIBLE else View.GONE
        guidanceVoice.enabled = s.voiceGuidance
        session?.let {
            it.autoReroute = s.autoReroute
            it.options = it.options.copy(avoidTolls = s.avoidTolls, avoidMotorways = s.avoidMotorways)
        }
        currentRoad?.let(::showRoad) // limits may have changed
        if (mapReady) {
            mapController.setViewMode(s.mapView.toCamera())
            mapController.setStyle(mapStyle())
            updateButtons()
        }
        if (textChanged || sourceChanged) recreate() // text scale and map source are fixed when the map is built
    }

    private fun mapStyle() = MapStyle(
        night = isNightNow(),
        buildings3d = settings.buildings3d,
        placeIds = PoiFilter.ids,
        highlighted = settings.highlightedPlaces,
    )

    private fun isNightNow(): Boolean = when (settings.nightMode) {
        NightMode.DAY -> false
        NightMode.NIGHT -> true
        NightMode.AUTO -> {
            val (lat, lon) = lastFix?.let { it.lat to it.lon } ?: prefs.lastPosition()
            SunTimes.isNight(lat, lon, System.currentTimeMillis())
        }
    }

    // --- GPS ---------------------------------------------------------------

    override fun onFix(fix: Fix) {
        lastFix = fix
        lastFixElapsed = SystemClock.elapsedRealtime()

        // Draw the car on the road it is on (head-unit GPS is often 10–40 m off).
        if (mapReady) mapController.onFix(if (settings.snapToRoad) shownPosition(fix) else fix)
        gpsStatus.text = getString(R.string.gps_ok, fix.accuracyM.toInt())

        val now = SystemClock.elapsedRealtime()
        if (now - lastRoadLookupElapsed >= ROAD_LOOKUP_INTERVAL_MS) {
            lastRoadLookupElapsed = now
            roadLookup?.lookup(fix) { match ->
                roadShape = match
                onRoad(match?.info)
            }
        }

        checkOverspeed(fix)
        tripMeter.onFix(fix)

        if (settings.recordTrips) {
            tripRecorder.onFix(fix, overspeed.isOverspeed)
            val trip = tripRecorder.status
            recStatus.visibility = if (trip.recording) View.VISIBLE else View.GONE
            if (trip.recording) recStatus.text = getString(R.string.rec_distance, trip.distanceM / 1000.0)
        } else {
            recStatus.visibility = View.GONE
        }

        navigation?.onFix(fix)

        // Keep the place badges around the car as it drives.
        val here = LatLon(fix.lat, fix.lon)
        if (settings.highlightedPlaces.isNotEmpty() && nearbyCenter.let { it == null || it.distanceTo(here) > NEARBY_REFRESH_M }) {
            refreshNearby(selectedPlaces())
        }
    }

    /**
     * Where to draw the car: on the active route while navigating (the route is the road we
     * mean to be on — it settles parallel/flyover ambiguity), else on the matched road; the raw
     * GPS point when off both.
     */
    private fun shownPosition(fix: Fix): Fix {
        val route = session?.takeIf { it.isGuiding }?.route
        if (route != null) {
            val onRoute = RoadSnapper.snapTo(fix, route.lats, route.lons, ROUTE_SNAP_M)
            if (onRoute !== fix) return onRoute
        }
        return RoadSnapper.snap(fix, roadShape)
    }

    /**
     * "Speed limit X. Slow down!": PakMap's recorded voice (works on head units without a
     * text-to-speech engine, and sounds the same everywhere) unless turned off or there is no
     * clip for X; then the unit's own text-to-speech, which beeps if the unit has none.
     */
    private fun sayOverspeed(limit: Int) {
        if (speaker.isMuted) return
        if (settings.builtInVoice && builtInVoice.speedWarning(limit)) return
        speaker.say(getString(R.string.slow_down, limit))
    }

    private fun checkOverspeed(fix: Fix) {
        val limit = if (settings.overspeedAlert) currentLimit else null
        val alert = overspeed.update(fix.speedKmh, limit, fix.timeMs)
        val speak = alert.voice && settings.overspeedVoice && limit != null
        if (speak) sayOverspeed(limit!!)
        // With the voice off, its turn becomes a beep so the rhythm still escalates.
        if (settings.overspeedBeep && (alert.beep || (alert.voice && !speak))) alertAudio.beep()
        overspeedFrame.visibility = if (overspeed.isOverspeed) View.VISIBLE else View.GONE
        speedGauge.setSpeed(fix.speedKmh.roundToInt(), overspeed.isOverspeed)
    }

    override fun onGpsAvailability(enabled: Boolean) {
        gpsEnabled = enabled
        refreshGpsStatus()
    }

    private fun startGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            gpsStatus.setText(R.string.permission_needed)
            return
        }
        try {
            gps.start(this)
        } catch (e: SecurityException) {
            gpsStatus.setText(R.string.permission_needed)
        }
    }

    private val statusTicker = object : Runnable {
        override fun run() {
            refreshGpsStatus()
            if (mapReady && settings.nightMode == NightMode.AUTO) mapController.setStyle(mapStyle()) // sunset/sunrise
            ui.postDelayed(this, STATUS_TICK_MS)
        }
    }

    private fun refreshGpsStatus() {
        val age = SystemClock.elapsedRealtime() - lastFixElapsed
        when {
            !gpsEnabled -> gpsStatus.setText(R.string.gps_off)
            lastFix == null -> gpsStatus.setText(R.string.gps_searching)
            age > GPS_LOST_MS -> {
                gpsStatus.setText(R.string.gps_lost)
                speedGauge.setSpeed(null, false)
            }
        }
    }

    private fun position(): LatLon? = lastFix?.let { LatLon(it.lat, it.lon) }

    private fun positionOrLast(): LatLon = position() ?: prefs.lastPosition().let { LatLon(it.first, it.second) }

    // --- Offline data --------------------------------------------------------

    /**
     * Opens the map from the source chosen in Settings: the offline map, or the online map
     * (always, or in Auto only when no offline map is installed). Search, routing and the
     * offline 3D buildings work with either when their files are installed.
     */
    private fun openData() {
        if (mapOpening || mapReady) return
        val mapFile = files.findMap()
        val online = when (settings.mapSource) {
            MapSource.OFFLINE -> false
            MapSource.ONLINE -> true
            MapSource.AUTO -> mapFile == null
        }
        when {
            online -> openOnline(mapFile)
            mapFile != null -> openMap(BaseMap.Offline(mapFile), mapFile)
            else -> showMessage(getString(R.string.map_missing_title) + "\n\n" + getString(R.string.map_missing_body))
        }
    }

    /** True while the online tile address is being fetched (the map opens when it arrives). */
    private var mapOpening = false
    private var onlineClient: OnlineMapClient? = null

    /**
     * The online map. The tile address from the last run opens it at once (tiles seen before
     * load from the cache even without internet) while the newest address is fetched; with
     * no stored address the map waits for it. No internet: the offline map if installed.
     */
    private fun openOnline(mapFile: File?) {
        val client = onlineClient ?: OnlineMapClient(
            File(cacheDir, ONLINE_CACHE_DIR), settings.onlineCacheMb * BYTES_PER_MB, userAgent(),
        ).also { onlineClient = it }
        val stored = TileUrl.parse(prefs.onlineTileUrl())
        if (stored != null) openMap(BaseMap.Online(stored, client), mapFile)
        else {
            mapOpening = true
            showMessage(getString(R.string.online_connecting))
        }
        Thread({
            val fresh = client.fetchTileUrl()
            if (fresh != null) prefs.saveOnlineTileUrl(fresh.template)
            ui.post { onTileUrl(fresh, stored, client, mapFile) }
        }, "pakmap-online").start()
    }

    private fun onTileUrl(fresh: TileUrl?, stored: TileUrl?, client: OnlineMapClient, mapFile: File?) {
        mapOpening = false
        if (isFinishing) return
        when {
            mapReady -> if (fresh != null && fresh != stored) mapController.updateOnlineTiles(fresh) // newer map data
            fresh != null -> openMap(BaseMap.Online(fresh, client), mapFile)
            mapFile != null -> {
                openMap(BaseMap.Offline(mapFile), mapFile)
                showMessageBriefly(getString(R.string.online_failed_using_offline))
            }
            else -> showMessage(getString(R.string.online_failed_title) + "\n\n" + getString(R.string.online_failed_body))
        }
    }

    private fun userAgent(): String {
        @Suppress("DEPRECATION")
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        return "PakMap/$version (Android ${android.os.Build.VERSION.RELEASE})"
    }

    /** Builds the map from [base]; [mapFile] (offline map, if installed) feeds road info and the radar. */
    private fun openMap(base: BaseMap, mapFile: File?) {
        val (lat, lon) = prefs.lastPosition()
        val mode = settings.mapView.toCamera()
        if (!mapController.open(base, lat, lon, mapStyle(), mode, overlays = files.findOverlayMaps(), radarMap = mapFile)) {
            showMessage(getString(R.string.map_open_failed))
            return
        }
        val lookup = mapFile?.let(::RoadLookup).also { roadLookup = it }
        radarAvailable = mapFile != null
        updateMiniMap()
        search = files.findSearchDb()?.let(::SearchRepository)
        mapController.onPlaceMarkerTapped = { place ->
            // While navigating, a tapped place becomes a stop on the way (same as the list).
            if (session?.isGuiding == true) addingStop = true
            goTo(place.name, place.position)
        }
        refreshNearby(selectedPlaces())
        files.findRoutingDir()?.let { dir ->
            val names = lookup?.let(::MapRoadNames) ?: NoRoadNames
            val s = NavigationSession(RouteEngine(this, dir), guidanceVoice, names).also { session = it }
            s.autoReroute = settings.autoReroute
            s.options = s.options.copy(avoidTolls = settings.avoidTolls, avoidMotorways = settings.avoidMotorways)
            navigation = NavigationUi(this, s, mapController, ::position,
                onAddStopRequested = {
                    addingStop = true
                    openSearch(getString(R.string.add_stop_hint))
                },
            )
        }
        mapReady = true
        messageView.visibility = View.GONE
        updateButtons()
    }

    /**
     * The radar reads roads from the offline map file, so it is shown only when the setting is
     * on and an offline map is installed (online-only: no radar).
     */
    private var radarAvailable = true

    private val hideZoom = Runnable { findViewById<View>(R.id.zoom_badge).visibility = View.GONE }

    /** "2×  zoom 18.0" beside the zoom buttons while zooming; "1× AUTO" at the automatic zoom. */
    private fun showZoom(z: MapController.ZoomState) {
        val badge = findViewById<TextView>(R.id.zoom_badge)
        val factor = if (z.isAuto) "1× " + getString(R.string.zoom_auto) else ZoomLabel.factor(z.factor)
        badge.text = factor + "\n" + getString(R.string.zoom_level, z.level)
        badge.visibility = View.VISIBLE
        ui.removeCallbacks(hideZoom)
        ui.postDelayed(hideZoom, ZOOM_BADGE_MS)
        // The ◎ button keeps showing the zoom ("2×") until it is back at the automatic zoom.
        (recenterButton as TextView).apply {
            if (z.isAuto || ZoomLabel.isOne(z.factor)) {
                setText(R.string.btn_recenter)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, RECENTER_ICON_SP)
            } else {
                text = ZoomLabel.factor(z.factor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, RECENTER_ZOOM_SP)
            }
        }
    }

    private fun updateMiniMap() {
        val show = settings.showMiniMap && radarAvailable
        mapController.radarEnabled = show
        findViewById<View>(R.id.minimap_frame).visibility = if (show) View.VISIBLE else View.GONE
        // Speedometer sits right of the radar, or in the corner when the radar is off.
        val box = findViewById<View>(R.id.speed_box)
        (box.layoutParams as android.widget.FrameLayout.LayoutParams).let { lp ->
            lp.marginStart = ((if (show) SPEED_BESIDE_RADAR_DP else SPEED_CORNER_DP) * resources.displayMetrics.density).toInt()
            box.layoutParams = lp
        }
    }

    private fun onRoad(road: RoadInfo?) {
        if (isFinishing) return
        currentRoad = road
        if (road == null) {
            currentLimit = null
            roadView.visibility = View.GONE
            limitSign.visibility = View.GONE
            return
        }
        showRoad(road)
    }

    private fun showRoad(road: RoadInfo) {
        val limit = SpeedPolicy.limitFor(road, settings)
        currentLimit = limit
        roadView.text = road.displayName
        roadView.visibility = if (routeCard.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        limitSign.visibility = View.VISIBLE
        limitValue.text = limit.toString()
    }

    // --- Search, places, saved places -------------------------------------------

    private val searchCallbacks = object : SearchPanel.Callbacks {
        override fun onQuery(text: String) {
            val repo = search ?: return searchPanel.showUnavailable()
            val near = positionOrLast()
            repo.search(text, near) { results -> searchPanel.setResults(results, near) }
        }

        override fun onPlaceChosen(place: Place) {
            searchPanel.hide()
            goTo(place.name, place.position)
        }

        override fun onHome() = goToSaved(SavedPlace.Kind.HOME, getString(R.string.home))
        override fun onWork() = goToSaved(SavedPlace.Kind.WORK, getString(R.string.work))
        override fun onClosed() {
            addingStop = false
        }
    }

    private val placesCallbacks = object : PlacesPanel.Callbacks {
        override fun onSelectionChanged(selected: Set<PoiFilter>) {
            settings = settingsStore.update { it.copy(highlightedPlaces = selected.map { f -> f.id }.toSet()) }
            mapController.setStyle(mapStyle())
            refreshNearby(selected, frame = true)
        }

        override fun onPlaceChosen(place: Place) {
            placesPanel.hide()
            // While navigating, a place picked from the list becomes a stop on the way.
            if (session?.isGuiding == true) addingStop = true
            goTo(place.name, place.position)
        }
    }

    private fun openPlaces() {
        searchPanel.hide()
        placeMenu.visibility = View.GONE
        val selected = selectedPlaces()
        placesPanel.show(selected)
        refreshNearby(selected)
    }

    private fun selectedPlaces(): Set<PoiFilter> = settings.highlightedPlaces.mapNotNull(PoiFilter::byId).toSet()

    /** Nearest places of the selected types: listed in the Places panel and marked on the map. */
    private fun refreshNearby(selected: Set<PoiFilter>, frame: Boolean = false) {
        val near = positionOrLast()
        val repo = search
        if (repo == null || selected.isEmpty()) {
            nearbyCenter = null
            placesPanel.setResults(emptyList(), near)
            mapController.showPlaceMarkers(emptyList())
            return
        }
        nearbyCenter = near
        repo.nearby(selected, near) { results ->
            placesPanel.setResults(results, near)
            mapController.showPlaceMarkers(results.mapNotNull(PlaceBadges::marker))
            // A type was just picked: zoom out to show the car and the nearest few at once.
            if (frame) mapController.showOverview(listOf(near) + results.take(OVERVIEW_PLACES).map { it.position })
        }
    }

    /** Where the place badges were last searched around (null: none shown). */
    private var nearbyCenter: LatLon? = null

    private fun openSearch(hint: String? = null) {
        placeMenu.visibility = View.GONE
        placesPanel.hide()
        searchPanel.reset()
        searchPanel.hint = hint
        searchPanel.show()
        if (search == null) searchPanel.showUnavailable()
    }

    private fun goTo(name: String, position: LatLon) {
        val nav = navigation ?: return showMessageBriefly(getString(R.string.routing_unavailable))
        if (addingStop) nav.addStop(name, position) else nav.navigateTo(name, position)
        addingStop = false
    }

    private fun goToSaved(kind: SavedPlace.Kind, label: String) {
        val saved = savedPlaces.get(kind)
        if (saved == null) {
            Toast.makeText(this, getString(R.string.saved_not_set, label), Toast.LENGTH_LONG).show()
            return
        }
        searchPanel.hide()
        goTo(label, LatLon(saved.lat, saved.lon))
    }

    private fun showPlaceMenu(at: LatLon) {
        if (searchPanel.isShown || placesPanel.isShown) return
        menuPlace = at
        menuPlaceName = null
        placeTitle.text = String.format(java.util.Locale.US, "%s  (%.5f, %.5f)", getString(R.string.selected_place), at.lat, at.lon)
        placeMenu.visibility = View.VISIBLE
        // Name it after the nearest road, e.g. "Warsak Road".
        roadLookup?.lookupBatch(listOf(Fix(at.lat, at.lon, 0L, 5f, 0f, null))) { roads ->
            val name = roads.firstOrNull()?.displayName ?: return@lookupBatch
            if (menuPlace == at) {
                menuPlaceName = name
                placeTitle.text = name
            }
        }
    }

    private fun menuName() = menuPlaceName ?: getString(R.string.selected_place)

    // --- UI helpers ----------------------------------------------------------

    private fun bindViews() {
        speedGauge = findViewById(R.id.speed_gauge)
        tripMeter = TripMeterPanel(findViewById(R.id.trip_meter), speedGauge)
        roadView = findViewById(R.id.road_name)
        limitSign = findViewById(R.id.limit_sign)
        limitValue = findViewById(R.id.limit_value)
        gpsStatus = findViewById(R.id.gps_status)
        recStatus = findViewById(R.id.rec_status)
        overspeedFrame = findViewById(R.id.overspeed_frame)
        recenterButton = findViewById(R.id.btn_recenter)
        viewButton = findViewById(R.id.btn_view)
        themeButton = findViewById(R.id.btn_theme)
        messageView = findViewById(R.id.message)
        routeCard = findViewById(R.id.route_card)
        placeMenu = findViewById(R.id.place_menu)
        placeTitle = findViewById(R.id.place_title)
    }

    private fun bindButtons() {
        findViewById<View>(R.id.btn_zoom_in).setOnClickListener { mapController.zoomIn() }
        findViewById<View>(R.id.btn_zoom_out).setOnClickListener { mapController.zoomOut() }
        findViewById<View>(R.id.btn_search).setOnClickListener { openSearch() }
        findViewById<View>(R.id.btn_places).setOnClickListener { openPlaces() }
        findViewById<View>(R.id.btn_phone).setOnClickListener {
            val pkg = settings.phoneAppPackage
            if (pkg == null || !PhoneApps.launch(this, pkg)) {
                Toast.makeText(this, R.string.phone_app_missing, Toast.LENGTH_LONG).show()
            }
        }
        findViewById<View>(R.id.btn_settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        recenterButton.setOnClickListener { mapController.recenter() }
        viewButton.setOnClickListener {
            val mode = mapController.toggleViewMode()
            settings = settingsStore.update { it.copy(mapView = mode.toSetting()) }
            updateButtons()
        }
        themeButton.setOnClickListener {
            // Quick toggle = explicit day/night (overrides Auto until changed in Settings).
            val night = !mapController.isNight
            settings = settingsStore.update { it.copy(nightMode = if (night) NightMode.NIGHT else NightMode.DAY) }
            mapController.setStyle(mapStyle())
            updateButtons()
        }
        gpsStatus.setOnLongClickListener { showAbout(); true }

        findViewById<View>(R.id.btn_place_go).setOnClickListener {
            placeMenu.visibility = View.GONE
            menuPlace?.let { goTo(menuName(), it) }
        }
        findViewById<View>(R.id.btn_place_stop).setOnClickListener {
            placeMenu.visibility = View.GONE
            menuPlace?.let { addingStop = true; goTo(menuName(), it) }
        }
        findViewById<View>(R.id.btn_place_home).setOnClickListener { savePlace(SavedPlace.Kind.HOME, R.string.home) }
        findViewById<View>(R.id.btn_place_work).setOnClickListener { savePlace(SavedPlace.Kind.WORK, R.string.work) }
        findViewById<View>(R.id.btn_place_close).setOnClickListener { placeMenu.visibility = View.GONE }
    }

    private fun savePlace(kind: SavedPlace.Kind, label: Int) {
        val at = menuPlace ?: return
        savedPlaces.save(kind, getString(label), at.lat, at.lon)
        placeMenu.visibility = View.GONE
        Toast.makeText(this, getString(R.string.saved_as, getString(label)), Toast.LENGTH_SHORT).show()
    }

    /** Buttons show the mode you switch *to*. */
    /**
     * Dashboard over the map in the driver's-seat view. The 1024x600-class bitmap (~2.4 MB) is
     * only loaded while shown, so the other views cost no memory on 1 GB head units.
     */
    private fun showCockpit(show: Boolean) {
        if (show) {
            cockpitView.setImageResource(R.drawable.cockpit)
            cockpitView.visibility = View.VISIBLE
        } else {
            cockpitView.visibility = View.GONE
            cockpitView.setImageDrawable(null)
        }
    }

    private fun MapViewMode.toCamera() = when (this) {
        MapViewMode.CHASE_3D -> ViewMode.TPP
        MapViewMode.COCKPIT -> ViewMode.COCKPIT
        MapViewMode.FLAT_2D -> ViewMode.TOP_2D
    }

    private fun ViewMode.toSetting() = when (this) {
        ViewMode.TPP -> MapViewMode.CHASE_3D
        ViewMode.COCKPIT -> MapViewMode.COCKPIT
        ViewMode.TOP_2D -> MapViewMode.FLAT_2D
    }

    private fun updateButtons() {
        // The button names the view it switches TO (3D → cockpit → 2D → 3D).
        viewButton.setText(
            when (mapController.viewMode) {
                ViewMode.TPP -> R.string.btn_cockpit
                ViewMode.COCKPIT -> R.string.btn_2d
                ViewMode.TOP_2D -> R.string.btn_3d
            },
        )
        themeButton.setText(if (mapController.isNight) R.string.btn_day else R.string.btn_night)
    }

    /** Credits required by the map data and 3D car model licenses. */
    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.about_title) + " " + BuildConfig.VERSION_NAME)
            .setMessage(R.string.about_body)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showMessage(text: String) {
        messageView.text = text
        messageView.visibility = View.VISIBLE
    }

    private fun showMessageBriefly(text: String) {
        showMessage(text)
        ui.postDelayed({ messageView.visibility = View.GONE }, MESSAGE_MS)
    }

    private fun hasAllPermissions() = REQUIRED_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private companion object {
        /** Online map tile cache folder (inside the app's cache directory). */
        private const val ONLINE_CACHE_DIR = "online-tiles"
        private const val BYTES_PER_MB = 1024L * 1024L
        /** How long the zoom readout stays after the last zoom change. */
        private const val ZOOM_BADGE_MS = 2_000L
        /** ◎ button text sizes: the icon, or the zoom factor ("1.41×" must fit the round button). */
        private const val RECENTER_ICON_SP = 20f
        private const val RECENTER_ZOOM_SP = 13f
        /** Places framed with the car when a place type is picked. */
        private const val OVERVIEW_PLACES = 5

        const val REQ_PERMISSIONS = 1
        const val ROAD_LOOKUP_INTERVAL_MS = 1500L
        const val RECENTER_IDLE_ALPHA = 0.55f
        const val SPEED_BESIDE_RADAR_DP = 178
        const val SPEED_CORNER_DP = 10
        /** Max distance to pull the car onto the route while navigating (beyond: off route). */
        const val ROUTE_SNAP_M = 30.0
        /** Re-search place badges after driving this far. */
        const val NEARBY_REFRESH_M = 1000.0
        const val STATUS_TICK_MS = 2000L
        const val GPS_LOST_MS = 5000L
        const val MESSAGE_MS = 6000L

        val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.READ_EXTERNAL_STORAGE,
            // Same "Storage" permission group on Android 6 (one prompt): lets reports and camera
            // scans be saved where the file manager can see them (PakMap folder).
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        )
    }
}
