package pk.pakmap.feature.map

import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import org.oscim.android.MapView
import org.oscim.android.canvas.AndroidBitmap
import org.oscim.core.BoundingBox
import org.oscim.core.GeoPoint
import org.oscim.core.MapPosition
import org.oscim.core.Point
import org.oscim.layers.LocationTextureLayer
import org.oscim.layers.tile.buildings.BuildingLayer
import org.oscim.layers.tile.vector.labeling.LabelLayer
import org.oscim.map.Map
import org.oscim.renderer.LocationCallback
import android.util.Log
import org.oscim.android.theme.AssetsRenderTheme
import org.oscim.theme.IRenderTheme
import org.oscim.theme.ThemeLoader
import org.oscim.theme.internal.VtmThemes
import org.oscim.backend.CanvasAdapter
import org.oscim.utils.Parameters
import org.oscim.layers.tile.vector.VectorTileLayer
import org.oscim.tiling.TileSource
import org.oscim.tiling.source.OkHttpEngine
import org.oscim.tiling.source.mapfile.MapFileTileSource
import org.oscim.tiling.source.mvt.OpenMapTilesMvtTileSource
import pk.pakmap.feature.map.online.OnlineMapClient
import pk.pakmap.feature.map.online.TileUrl
import org.oscim.tiling.source.mapfile.MultiMapFileTileSource
import pk.pakmap.core.location.Fix
import pk.pakmap.core.location.Geo
import pk.pakmap.core.location.LatLon
import pk.pakmap.feature.map.motion.MotionSmoother
import pk.pakmap.feature.map.radar.RadarSource
import pk.pakmap.feature.map.radar.RadarView
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Owns the offline map view: layers, theme, the player's car and the camera.
 *
 * Camera:
 * - **TPP (default)** — GTA-style third-person view: tilted low behind the car, heading-up.
 * - **Cockpit** — from the driver's seat: the camera tilted as far as the engine allows, close
 *   to the road, with the car hidden (the app draws the dashboard over the map).
 * - **2D** — flat top-down map, heading-up.
 * - Movement is rendered by a 30 fps frame loop that glides between GPS readings
 *   ([MotionSmoother]); zoom/tilt changes ease in instead of jumping.
 * - Dragging the map pauses following; [recenter] resumes it.
 */
class MapController(private val mapView: MapView) {

    private var radar: RadarView? = null
    private var radarSource: RadarSource? = null

    /** GTA-style radar (call before [open]). Drawn by hand: VTM allows only one map view. */
    fun attachRadar(view: RadarView) {
        radar = view
    }

    /** Shows/hides the radar (setting); off also stops its road reading. */
    var radarEnabled = true

    private fun updateRadar(lat: Double, lon: Double, headingDeg: Float, speedKmh: Float) {
        val view = radar ?: return
        if (!radarEnabled) return
        view.setPose(lat, lon, headingDeg, speedKmh)
        radarSource?.update(lat, lon) { roads -> view.setRoads(roads) }
    }

    /** Camera modes, in the order the view button cycles through them. */
    enum class ViewMode { TPP, COCKPIT, TOP_2D }

    /** Notified when the cockpit dashboard should be shown/hidden (cockpit mode while following). */
    var onCockpitChanged: ((Boolean) -> Unit)? = null

    /** True while the driver's-seat view is active: following the car in [ViewMode.COCKPIT]. */
    val showsCockpit: Boolean get() = viewMode == ViewMode.COCKPIT && isFollowing
    private var cockpitShown = false

    /** Notified when follow mode turns on/off (e.g. to show a "recenter" button). */
    var onFollowChanged: ((Boolean) -> Unit)? = null

    /** Long-press on the map: the pressed position (e.g. "navigate here"). */
    var onLongPress: ((LatLon) -> Unit)? = null

    var isFollowing = true
        private set
    var viewMode = ViewMode.TPP
        private set
    var isNight = false
        private set

    private val map: Map get() = mapView.map()
    private lateinit var routeOverlay: RouteOverlay
    private lateinit var placeMarkers: PlaceMarkers

    /** Called when the driver taps a place badge from [showPlaceMarkers]. */
    var onPlaceMarkerTapped: ((PlaceMarker) -> Unit)? = null
    private lateinit var carLayer: LocationTextureLayer
    private lateinit var cars: CarSprites

    private val smoother = MotionSmoother()
    private var lastFix: Fix? = null
    private var shownHeading = 0f
    private var zoomOffset = 0.0
    private var shownSpeedKmh = 0f

    // Eased camera values
    private var camZoom = SpeedZoom.zoomFor(0f)
    private var camTilt = TPP_TILT
    private var camCenterY = TPP_CENTER_Y

    private val position = MapPosition()
    private val choreographer = Choreographer.getInstance()
    private var loopScheduled = false
    private var resumed = false
    private var lastFrameMs = 0L

    /** Where the base map comes from. */
    sealed interface BaseMap {
        /** A Mapsforge `.map` file on the stick / SD card / internal storage. */
        data class Offline(val file: File) : BaseMap

        /** Online vector tiles (OpenMapTiles schema) downloaded by [client] (which owns the tile cache). */
        data class Online(val tiles: TileUrl, val client: OnlineMapClient) : BaseMap
    }

    /** True when the base map is the online one. */
    var isOnline = false
        private set

    /** Online mode: the offline building overlay drawn on top of the online base map. */
    private var overlayLayer: VectorTileLayer? = null
    private var baseBuildings: BuildingLayer? = null
    private var baseLayer: VectorTileLayer? = null
    private var onlineClient: OnlineMapClient? = null

    /** Online: switches to newer map data (a new tile address) without rebuilding the map. */
    fun updateOnlineTiles(tiles: TileUrl) {
        val layer = baseLayer ?: return
        val client = onlineClient ?: return
        layer.setTileSource(onlineSource(BaseMap.Online(tiles, client)))
        map.clearMap()
    }

    /**
     * Opens [base] (plus optional [overlays], e.g. the building-footprint map) and builds the
     * layer stack. Returns false if an offline base map is unreadable; a broken overlay is
     * skipped. [radarMap] feeds the radar (it reads `.map` files only; null = no radar roads).
     */
    fun open(
        base: BaseMap,
        startLat: Double,
        startLon: Double,
        mapStyle: MapStyle,
        mode: ViewMode,
        overlays: List<File> = emptyList(),
        radarMap: File? = (base as? BaseMap.Offline)?.file,
    ): Boolean {
        val usable = overlays.mapNotNull { f ->
            mapFileSource(f).also { if (it == null) Log.w("PakMap", "Overlay map ${f.name} unreadable; skipped") }
        }
        isOnline = base is BaseMap.Online
        val source: TileSource = when (base) {
            is BaseMap.Offline -> {
                val baseSource = mapFileSource(base.file) ?: return false
                if (usable.isEmpty()) baseSource else multiSource(usable, baseSource)
            }
            is BaseMap.Online -> onlineSource(base).also { onlineClient = base.client }
        }
        if (radar != null && radarMap != null) radarSource = RadarSource(radarMap) // its own reader thread

        // Zoom past the engine's default 20 so the cockpit camera can sit at street level.
        map.viewport().setMaxZoomLevel(maxZoom)
        val baseLayer = map.setBaseMap(source).also { this.baseLayer = it }
        // 3D buildings from zoom 15 (VTM default is 17 — too late for a driving view).
        baseBuildings = buildingLayer(baseLayer).also { map.layers().add(it) }
        if (isOnline && usable.isNotEmpty()) {
            // Online data has few buildings in Pakistan: draw the offline footprints on top.
            val layer = VectorTileLayer(map, multiSource(usable, base = null))
            map.layers().add(layer)
            map.layers().add(buildingLayer(layer))
            overlayLayer = layer
        }
        map.layers().add(LabelLayer(map, baseLayer))
        routeOverlay = RouteOverlay(map, mapView.resources.displayMetrics.density).also { it.addTo(map.layers()) }
        placeMarkers = PlaceMarkers(map, mapView.resources.displayMetrics.density).also {
            it.onTap = { place -> onPlaceMarkerTapped?.invoke(place) }
            map.layers().add(it.layer)
        }

        cars = CarSprites(mapView.resources)
        carLayer = LocationTextureLayer(map).apply {
            locationRenderer.setCallback(object : LocationCallback {
                override fun hasRotation() = true
                override fun getRotation() = carScreenRotation()
            })
            locationRenderer.setBitmapMarker(cars.get(CarSprites.View.TOP, cars.sizeForScale(CarSprites.View.TOP, 1.0)))
            isEnabled = false
        }
        map.layers().add(carLayer)

        map.viewport().setMaxTilt(MAX_TILT)
        setStyle(mapStyle)
        viewMode = mode
        snapCameraToMode()
        updateCarVisibility()
        updateCarSprite()
        map.setMapPosition(startLat, startLon, 2.0.pow(camZoom))

        watchUserGestures()
        return true
    }

    private fun buildingLayer(layer: VectorTileLayer) =
        BuildingLayer(map, layer, BUILDINGS_MIN_ZOOM, MAX_ZOOM, false, false)

    /** [base] (if any) plus [overlays]; overlays only carry street-level detail, never read at overview zooms. */
    private fun multiSource(overlays: List<MapFileTileSource>, base: MapFileTileSource?) = MultiMapFileTileSource().apply {
        base?.let { add(it) }
        overlays.forEach { add(it, OVERLAY_MIN_ZOOM, MAX_ZOOM) }
        setPreferredLanguage("en")
    }

    /** OpenMapTiles vector tiles; English names where mapped (Pakistan's are often Urdu-only). */
    private fun onlineSource(base: BaseMap.Online): TileSource =
        OpenMapTilesMvtTileSource.builder()
            .url(base.tiles.base)
            .tilePath(base.tiles.path)
            .locale("en")
            .zoomMin(0)
            .zoomMax(MAX_ZOOM)
            .httpFactory(OkHttpEngine.OkHttpFactory(base.client.http.newBuilder()))
            .build()

    /** A checked (openable) map file source, closed again so the renderer opens its own handle. */
    private fun mapFileSource(file: File): MapFileTileSource? {
        val s = MapFileTileSource().apply {
            setMapFile(file.absolutePath)
            setPreferredLanguage("en")
        }
        if (!s.open().isSuccess) return null
        s.close()
        return s
    }

    /**
     * Google-Maps-style auto recenter: after the user pans/zooms the map, follow mode (car view,
     * heading-up) comes back by itself once the map hasn't been touched for this long while
     * driving. 0 = off (only the ◎ button recenters).
     */
    var autoRecenterMs = DEFAULT_AUTO_RECENTER_MS
    private var lastTouchMs = 0L

    fun onFix(fix: Fix) {
        lastFix = fix
        if (!isFollowing && autoRecenterMs > 0 && fix.speedKmh >= AUTO_RECENTER_MIN_KMH &&
            nowMs() - lastTouchMs >= autoRecenterMs
        ) {
            setFollowing(true, "auto recenter")
        }
        smoother.onFix(fix, nowMs())
        if (calmZoom.update(fix.speedKmh, nowMs())) scheduleFrame()
        hasFix = true
        updateCarVisibility()
        scheduleFrame()
    }

    /**
     * Closest zoom the driver can reach (setting; at most [MAX_ZOOM]). 21 shows a few houses,
     * 23 part of one roof; beyond that only a few metres of ground fill the screen.
     */
    var maxZoom = DEFAULT_MAX_ZOOM
        set(value) {
            field = value.coerceIn(MIN_ZOOM + 1, MAX_ZOOM)
            map.viewport().setMaxZoomLevel(field)
            zoomOffset = zoomOffset.coerceAtMost(field - autoZoom(shownSpeedKmh)) // nothing hidden beyond the new limit
            scheduleFrame()
        }

    /** ◎ goes back to the automatic, speed-based zoom (false: keep the driver's zoom offset). */
    var recenterResetsZoom = true

    /** Current zoom, reported whenever the driver zooms or recenters (for an on-screen readout). */
    data class ZoomState(
        /** Map zoom level (VTM scale = 2^level). */
        val level: Double,
        /** Magnification relative to the automatic zoom: 1 = auto, 2 = one step closer, 0.5 = one step out. */
        val factor: Double,
        /** Following the car at the automatic zoom. */
        val isAuto: Boolean,
    )

    var onZoomChanged: ((ZoomState) -> Unit)? = null

    private fun reportZoom(level: Double) {
        val auto = autoZoom(shownSpeedKmh)
        onZoomChanged?.invoke(ZoomState(level, 2.0.pow(level - auto), isFollowing && zoomOffset == 0.0))
    }

    fun recenter() {
        if (recenterResetsZoom) zoomOffset = 0.0
        setFollowing(true, "recenter")
        scheduleFrame()
        reportZoom(followZoom(shownSpeedKmh))
    }

    fun zoomIn() = zoomBy(+1.0)
    fun zoomOut() = zoomBy(-1.0)

    /** Cycles 3D chase → cockpit → 2D. */
    fun toggleViewMode(): ViewMode {
        val modes = ViewMode.entries
        setViewMode(modes[(viewMode.ordinal + 1) % modes.size])
        return viewMode
    }

    fun setViewMode(mode: ViewMode) {
        if (mode == viewMode) return
        viewMode = mode
        updateCarSprite()
        updateCarVisibility()
        if (!isFollowing) {
            map.getMapPosition(position)
            position.setTilt(targetTilt())
            map.animator().animateTo(MODE_ANIM_MS, position)
        }
        scheduleFrame()
    }

    // --- Route ---------------------------------------------------------------

    /** Shows a route line and pins for [stops] (destination last). */
    fun showRoute(lats: DoubleArray, lons: DoubleArray, stops: List<LatLon>) {
        routeOverlay.show(lats, lons, stops)
        radar?.setRoute(lats, lons)
    }

    /** Trims the driven part of the route (call every few seconds while navigating). */
    fun trimRoute(segment: Int, carLat: Double, carLon: Double) {
        routeOverlay.trim(segment, carLat, carLon)
        radar?.trimRoute(segment, carLat, carLon)
    }

    fun clearRoute() {
        routeOverlay.clear()
        radar?.clearRoute()
    }

    /** Badges for nearby places of the selected types (empty list clears them). */
    fun showPlaceMarkers(places: List<PlaceMarker>) {
        // GPS can report before the map exists (online map still loading, or no map installed).
        if (::placeMarkers.isInitialized) placeMarkers.show(places)
    }

    /** Badge on the map at the next turn; [key] changes when the turn changes (null hides it). */
    fun setTurnBadge(key: Any?, at: LatLon?, icon: android.graphics.Bitmap?) = routeOverlay.setTurnBadge(key, at, icon)

    /** Paints a game-style arrow on the road at route point [index] (null hides it). */
    fun setTurnArrow(index: Int?) = routeOverlay.setTurnArrow(index)

    /** Zooms out to show the whole route (route preview); pauses following. */
    fun showRouteOverview() {
        val bounds = routeOverlay.bounds() ?: return
        showOverview(bounds, "route overview", OVERVIEW_MARGIN)
    }

    /**
     * Frames [points] (e.g. the car and the nearest places of a chosen type) from above, so
     * results a few km away are visible at once; following resumes on ◎ or auto-recenter.
     */
    fun showOverview(points: List<LatLon>) {
        if (points.size < 2 || !::placeMarkers.isInitialized) return
        val bounds = BoundingBox(points.map { GeoPoint(it.lat, it.lon) })
        showOverview(bounds, "places overview", PLACES_OVERVIEW_MARGIN)
    }

    private fun showOverview(bounds: BoundingBox, reason: String, margin: Float) {
        setFollowing(false, reason)
        lastTouchMs = nowMs() // counts as interaction: auto-recenter waits its usual time
        map.viewport().setMapViewCenter(0f, 0f)
        map.getMapPosition(position)
        position.setBearing(0f)
        position.setTilt(0f)
        map.setMapPosition(position)
        map.animator().animateTo(MODE_ANIM_MS * 2, bounds.extendMargin(margin))
    }

    /**
     * What the map shows. Place ids match the theme's place table
     * (tools/theme/build-themes.ps1): each is drawn normally, or highlighted if in [highlighted].
     */
    data class MapStyle(
        val night: Boolean = false,
        val buildings3d: Boolean = true,
        val placeIds: Set<String> = emptySet(),
        val highlighted: Set<String> = emptySet(),
    ) {
        /** Theme categories to enable. */
        fun categories(): Set<String> = buildSet {
            if (buildings3d) add(CATEGORY_BUILDINGS_3D)
            for (id in placeIds) add(if (id in highlighted) "hl-$id" else "poi-$id")
        }
    }

    var style = MapStyle()
        private set

    fun setNight(night: Boolean) = setStyle(style.copy(night = night))

    /**
     * Applies [newStyle]; the theme is only reloaded when something changed.
     *
     * Parsing a theme (XML + icons) takes seconds on a head unit, so after the first one it is
     * done on a background thread and swapped in when ready — the screen never freezes.
     * The last few parsed themes are kept, so toggling day/night back is instant.
     */
    fun setStyle(newStyle: MapStyle) {
        if (newStyle == style && themeLoaded) return
        style = newStyle
        isNight = newStyle.night
        val key = newStyle
        themeCache[key]?.let { return applyTheme(it) }

        val request = ++themeRequest
        if (!themeLoaded) {
            applyTheme(loadTheme(newStyle).also { themeCache[key] = it }) // first theme: needed right away
            return
        }
        themeLoader.execute {
            val theme = loadTheme(newStyle)
            mapView.post {
                themeCache[key] = theme
                trimThemeCache()
                if (request == themeRequest) applyTheme(theme) // ignore if a newer style was asked for
            }
        }
    }

    private var themeLoaded = false
    private var themeRequest = 0
    private val themeCache = LinkedHashMap<MapStyle, Themes>()
    private val themeLoader = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "pakmap-theme").apply { priority = Thread.MIN_PRIORITY }
    }

    /** The base map's theme and, online, the building overlay's. */
    private class Themes(val base: IRenderTheme, val overlay: IRenderTheme?)

    private fun loadTheme(s: MapStyle): Themes {
        val offlineFile = if (s.night) THEME_NIGHT else THEME_DAY
        if (!isOnline) return Themes(loadAssetTheme(offlineFile, s.categories()), null)
        val base = try {
            ThemeLoader.load(AssetsRenderTheme(mapView.context.assets, "", if (s.night) THEME_ONLINE_NIGHT else THEME_ONLINE_DAY))
        } catch (e: Exception) {
            Log.e("PakMap", "Online theme failed to load; using built-in theme", e)
            ThemeLoader.load(VtmThemes.OPENMAPTILES)
        }
        val overlay = overlayLayer?.let {
            loadAssetTheme(offlineFile, if (s.buildings3d) setOf(CATEGORY_BUILDINGS_3D) else emptySet())
        }
        return Themes(base, overlay)
    }

    private fun loadAssetTheme(file: String, categories: Set<String>): IRenderTheme = try {
        ThemeLoader.load(AssetsRenderTheme(mapView.context.assets, "", file) { categories })
    } catch (e: Exception) {
        // A broken theme must never stop the map: fall back to VTM's built-in car theme.
        Log.e("PakMap", "Theme $file failed to load; using built-in theme", e)
        ThemeLoader.load(VtmThemes.MOTORIDER)
    }

    private fun applyTheme(themes: Themes) {
        map.setTheme(themes.base) // the base layer is the first vector layer
        overlayLayer?.let { layer -> themes.overlay?.let(layer::setTheme) }
        // The online theme always extrudes buildings; the setting switches its building layer.
        if (isOnline) baseBuildings?.isEnabled = style.buildings3d
        themeLoaded = true
        map.updateMap(true)
    }

    private fun trimThemeCache() {
        while (themeCache.size > THEME_CACHE_SIZE) themeCache.remove(themeCache.keys.first())
    }

    fun onResume() {
        mapView.onResume()
        resumed = true
        scheduleFrame()
    }

    fun onPause() {
        resumed = false
        choreographer.removeFrameCallback(frameCallback)
        loopScheduled = false
        mapView.onPause()
    }

    fun onDestroy() {
        themeLoader.shutdownNow()
        mapView.onDestroy()
        radarSource?.close()
    }

    // --- Frame loop ----------------------------------------------------------

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        loopScheduled = false
        val now = frameTimeNanos / 1_000_000
        if (now - lastFrameMs >= FRAME_INTERVAL_MS) {
            val dt = if (lastFrameMs == 0L) 0.0 else ((now - lastFrameMs) / 1000.0).coerceAtMost(0.25)
            lastFrameMs = now
            renderFrame(now, dt)
        }
        if (needsAnotherFrame()) scheduleFrame()
    }

    private fun scheduleFrame() {
        if (loopScheduled || !resumed) return
        loopScheduled = true
        choreographer.postFrameCallback(frameCallback)
    }

    private fun renderFrame(nowMs: Long, dt: Double) {
        val pose = smoother.frame(nowMs) ?: return
        shownHeading = pose.headingDeg
        shownSpeedKmh = pose.speedKmh
        shownLat = pose.lat
        shownLon = pose.lon
        carLayer.setPosition(pose.lat, pose.lon, 0f) // no accuracy ring: a car, not a dot

        if (isFollowing) {
            camZoom = ease(camZoom, followZoom(pose.speedKmh), dt, ZOOM_TAU_SEC)
            camTilt = ease(camTilt.toDouble(), targetTilt().toDouble(), dt, TILT_TAU_SEC).toFloat()
            camCenterY = ease(camCenterY.toDouble(), targetCenterY().toDouble(), dt, TILT_TAU_SEC).toFloat()

            map.viewport().setMapViewCenter(0f, camCenterY)
            position.setPosition(pose.lat, pose.lon)
            position.setScale(2.0.pow(camZoom))
            position.setBearing(-pose.headingDeg) // heading-up
            position.setTilt(camTilt)
            position.setRoll(0f)
            map.setMapPosition(position)
            updateCarSprite() // follow zoom changes with speed / user zoom
            updateRadar(pose.lat, pose.lon, pose.headingDeg, pose.speedKmh)
        } else {
            updateCarSprite() // free map may have been zoomed/tilted by the user
            map.updateMap(true)
            // The radar keeps following the car while the main map is panned.
            updateRadar(pose.lat, pose.lon, pose.headingDeg, pose.speedKmh)
        }
    }

    private fun needsAnotherFrame(): Boolean {
        if (!resumed || lastFix == null) return false
        if (!smoother.isSettled()) return true
        if (!isFollowing) return false
        return abs(camZoom - followZoom(lastFix!!.speedKmh)) > 0.005 || abs(camTilt - targetTilt()) > 0.1f
    }

    private fun ease(current: Double, target: Double, dt: Double, tau: Double): Double =
        current + (target - current) * (1.0 - exp(-dt / tau))

    // --- Camera helpers ------------------------------------------------------

    private fun targetTilt() = when (viewMode) {
        ViewMode.TPP -> TPP_TILT
        ViewMode.COCKPIT -> COCKPIT_TILT
        ViewMode.TOP_2D -> 0f
    }

    private fun targetCenterY() = when (viewMode) {
        ViewMode.TPP -> TPP_CENTER_Y
        ViewMode.COCKPIT -> COCKPIT_CENTER_Y
        ViewMode.TOP_2D -> TOP_CENTER_Y
    }

    private var hasFix = false

    /** The car is hidden from the driver's seat (you are inside it) and before the first fix. */
    private fun updateCarVisibility() {
        carLayer.isEnabled = hasFix && !showsCockpit
        val cockpit = showsCockpit
        if (cockpit != cockpitShown) {
            cockpitShown = cockpit
            onCockpitChanged?.invoke(cockpit)
        }
    }

    private fun snapCameraToMode() {
        camTilt = targetTilt()
        camCenterY = targetCenterY()
        map.viewport().setMapViewCenter(0f, camCenterY)
    }

    /** Follow-camera zoom for the speed: smooth, close when slow, further out when fast. */
    private fun autoZoom(speedKmh: Float): Double = when (viewMode) {
        ViewMode.TPP -> calmZoom.zoom + 1.0
        // Street level: the camera sits on the road between the buildings.
        ViewMode.COCKPIT -> if (speedKmh > 70f) COCKPIT_FAST_ZOOM.toDouble() else COCKPIT_ZOOM.toDouble()
        ViewMode.TOP_2D -> calmZoom.zoom
    }

    private val calmZoom = CalmZoom()

    private fun followZoom(speedKmh: Float): Double =
        (autoZoom(speedKmh) + zoomOffset).coerceIn(MIN_ZOOM.toDouble(), maxZoom.toDouble())

    private fun zoomBy(delta: Double) {
        lastTouchMs = nowMs() // user is interacting: postpone auto recenter
        if (isFollowing) {
            // Limited by the zoom levels themselves (not a fixed number of steps from auto), and
            // kept inside them so + / − at the edge never builds up invisible extra steps.
            val auto = autoZoom(shownSpeedKmh)
            zoomOffset = (zoomOffset + delta).coerceIn(MIN_ZOOM - auto, maxZoom - auto)
            scheduleFrame()
            reportZoom(followZoom(shownSpeedKmh))
        } else {
            map.animator().animateZoom(MODE_ANIM_MS, 2.0.pow(delta), 0f, 0f)
            map.getMapPosition(position)
            reportZoom((ln(position.scale) / ln(2.0) + delta).coerceIn(MIN_ZOOM.toDouble(), maxZoom.toDouble()))
        }
    }

    /**
     * The 3D rear view is used whenever the camera still looks roughly along the car's
     * direction (following, or after the user only zoomed/panned). Otherwise (map turned
     * away, or 2D) the flat top view is used, which VTM rotates with the map.
     */
    private fun wantsRearSprite(): Boolean {
        if (viewMode != ViewMode.TPP) return false
        if (isFollowing) return true
        map.getMapPosition(position)
        if (position.tilt < MIN_TILT_FOR_REAR) return false
        val relative = Geo.headingDelta(shownHeading, -position.bearing)
        return relative < REAR_SPRITE_MAX_ANGLE
    }

    /** Billboard rear view stays upright; the flat top view takes the compass heading. */
    private fun carScreenRotation(): Float = if (usingRearSprite) 0f else shownHeading

    private var usingRearSprite = false
    private var spriteWidthPx = -1

    /**
     * Picks the car image: rear (3D) or top (2D) view, sized from the map scale at the car so it
     * matches the road and shrinks when zooming out. Only swaps bitmaps when that changes.
     */
    private fun updateCarSprite() {
        val rear = wantsRearSprite()
        val view = if (rear) CarSprites.View.REAR else CarSprites.View.TOP
        val ppm = pixelsPerMeterAtCar()
        val width = cars.sizeForScale(view, ppm)
        if (rear == usingRearSprite && abs(width - spriteWidthPx) < CarSprites.STEP_PX) return
        Log.d("PakMap", "Car sprite $view ${width}px (map ${"%.2f".format(ppm)} px/m)")
        usingRearSprite = rear
        spriteWidthPx = width
        carLayer.locationRenderer.setBitmapArrow(cars.get(view, width))
        carLayer.locationRenderer.setBillboard(rear)
        map.updateMap(true)
    }

    /**
     * Map scale right at the car, across its direction of travel, measured on screen — so it
     * is correct in flat 2D, tilted 3D (where nearer ground looks bigger) and any zoom.
     */
    private fun pixelsPerMeterAtCar(): Double {
        val rad = Math.toRadians((shownHeading + 90f).toDouble())
        val dLat = SCALE_PROBE_M * kotlin.math.cos(rad) / 110_574.0
        val dLon = SCALE_PROBE_M * kotlin.math.sin(rad) / (111_320.0 * kotlin.math.cos(Math.toRadians(shownLat)))
        val vp = map.viewport()
        vp.toScreenPoint(GeoPoint(shownLat, shownLon), false, screenA)
        vp.toScreenPoint(GeoPoint(shownLat + dLat, shownLon + dLon), false, screenB)
        return kotlin.math.hypot(screenB.x - screenA.x, screenB.y - screenA.y) / SCALE_PROBE_M
    }

    private val screenA = Point()
    private val screenB = Point()
    private var shownLat = 0.0
    private var shownLon = 0.0

    private fun setFollowing(follow: Boolean, reason: String = "") {
        if (isFollowing == follow) return
        Log.i("PakMap", "Follow mode ${if (follow) "on" else "off"} ($reason)")
        isFollowing = follow
        updateCarSprite()
        updateCarVisibility()
        onFollowChanged?.invoke(follow)
    }

    /**
     * Touch & mouse handling, designed so the camera never fights the user:
     * - while following, pinch and mouse wheel change the follow zoom (we consume them);
     * - a two-finger twist (or a one-finger drag) pauses following and hands the gesture to the
     *   map, so the user can rotate/pan/zoom freely ([recenter] or auto-recenter resumes);
     * - long-press reports a map position.
     */
    @Suppress("ClickableViewAccessibility") // map stays fully usable; touches are only observed
    private fun watchUserGestures() {
        val slop = ViewConfiguration.get(mapView.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var multiTouch = false
        var twistStartDeg = 0f
        val longPress = GestureDetector(mapView.context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent) {
                val geo = map.viewport().fromScreenPoint(e.x, e.y)
                onLongPress?.invoke(LatLon(geo.latitude, geo.longitude))
            }
        })
        val pinch = ScaleGestureDetector(mapView.context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomBy(ln(detector.scaleFactor.toDouble()) / ln(2.0))
                return true
            }
        })
        mapView.setOnTouchListener { _, ev ->
            lastTouchMs = nowMs()
            longPress.onTouchEvent(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; multiTouch = false }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    multiTouch = true
                    if (ev.pointerCount >= 2) twistStartDeg = twoFingerAngle(ev)
                }
                MotionEvent.ACTION_MOVE ->
                    if (isFollowing && !multiTouch && (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)) {
                        setFollowing(false, "drag")
                    } else if (isFollowing && multiTouch && ev.pointerCount >= 2 &&
                        Geo.headingDelta(twoFingerAngle(ev), twistStartDeg) > TWIST_START_DEG
                    ) {
                        setFollowing(false, "rotate")
                        handOverToMap(ev)
                        return@setOnTouchListener true
                    }
            }
            if (isFollowing && multiTouch) {
                pinch.onTouchEvent(ev)
                true // follow camera handles the zoom; don't let VTM pan/rotate away from the car
            } else {
                false
            }
        }
        mapView.setOnGenericMotionListener { _, ev ->
            lastTouchMs = nowMs()
            if (ev.actionMasked == MotionEvent.ACTION_SCROLL && isFollowing) {
                val wheel = ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (wheel != 0f) zoomBy(if (wheel > 0) WHEEL_STEP else -WHEEL_STEP)
                true
            } else {
                false
            }
        }
        // Keep the car sprite right when the user tilts/rotates the free map.
        map.events.bind(Map.UpdateListener { e, _ ->
            // Free map zoomed/tilted/rotated by the user: keep the car sized and oriented right.
            if (!isFollowing && e != Map.CLEAR_EVENT) updateCarSprite()
        })
    }

    private fun nowMs() = System.nanoTime() / 1_000_000

    private fun twoFingerAngle(ev: MotionEvent): Float =
        Math.toDegrees(kotlin.math.atan2((ev.getY(1) - ev.getY(0)).toDouble(), (ev.getX(1) - ev.getX(0)).toDouble())).toFloat()

    /**
     * The map engine didn't see the start of this two-finger gesture (we were using it for the
     * follow zoom): replay a fresh down + second-finger down at the current finger positions so
     * it rotates/zooms from here on.
     */
    private fun handOverToMap(ev: MotionEvent) {
        val down = MotionEvent.obtain(ev.downTime, ev.eventTime, MotionEvent.ACTION_DOWN, ev.getX(0), ev.getY(0), 0)
        mapView.onTouchEvent(down)
        down.recycle()
        val second = MotionEvent.obtain(ev)
        second.action = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        mapView.onTouchEvent(second)
        second.recycle()
    }

    companion object {
        /**
         * Rendering quality for car screens. Must run before the MapView is created
         * (it fixes the tile size at construction).
         *
         * Head units are low-density (≈160 dpi), where VTM's defaults draw thin roads and
         * tiny labels. Scaling up gives a crisp, readable "HD" look at arm's length.
         */
        fun configureRendering(textScale: Float) {
            CanvasAdapter.userScale = 1.3f        // tile size, line widths, symbols
            CanvasAdapter.textScale = textScale   // labels (theme adds its own base scale)
            Parameters.DISTANT_LABELS = true // labels further into the 3D horizon
            Parameters.POLY_LABEL = true     // area names placed inside the shape
        }

        private const val THEME_DAY = "themes/pakmap-day.xml"
        private const val THEME_NIGHT = "themes/pakmap-night.xml"
        /** Online base map themes (OpenMapTiles schema), same palettes as the offline ones. */
        private const val THEME_ONLINE_DAY = "themes/online-day.xml"
        private const val THEME_ONLINE_NIGHT = "themes/online-night.xml"
        private const val CATEGORY_BUILDINGS_3D = "buildings-3d"

        /** Two fingers turning this much while following = the driver wants to rotate the map. */
        private const val TWIST_START_DEG = 12f

        private const val MIN_ZOOM = 6
        /** Engine ceiling for [maxZoom] (VTM scale 2^25, ~5 m across the screen). Engine default is 20. */
        const val MAX_ZOOM = 25
        const val DEFAULT_MAX_ZOOM = 23

        private const val TPP_TILT = 60f
        /** Engine default is 65°; the cockpit needs a near-horizontal, street-level camera. */
        private const val MAX_TILT = 88f
        private const val COCKPIT_TILT = 88f

        /** Car position below screen centre (fraction of height): low in TPP like a chase cam. */
        private const val TPP_CENTER_Y = 0.30f
        private const val TOP_CENTER_Y = 0.22f
        /** Cockpit: the car sits low, under the dashboard; the windscreen shows the road ahead. */
        private const val COCKPIT_CENTER_Y = 0.25f
        /** Cockpit camera zoom: street level in town, a little higher on fast roads to see further. */
        private const val COCKPIT_ZOOM = 21
        private const val COCKPIT_FAST_ZOOM = 20

        /** ~30 fps — smooth, but light on old head-unit GPUs. */
        private const val FRAME_INTERVAL_MS = 31L
        /** Zoom follows speed changes gently (no pumping at traffic lights). */
        private const val ZOOM_TAU_SEC = 1.5
        private const val TILT_TAU_SEC = 0.4
        private const val MODE_ANIM_MS = 400L
        private const val OVERVIEW_MARGIN = 1.25f
        /** Wider: place badges must clear the buttons along the screen edges. */
        private const val PLACES_OVERVIEW_MARGIN = 1.6f
        private const val BUILDINGS_MIN_ZOOM = 15
        private const val OVERLAY_MIN_ZOOM = 14
        private const val THEME_CACHE_SIZE = 2
        private const val SCALE_PROBE_M = 10.0
        const val DEFAULT_AUTO_RECENTER_MS = 8_000L
        private const val AUTO_RECENTER_MIN_KMH = 5f
        private const val WHEEL_STEP = 0.5
        private const val MIN_TILT_FOR_REAR = 20f
        private const val REAR_SPRITE_MAX_ANGLE = 35f
    }
}
