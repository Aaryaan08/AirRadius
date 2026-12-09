package com.airradius.app.ui

import android.os.Handler
import android.os.Looper
import android.widget.TextView
import org.json.JSONObject
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import com.airradius.app.map.MapConfiguration
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Map UI adapter with a lightweight live ADS-B aircraft overlay.
 * Aircraft are queried around the current map centre; no device location is required.
 */
class MapScreen(
    private val mapView: MapView,
    private val statusView: TextView
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private var map: MapLibreMap? = null
    private val markers = mutableListOf<Marker>()
    private var running = false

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
        val centre = currentMap.cameraPosition.target ?: return
        statusView.post { statusView.text = "Searching within 50 nautical miles…" }

        network.execute {
            var connection: HttpURLConnection? = null
            try {
                val lat = centre.latitude
                val lon = centre.longitude
                val url = URL("https://api.adsb.lol/v2/point/$lat/$lon/$SEARCH_RADIUS_NM")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "AirRadius-Android/0.1 (live aircraft map)")
                }
                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("Flight data service returned HTTP $code")
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(body)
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
                        val heading = if (item.has("track")) "${item.optDouble("track").roundToInt()}°" else "Heading unavailable"
                        val type = item.optString("t", "")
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
                            details
                        )
                    }
                }
                mainHandler.post {
                    if (!running || map !== currentMap) return@post
                    markers.toList().forEach { currentMap.removeMarker(it) }
                    markers.clear()
                    parsed.forEach { aircraftMarker ->
                        val marker = currentMap.addMarker(
                            MarkerOptions()
                                .position(aircraftMarker.position)
                                .title(aircraftMarker.title)
                                .snippet(aircraftMarker.details)
                        )
                        markers += marker
                    }
                    statusView.text = "Live aircraft: ${parsed.size} · refreshes every 30 sec"
                }
            } catch (error: Exception) {
                mainHandler.post {
                    if (running) statusView.text = "Flight data unavailable · ${error.message ?: "try again"}"
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private data class AircraftMarker(
        val position: LatLng,
        val title: String,
        val details: String
    )

    companion object {
        private const val SEARCH_RADIUS_NM = 50
        private const val REFRESH_INTERVAL_MS = 30_000L
    }
}
