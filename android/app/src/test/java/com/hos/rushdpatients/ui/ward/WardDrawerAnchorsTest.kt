package com.hos.rushdpatients.ui.ward

import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material3.DrawerValue
import org.junit.Assert.*
import org.junit.Test

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterialApi::class)
class WardDrawerAnchorsTest {
    @Test fun bothPositionsRemainFiniteAcrossWidthsWithoutMutatingPriorGeometry() {
        val prior = wardDrawerAnchors(280f)
        for (width in listOf(1f, 280f, 960f)) {
            val anchors = wardDrawerAnchors(width)
            assertEquals(2, anchors.size)
            assertEquals(setOf(-width, 0f), anchors.keys)
            assertEquals(DrawerValue.Closed, anchors[-width])
            assertEquals(DrawerValue.Open, anchors[0f])
            assertTrue(anchors.keys.all { it.isFinite() })
            for (value in DrawerValue.entries) {
                assertEquals(1, anchors.values.count { it == value })
            }
        }
        assertEquals(mapOf(-280f to DrawerValue.Closed, 0f to DrawerValue.Open), prior)
        assertNotEquals(prior, wardDrawerAnchors(960f))
    }

    @Test fun bothSavedValuesHaveFiniteStorageAndCorrectPresentationBeforePlacement() {
        for (value in DrawerValue.entries) {
            val state = WardDrawerState(value, 360f)
            assertTrue(state.swipe.offset.value.isFinite())
            assertEquals(if (value == DrawerValue.Closed) -360f else 0f, state.currentOffset, 0f)
            assertEquals(value == DrawerValue.Open, state.isOpen)
        }
    }

    @Test fun invalidViewportCannotIntroduceUninitializedAnchors() {
        for (width in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { wardDrawerAnchors(width) }
        }
    }
}
