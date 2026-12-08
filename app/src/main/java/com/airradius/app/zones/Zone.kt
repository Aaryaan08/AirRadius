package com.airradius.app.zones

import java.util.UUID

data class Zone(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val points: List<GeoPoint>
) {
    init {
        require(name.isNotBlank()) { "Zone name cannot be blank" }
    }
}
