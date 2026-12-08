package com.airradius.app.zones

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Simple private-app-storage persistence. The JSON format is versioned so it
 * can be migrated if the zone model changes later.
 */
class ZoneStorage(context: Context) {
    private val file = File(context.filesDir, FILE_NAME)

    fun save(zones: List<Zone>) {
        val root = JSONObject()
            .put("version", FORMAT_VERSION)
            .put("zones", JSONArray().apply {
                zones.forEach { zone ->
                    put(JSONObject()
                        .put("id", zone.id)
                        .put("name", zone.name)
                        .put("points", JSONArray().apply {
                            zone.points.forEach { point ->
                                put(JSONObject()
                                    .put("latitude", point.latitude)
                                    .put("longitude", point.longitude))
                            }
                        }))
                }
            })
        file.writeText(root.toString())
    }

    fun load(): List<Zone> {
        if (!file.exists()) return emptyList()

        val root = JSONObject(file.readText())
        val version = root.optInt("version", -1)
        require(version == FORMAT_VERSION) { "Unsupported zones file version: $version" }

        val zones = root.getJSONArray("zones")
        return buildList {
            for (zoneIndex in 0 until zones.length()) {
                val zoneJson = zones.getJSONObject(zoneIndex)
                val pointsJson = zoneJson.getJSONArray("points")
                val points = buildList {
                    for (pointIndex in 0 until pointsJson.length()) {
                        val point = pointsJson.getJSONObject(pointIndex)
                        add(GeoPoint(
                            latitude = point.getDouble("latitude"),
                            longitude = point.getDouble("longitude")
                        ))
                    }
                }
                add(Zone(
                    id = zoneJson.getString("id"),
                    name = zoneJson.getString("name"),
                    points = points
                ))
            }
        }
    }

    private companion object {
        const val FILE_NAME = "zones.json"
        const val FORMAT_VERSION = 1
    }
}
