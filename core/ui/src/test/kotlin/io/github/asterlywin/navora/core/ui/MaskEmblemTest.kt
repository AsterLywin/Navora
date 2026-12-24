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
    fun `disc path parses into 63 subpaths inside the 100x100 space with a separate red dot`() {
        val subpaths = parseEmblemSubpaths(DISC_PATH_DATA)
        assertEquals(63, subpaths.size)
        assertTrue(subpaths.all { it.size >= 3 })
        val points = subpaths.flatten()
        assertTrue(points.all { it.x in -0.01f..100.01f && it.y in -0.01f..100.01f })
        // The disc fills the frame.
        assertTrue(points.minOf { it.x } < 5f)
        assertTrue(points.maxOf { it.x } > 95f)
        assertTrue(points.minOf { it.y } < 5f)
        assertTrue(points.maxOf { it.y } > 95f)

        val accent = parseEmblemSubpaths(DISC_ACCENT_PATH_DATA)
        assertEquals(1, accent.size)
        val accentPoints = accent.flatten()
        assertTrue(accentPoints.all { it.x in -0.01f..100.01f && it.y in -0.01f..100.01f })
        // The red dot sits alone on the right rim, vertically centred.
        assertTrue(accentPoints.minOf { it.x } > 90f)
        assertTrue(accentPoints.all { it.y in 45f..55f })
    }

    @Test
    fun `combined mask-disc path parses into 77 subpaths inside the 100x100 space with a separate red dot`() {
        val subpaths = parseEmblemSubpaths(MASK_DISC_PATH_DATA)
        assertEquals(77, subpaths.size)
        assertTrue(subpaths.all { it.size >= 3 })
        val points = subpaths.flatten()
        assertTrue(points.all { it.x in -0.01f..100.01f && it.y in -0.01f..100.01f })
        // Horns near the top, chin near the bottom.
        assertTrue(points.minOf { it.y } < 5f)
        assertTrue(points.maxOf { it.y } > 95f)
        // Bounds mirror around x=50 (symmetrized when vectorized).
        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        assertTrue("bounds $minX..$maxX not symmetric", kotlin.math.abs((minX + maxX) - 100f) < 1f)

        val accent = parseEmblemSubpaths(MASK_DISC_ACCENT_PATH_DATA)
        assertEquals(1, accent.size)
        val accentPoints = accent.flatten()
        assertTrue(accentPoints.all { it.x in -0.01f..100.01f && it.y in -0.01f..100.01f })
        assertTrue(accentPoints.minOf { it.x } > 90f)
        assertTrue(accentPoints.all { it.y in 45f..55f })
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
