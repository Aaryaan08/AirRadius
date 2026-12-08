package com.airradius.app.zones

import kotlin.math.abs

/**
 * Small-polygon geometry helpers. These operate on our own latitude/longitude
 * model and do not depend on MapLibre or GeoJSON coordinate ordering.
 */
object PolygonUtils {

    fun contains(point: GeoPoint, polygon: List<GeoPoint>): Boolean {
        if (polygon.size < 3) return false

        var inside = false
        var previous = polygon.last()

        for (current in polygon) {
            val crossesLatitude = (current.latitude > point.latitude) !=
                (previous.latitude > point.latitude)

            if (crossesLatitude) {
                val crossingLongitude =
                    (previous.longitude - current.longitude) *
                        (point.latitude - current.latitude) /
                        (previous.latitude - current.latitude) +
                        current.longitude

                if (point.longitude < crossingLongitude) {
                    inside = !inside
                }
            }
            previous = current
        }
        return inside
    }

    /** Returns a human-readable reason when a polygon should be rejected. */
    fun validationError(points: List<GeoPoint>): String? {
        if (points.size < 3) return "A zone needs at least 3 points"

        for (index in points.indices) {
            if (points[index] == points[(index + 1) % points.size]) {
                return "A polygon cannot contain a zero-length edge"
            }
        }

        if (abs(signedDoubleArea(points)) < AREA_EPSILON) {
            return "Polygon area is too small or zero"
        }

        if (hasSelfIntersection(points)) {
            return "Polygon edges must not cross each other"
        }

        return null
    }

    fun hasSelfIntersection(points: List<GeoPoint>): Boolean {
        val count = points.size
        if (count < 4) return false

        for (first in 0 until count) {
            val firstNext = (first + 1) % count
            for (second in first + 1 until count) {
                val secondNext = (second + 1) % count

                // Adjacent edges share a vertex by design.
                if (first == second || firstNext == second || secondNext == first) {
                    continue
                }

                if (segmentsIntersect(
                        points[first], points[firstNext],
                        points[second], points[secondNext]
                    )
                ) return true
            }
        }
        return false
    }

    private fun signedDoubleArea(points: List<GeoPoint>): Double {
        var area = 0.0
        for (index in points.indices) {
            val current = points[index]
            val next = points[(index + 1) % points.size]
            area += current.longitude * next.latitude -
                next.longitude * current.latitude
        }
        return area
    }

    private fun segmentsIntersect(
        a: GeoPoint, b: GeoPoint,
        c: GeoPoint, d: GeoPoint
    ): Boolean {
        val o1 = orientation(a, b, c)
        val o2 = orientation(a, b, d)
        val o3 = orientation(c, d, a)
        val o4 = orientation(c, d, b)

        if (((o1 > EPSILON && o2 < -EPSILON) || (o1 < -EPSILON && o2 > EPSILON)) &&
            ((o3 > EPSILON && o4 < -EPSILON) || (o3 < -EPSILON && o4 > EPSILON))
        ) return true

        return (abs(o1) <= EPSILON && onSegment(a, c, b)) ||
            (abs(o2) <= EPSILON && onSegment(a, d, b)) ||
            (abs(o3) <= EPSILON && onSegment(c, a, d)) ||
            (abs(o4) <= EPSILON && onSegment(c, b, d))
    }

    private fun orientation(a: GeoPoint, b: GeoPoint, c: GeoPoint): Double =
        (b.longitude - a.longitude) * (c.latitude - a.latitude) -
            (b.latitude - a.latitude) * (c.longitude - a.longitude)

    private fun onSegment(a: GeoPoint, point: GeoPoint, b: GeoPoint): Boolean =
        point.longitude >= minOf(a.longitude, b.longitude) - EPSILON &&
            point.longitude <= maxOf(a.longitude, b.longitude) + EPSILON &&
            point.latitude >= minOf(a.latitude, b.latitude) - EPSILON &&
            point.latitude <= maxOf(a.latitude, b.latitude) + EPSILON

    private const val EPSILON = 1e-10
    private const val AREA_EPSILON = 1e-12
}
