package com.airradius.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import android.view.View
import java.net.URLEncoder
import org.json.JSONObject
import org.maplibre.android.annotations.Icon
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.Polyline
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import com.airradius.app.map.MapConfiguration
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Live aircraft overlay. Aircraft silhouettes are original, type-specific icons
 * rotated to the reported track. No Flightradar24 artwork or assets are copied.
 */
class MapScreen(
    private val mapView: MapView,
    private val statusView: TextView,
    private val aircraftPanel: TextView
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private var map: MapLibreMap? = null
    private val markers = mutableListOf<Marker>()
    private var selectedRouteLine: Polyline? = null
    private val iconCache = mutableMapOf<String, Icon>()
    private var running = false
    private var requestInFlight = false

    private val refreshTask = object : Runnable {
        override fun run() {
            if (!running) return
            refreshAircraft()
            mainHandler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    fun loadMap(onReady: () -> Unit = {}) {
        mapView.getMapAsync { readyMap ->
            map = readyMap
            readyMap.setStyle(Style.Builder().fromUri(MapConfiguration.STYLE_URL)) {
                statusView.text = "Map ready · looking for aircraft…"
                readyMap.setOnMarkerClickListener { marker ->
                    showAircraftInfo(marker.title ?: "Unknown aircraft", marker.snippet ?: "", marker.position)
                    true
                }
                onReady()
                start()
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        mainHandler.removeCallbacks(refreshTask)
        refreshTask.run()
    }

    fun stop() {
        running = false
        mainHandler.removeCallbacks(refreshTask)
    }

    fun refreshNow() {
        refreshAircraft()
    }

    private fun refreshAircraft() {
        val currentMap = map ?: return
        if (requestInFlight) return
        val centre = currentMap.cameraPosition.target ?: return
        val searchRadius = radiusForZoom(currentMap.cameraPosition.zoom)
        requestInFlight = true
        statusView.post { statusView.text = "Searching within $searchRadius nautical miles…" }

        network.execute {
            var connection: HttpURLConnection? = null
            try {
                val lat = centre.latitude
                val lon = centre.longitude
                val primaryUrl = "https://opendata.adsb.fi/api/v3/lat/$lat/lon/$lon/dist/$searchRadius"
                val backupUrl = "https://api.adsb.lol/v2/point/$lat/$lon/$SEARCH_RADIUS_NM"
                var source = "adsb.fi"
                var root: JSONObject
                try {
                    root = requestAircraft(primaryUrl)
                    if ((root.optJSONArray("ac")?.length() ?: 0) == 0) {
                        source = "adsb.lol backup"
                        root = requestAircraft(backupUrl)
                    }
                } catch (primaryError: Exception) {
                    source = "adsb.lol backup"
                    root = requestAircraft(backupUrl)
                }
                val aircraft = root.optJSONArray("ac")
                val parsed = mutableListOf<AircraftMarker>()
                if (aircraft != null) {
                    for (i in 0 until aircraft.length()) {
                        val item = aircraft.optJSONObject(i) ?: continue
                        if (!item.has("lat") || !item.has("lon")) continue
                        val flight = item.optString("flight", "").trim().ifBlank {
                            item.optString("r", "").ifBlank { item.optString("hex", "Unknown aircraft") }
                        }
                        val altitude = when (val value = item.opt("alt_baro")) {
                            is Number -> "${value.toInt()} ft"
                            is String -> if (value == "ground") "On ground" else "$value ft"
                            else -> "Altitude unavailable"
                        }
                        val speed = if (item.has("gs")) "${item.optDouble("gs").roundToInt()} kt" else "Speed unavailable"
                        val track = if (item.has("track")) item.optDouble("track").toFloat() else 0f
                        val heading = if (item.has("track")) "${track.roundToInt()}°" else "Heading unavailable"
                        val type = item.optString("t", "").uppercase()
                        val registration = item.optString("r", "")
                        val details = listOfNotNull(
                            altitude,
                            speed,
                            heading,
                            type.takeIf { it.isNotBlank() }?.let { "Type $it" },
                            registration.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        parsed += AircraftMarker(
                            LatLng(item.getDouble("lat"), item.getDouble("lon")),
                            flight,
                            details,
                            type,
                            track
                        )
                    }
                }
                mainHandler.post {
                    requestInFlight = false
                    if (!running || map !== currentMap) return@post
                    markers.toList().forEach { currentMap.removeMarker(it) }
                    markers.clear()
                    parsed.forEach { aircraftMarker ->
                        val marker = currentMap.addMarker(
                            MarkerOptions()
                                .position(aircraftMarker.position)
                                .title(aircraftMarker.title)
                                .snippet(aircraftMarker.details)
                                .icon(aircraftIcon(aircraftMarker.type, aircraftMarker.track))
                        )
                        markers += marker
                    }
                    statusView.text = "Live aircraft: ${parsed.size} · $source · ${searchRadius} NM · 15 sec"
                }
            } catch (error: Exception) {
                mainHandler.post {
                    requestInFlight = false
                    if (running) statusView.text = "Flight data unavailable · ${error.message ?: "try again"}"
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun showAircraftInfo(title: String, details: String, aircraftPosition: LatLng) {
        selectedRouteLine?.let { map?.removePolyline(it) }
        selectedRouteLine = null
        aircraftPanel.visibility = View.VISIBLE
        aircraftPanel.text = "FLIGHT DETAILS\\n$title\\n\\n$details\\n\\nAirline: looking up…\\nRoute: looking up…"
        if (title.isBlank() || title == "Unknown aircraft") return
        network.execute {
            try {
                val encoded = URLEncoder.encode(title.trim(), "UTF-8")
                val response = requestAircraft("https://api.adsbdb.com/v0/callsign/$encoded")
                val route = response.optJSONObject("response")?.optJSONObject("flightroute")
                val airline = route?.optJSONObject("airline")?.optString("name", "").orEmpty()
                val origin = route?.optJSONObject("origin")
                val destination = route?.optJSONObject("destination")
                val from = origin?.optString("municipality", "").orEmpty().ifBlank { origin?.optString("name", "").orEmpty() }
                val to = destination?.optString("municipality", "").orEmpty().ifBlank { destination?.optString("name", "").orEmpty() }
                val routeText = if (from.isNotBlank() && to.isNotBlank()) "$from → $to" else "Not listed in flight database"
                val routePoints = mutableListOf<LatLng>()
                fun addAirportPoint(airport: JSONObject?) {
                    if (airport == null) return
                    val lat = airport.optDouble("latitude", Double.NaN)
                    val lon = airport.optDouble("longitude", Double.NaN)
                    if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        routePoints += LatLng(lat, lon)
                    }
                }
                addAirportPoint(origin)
                addAirportPoint(route?.optJSONObject("midpoint"))
                addAirportPoint(destination)
                mainHandler.post {
                    if (aircraftPanel.visibility == View.VISIBLE) {
                        aircraftPanel.text = aircraftPanel.text.toString()
                            .replace("Airline: looking up…", "Airline: " + airline.ifBlank { "Unknown" })
                            .replace("Route: looking up…", "Route: " + routeText)
                        if (routePoints.size >= 2) {
                            val options = PolylineOptions()
                                .color(Color.rgb(40, 160, 255))
                                .width(4f)
                            routePoints.forEach { options.add(it) }
                            selectedRouteLine = map?.addPolyline(options)
                        }
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (aircraftPanel.visibility == View.VISIBLE) aircraftPanel.text = aircraftPanel.text.toString()
                        .replace("Airline: looking up…", "Airline: unavailable")
                        .replace("Route: looking up…", "Route: unavailable")
                }
            }
        }
    }
    private fun radiusForZoom(zoom: Double): Int = when {
        zoom >= 9.0 -> 50
        zoom >= 8.0 -> 75
        zoom >= 7.0 -> 100
        zoom >= 6.0 -> 150
        else -> 250
    }

    private fun requestAircraft(endpoint: String): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "AirRadius-Android/0.3 (live aircraft map; adsb.fi attribution)")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                if (code == 429) throw IllegalStateException("Flight-data rate limit reached; wait before retrying")
                throw IllegalStateException("Flight data service returned HTTP $code")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    /** Create an original white aircraft silhouette with a dark edge, facing north before rotation. */
    private fun aircraftIcon(type: String, track: Float): Icon {
        val category = aircraftCategory(type)
        val headingStep = (track.roundToInt() / 15) * 15
        val cacheKey = "$category:$headingStep"
        return iconCache.getOrPut(cacheKey) {
            val bitmap = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.translate(36f, 36f)
            canvas.rotate(headingStep.toFloat())

            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(85, 0, 0, 0)
                style = Paint.Style.FILL
            }
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(35, 48, 60)
                style = Paint.Style.STROKE
                strokeWidth = 2.8f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            val plane = buildAircraftPath(category)
            canvas.save()
            canvas.translate(1.5f, 2.5f)
            canvas.drawPath(plane, shadow)
            canvas.restore()
            canvas.drawPath(plane, fill)
            canvas.drawPath(plane, outline)
            IconFactory.getInstance(mapView.context).fromBitmap(bitmap)
        }
    }

    private fun aircraftCategory(type: String): String {
        if (type.isBlank()) return "jet"
        return when {
            type.startsWith("H") || type.contains("HELI") -> "helicopter"
            type.startsWith("C") && (type.contains("208") || type.contains("AT") || type.contains("PC")) -> "turboprop"
            type.startsWith("DHC") || type.startsWith("ATR") || type.startsWith("BE") ||
                type.startsWith("SF") || type.startsWith("DH") -> "turboprop"
            type.startsWith("A38") || type.startsWith("A34") || type.startsWith("B74") ||
                type.startsWith("B77") || type.startsWith("B78") || type.startsWith("A33") ||
                type.startsWith("A35") || type.startsWith("A30") -> "widebody"
            else -> "jet"
        }
    }

    private fun buildAircraftPath(category: String): Path {
        val p = Path()
        // All silhouettes point toward the top of the icon. Heading rotates the complete symbol.
        if (category == "helicopter") {
            p.moveTo(0f, -27f); p.lineTo(3.5f, -4f); p.lineTo(3f, 12f)
            p.lineTo(12f, 17f); p.lineTo(12f, 20f); p.lineTo(2f, 18f)
            p.lineTo(2f, 25f); p.lineTo(7f, 27f); p.lineTo(7f, 29f)
            p.lineTo(-7f, 29f); p.lineTo(-7f, 27f); p.lineTo(-2f, 25f)
            p.lineTo(-2f, 18f); p.lineTo(-12f, 20f); p.lineTo(-12f, 17f)
            p.lineTo(-3f, 12f); p.lineTo(-3.5f, -4f); p.close()
            p.moveTo(-24f, -7f); p.lineTo(24f, -7f)
            p.moveTo(0f, -11f); p.lineTo(0f, -3f)
            p.moveTo(-15f, 18f); p.lineTo(15f, 18f)
        } else {
            val wide = category == "widebody"
            val wing = if (wide) 29f else 25f
            val tip = if (wide) 22f else 18f
            p.moveTo(0f, -30f)
            p.cubicTo(3f, -29f, 4f, -23f, 4f, -17f)
            p.lineTo(5f, -7f)
            p.lineTo(wing, 5f)
            p.lineTo(wing, 9f)
            p.lineTo(5f, 4f)
            p.lineTo(4f, 18f)
            p.lineTo(tip, 24f)
            p.lineTo(tip, 27f)
            p.lineTo(2f, 23f)
            p.lineTo(0f, 28f)
            p.lineTo(-2f, 23f)
            p.lineTo(-tip, 27f)
            p.lineTo(-tip, 24f)
            p.lineTo(-4f, 18f)
            p.lineTo(-5f, 4f)
            p.lineTo(-wing, 9f)
            p.lineTo(-wing, 5f)
            p.lineTo(-5f, -7f)
            p.lineTo(-4f, -17f)
            p.cubicTo(-4f, -23f, -3f, -29f, 0f, -30f)
            p.close()
            if (category == "turboprop") {
                p.moveTo(-24f, 5f); p.lineTo(-18f, 5f)
                p.moveTo(18f, 5f); p.lineTo(24f, 5f)
            }
        }
        return p
    }

    private data class AircraftMarker(
        val position: LatLng,
        val title: String,
        val details: String,
        val type: String,
        val track: Float
    )

    companion object {
        private const val REFRESH_INTERVAL_MS = 15_000L
    }
}
