package com.hos.rushdpatients.ui.ward

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.DrawerValue
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalFoundationApi::class)
class WardDrawerAnchorsTest {
    @Test fun bothPositionsRemainFiniteAcrossWidthsAndDirectionChanges() {
        for (width in listOf(1f, 280f, 960f)) {
            val anchors = WardDrawerAnchors(width)
            assertEquals(2, anchors.size)
            assertEquals(-width, anchors.minAnchor(), 0f)
            assertEquals(0f, anchors.maxAnchor(), 0f)
            for (value in DrawerValue.entries) {
                assertTrue(anchors.hasAnchorFor(value))
                assertTrue(anchors.positionOf(value).isFinite())
                assertEquals(value, anchors.closestAnchor(anchors.positionOf(value)))
            }
            assertEquals(DrawerValue.Closed, anchors.closestAnchor(-width * .75f))
            assertEquals(DrawerValue.Open, anchors.closestAnchor(-width * .25f))
            assertEquals(DrawerValue.Open, anchors.closestAnchor(-width / 2f, searchUpwards = true))
            assertEquals(DrawerValue.Closed, anchors.closestAnchor(-width / 2f, searchUpwards = false))
            val positions = mutableMapOf<DrawerValue, Float>()
            anchors.forEach { value, position -> positions[value] = position }
            assertEquals(mapOf(DrawerValue.Closed to -width, DrawerValue.Open to 0f), positions)
        }
        assertEquals(WardDrawerAnchors(280f), WardDrawerAnchors(280f))
        assertNotEquals(WardDrawerAnchors(280f), WardDrawerAnchors(960f))
    }

    @Test fun invalidViewportCannotIntroduceUninitializedAnchors() {
        for (width in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { WardDrawerAnchors(width) }
        }
    }
}
