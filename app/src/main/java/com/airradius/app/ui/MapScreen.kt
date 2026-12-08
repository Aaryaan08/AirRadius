package com.airradius.app.ui

import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import com.airradius.app.map.MapConfiguration

/** Small UI adapter; geographic models remain independent of the map SDK. */
class MapScreen(private val mapView: MapView) {
    fun loadMap(onReady: (MapLibreMap) -> Unit = {}) {
        mapView.getMapAsync { map ->
            map.setStyle(Style.Builder().fromUri(MapConfiguration.STYLE_URL))
            onReady(map)
        }
    }
}
