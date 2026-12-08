package com.airradius.app.zones

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolygonUtilsTest {
    private val square = listOf(
        GeoPoint(0.0, 0.0),
        GeoPoint(0.0, 2.0),
        GeoPoint(2.0, 2.0),
        GeoPoint(2.0, 0.0)
    )

    @Test
    fun pointInsideSquareIsContained() {
        assertTrue(PolygonUtils.contains(GeoPoint(1.0, 1.0), square))
    }

    @Test
    fun pointOutsideSquareIsNotContained() {
        assertFalse(PolygonUtils.contains(GeoPoint(3.0, 1.0), square))
    }

    @Test
    fun validSquarePassesValidation() {
        assertNull(PolygonUtils.validationError(square))
    }

    @Test
    fun polygonWithTooFewPointsIsRejected() {
        assertNotNull(PolygonUtils.validationError(square.take(2)))
    }

    @Test
    fun bowTiePolygonIsRejected() {
        val bowTie = listOf(
            GeoPoint(0.0, 0.0),
            GeoPoint(2.0, 2.0),
            GeoPoint(0.0, 2.0),
            GeoPoint(2.0, 0.0)
        )
        assertTrue(PolygonUtils.hasSelfIntersection(bowTie))
        assertNotNull(PolygonUtils.validationError(bowTie))
    }
}
