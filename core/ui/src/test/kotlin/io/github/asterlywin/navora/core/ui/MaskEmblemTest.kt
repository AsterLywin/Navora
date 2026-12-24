package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskEmblemTest {

    @Test
    fun `mask path parses into 21 subpaths inside the 100x100 space`() {
        val subpaths = parseMaskSubpaths()
        assertEquals(21, subpaths.size)
        assertTrue(subpaths.all { it.size >= 3 })
        val points = subpaths.flatten()
        assertTrue(points.all { it.x in -0.01f..100.01f && it.y in -0.01f..100.01f })
        // The emblem actually fills the frame (horns near the top, chin near the bottom).
        assertTrue(points.minOf { it.y } < 5f)
        assertTrue(points.maxOf { it.y } > 95f)
    }

    @Test
    fun `mask is left-right symmetric overall`() {
        val points = parseMaskSubpaths().flatten()
        // Bounds mirror around x=50 and the centroid sits on the axis.
        // (Point-for-point twins are not exact after path simplification.)
        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        assertTrue("bounds $minX..$maxX not symmetric", kotlin.math.abs((minX + maxX) - 100f) < 1f)
        val centroidX = points.sumOf { it.x.toDouble() } / points.size
        assertTrue("centroid x=$centroidX off axis", kotlin.math.abs(centroidX - 50.0) < 0.5)
    }
}
