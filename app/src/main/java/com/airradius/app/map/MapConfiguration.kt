package com.airradius.app.map

/**
 * Keep the map style URL in one place so the tile/style provider can be changed
 * without touching map UI or geographic domain code.
 */
object MapConfiguration {
    const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
}
