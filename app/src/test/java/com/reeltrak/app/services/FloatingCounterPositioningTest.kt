package com.reeltrak.app.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying free dragging, magnetic snapping, boundary containment,
 * configurable thresholds, and normalized position persistence in [FloatingCounterManager].
 */
class FloatingCounterPositioningTest {

    private val screenWidth = 1080
    private val screenHeight = 2400
    private val viewWidth = 200
    private val viewHeight = 100
    private val maxX = screenWidth - viewWidth // 880
    private val leftSnapX = -(viewWidth * 0.35f).toInt() // -70
    private val centerSnapX = maxX / 2 // 440
    private val rightSnapX = maxX + (viewWidth * 0.35f).toInt() // 950
    private val defaultThresholdPx = 80

    @Test
    fun testDraggingToExtremeLeft_snapsLeft() {
        val result = FloatingCounterManager.calculateTargetPosition(
            currentX = -50,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )

        assertEquals("LEFT", result.targetSnap)
        assertEquals(leftSnapX, result.targetX)
        assertTrue(result.isSnapped)
    }

    @Test
    fun testDraggingNearLeftEdge_snapsLeft() {
        val result = FloatingCounterManager.calculateTargetPosition(
            currentX = 40,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )

        assertEquals("LEFT", result.targetSnap)
        assertEquals(leftSnapX, result.targetX)
        assertTrue(result.isSnapped)
    }

    @Test
    fun testDraggingNearCenterLine_snapsCenter() {
        // Just left of center
        val resultLeftOfCenter = FloatingCounterManager.calculateTargetPosition(
            currentX = centerSnapX - 30,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )
        assertEquals("CENTER", resultLeftOfCenter.targetSnap)
        assertEquals(centerSnapX, resultLeftOfCenter.targetX)
        assertTrue(resultLeftOfCenter.isSnapped)

        // Exactly at center
        val resultAtCenter = FloatingCounterManager.calculateTargetPosition(
            currentX = centerSnapX,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )
        assertEquals("CENTER", resultAtCenter.targetSnap)
        assertEquals(centerSnapX, resultAtCenter.targetX)
        assertTrue(resultAtCenter.isSnapped)

        // Just right of center
        val resultRightOfCenter = FloatingCounterManager.calculateTargetPosition(
            currentX = centerSnapX + 30,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )
        assertEquals("CENTER", resultRightOfCenter.targetSnap)
        assertEquals(centerSnapX, resultRightOfCenter.targetX)
        assertTrue(resultRightOfCenter.isSnapped)
    }

    @Test
    fun testDraggingToExtremeRight_snapsRight() {
        val result = FloatingCounterManager.calculateTargetPosition(
            currentX = maxX + 60,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )

        assertEquals("RIGHT", result.targetSnap)
        assertEquals(rightSnapX, result.targetX)
        assertTrue(result.isSnapped)
    }

    @Test
    fun testDraggingNearRightEdge_snapsRight() {
        val result = FloatingCounterManager.calculateTargetPosition(
            currentX = maxX - 40,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )

        assertEquals("RIGHT", result.targetSnap)
        assertEquals(rightSnapX, result.targetX)
        assertTrue(result.isSnapped)
    }

    @Test
    fun testDraggingAndReleasingBetweenSnapZones_preservesExactReleasePosition() {
        // Intermediate between left edge and center line:
        // currentX = 220. distLeft = 220 (>80), distCenter = 220 (>80), distRight = 660 (>80)
        val resultLeftIntermediate = FloatingCounterManager.calculateTargetPosition(
            currentX = 220,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )

        assertEquals("CUSTOM", resultLeftIntermediate.targetSnap)
        assertEquals(220, resultLeftIntermediate.targetX)
        assertFalse(resultLeftIntermediate.isSnapped)

        // Intermediate between center line and right edge:
        // currentX = 660. distCenter = 220 (>80), distRight = 220 (>80), distLeft = 660 (>80)
        val resultRightIntermediate = FloatingCounterManager.calculateTargetPosition(
            currentX = 660,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = defaultThresholdPx
        )

        assertEquals("CUSTOM", resultRightIntermediate.targetSnap)
        assertEquals(660, resultRightIntermediate.targetX)
        assertFalse(resultRightIntermediate.isSnapped)
    }

    @Test
    fun testConfigurableSnapThreshold_adjustsMagneticCaptureArea() {
        val intermediateX = 60 // 60px from left edge

        // Narrow threshold: 40px -> 60px is outside snap zone, stays in intermediate position
        val narrowResult = FloatingCounterManager.calculateTargetPosition(
            currentX = intermediateX,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = 40
        )
        assertEquals("CUSTOM", narrowResult.targetSnap)
        assertEquals(intermediateX, narrowResult.targetX)
        assertFalse(narrowResult.isSnapped)

        // Wide threshold: 100px -> 60px is within snap zone, captures and snaps left
        val wideResult = FloatingCounterManager.calculateTargetPosition(
            currentX = intermediateX,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = 100
        )
        assertEquals("LEFT", wideResult.targetSnap)
        assertEquals(leftSnapX, wideResult.targetX)
        assertTrue(wideResult.isSnapped)
    }

    @Test
    fun testScreenBoundaryContainment_intermediatePositionNeverHangsOffScreen() {
        // If released past left edge with threshold 0 (no snap)
        val leftOutOfBounds = FloatingCounterManager.calculateTargetPosition(
            currentX = -30,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = 0
        )
        // Must be clamped to screen boundary 0
        assertEquals(0, leftOutOfBounds.targetX)
        assertEquals("CUSTOM", leftOutOfBounds.targetSnap)

        // If released past right edge with threshold 0 (no snap)
        val rightOutOfBounds = FloatingCounterManager.calculateTargetPosition(
            currentX = maxX + 50,
            viewWidth = viewWidth,
            screenWidth = screenWidth,
            snapThresholdPx = 0
        )
        // Must be clamped to screen boundary maxX
        assertEquals(maxX, rightOutOfBounds.targetX)
        assertEquals("CUSTOM", rightOutOfBounds.targetSnap)
    }

    @Test
    fun testNormalizedCoordinates_savedAndRestoredAcrossOrientations() {
        val portraitWidth = 1080
        val portraitHeight = 2400
        val safeTop = 80
        val safeBottom = 120

        // Custom intermediate position at 25% screen travel
        val customX = 220 // 220 / (1080 - 200) = 0.25f
        val customY = 500

        val (normX, normY) = FloatingCounterManager.calculateNormalizedCoordinates(
            targetX = customX,
            targetY = customY,
            targetSnap = "CUSTOM",
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            screenWidth = portraitWidth,
            screenHeight = portraitHeight,
            safeTopInset = safeTop,
            safeBottomInset = safeBottom
        )

        assertEquals(0.25f, normX, 0.001f)

        // Rotate device to Landscape: 2400 x 1080
        val landscapeWidth = 2400
        val landscapeHeight = 1080
        val landscapeSafeTop = 60
        val landscapeSafeBottom = 80

        val (restoredX, restoredY) = FloatingCounterManager.restorePositionFromNormalized(
            savedSnap = "CUSTOM",
            savedNormX = normX,
            savedNormY = normY,
            fallbackX = customX,
            fallbackY = customY,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            screenWidth = landscapeWidth,
            screenHeight = landscapeHeight,
            safeTopInset = landscapeSafeTop,
            safeBottomInset = landscapeSafeBottom
        )

        val landscapeMaxX = landscapeWidth - viewWidth // 2200
        val expectedLandscapeX = (0.25f * landscapeMaxX).toInt() // 550
        assertEquals(expectedLandscapeX, restoredX)

        // Verify restoredY is within safe bounds
        val landscapeMaxY = landscapeHeight - viewHeight - landscapeSafeBottom
        assertTrue(restoredY in landscapeSafeTop..landscapeMaxY)
    }

    @Test
    fun testRestorationOfFixedSnapStates_acrossOrientations() {
        val landscapeWidth = 2400
        val landscapeHeight = 1080
        val landscapeSafeTop = 60
        val landscapeSafeBottom = 80
        val landscapeMaxX = landscapeWidth - viewWidth

        // "LEFT" dock
        val (leftX, _) = FloatingCounterManager.restorePositionFromNormalized(
            savedSnap = "LEFT",
            savedNormX = 0f,
            savedNormY = 0f,
            fallbackX = null,
            fallbackY = null,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            screenWidth = landscapeWidth,
            screenHeight = landscapeHeight,
            safeTopInset = landscapeSafeTop,
            safeBottomInset = landscapeSafeBottom
        )
        assertEquals(-(viewWidth * 0.35f).toInt(), leftX)

        // "CENTER" line
        val (centerX, _) = FloatingCounterManager.restorePositionFromNormalized(
            savedSnap = "CENTER",
            savedNormX = 0.5f,
            savedNormY = 0f,
            fallbackX = null,
            fallbackY = null,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            screenWidth = landscapeWidth,
            screenHeight = landscapeHeight,
            safeTopInset = landscapeSafeTop,
            safeBottomInset = landscapeSafeBottom
        )
        assertEquals(landscapeMaxX / 2, centerX)

        // "RIGHT" dock
        val (rightX, _) = FloatingCounterManager.restorePositionFromNormalized(
            savedSnap = "RIGHT",
            savedNormX = 1f,
            savedNormY = 0f,
            fallbackX = null,
            fallbackY = null,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            screenWidth = landscapeWidth,
            screenHeight = landscapeHeight,
            safeTopInset = landscapeSafeTop,
            safeBottomInset = landscapeSafeBottom
        )
        assertEquals(landscapeMaxX + (viewWidth * 0.35f).toInt(), rightX)
    }

    @Test
    fun testRestorationWithLegacyCoordinates_fallbackProperlyClamped() {
        val (restoredX, restoredY) = FloatingCounterManager.restorePositionFromNormalized(
            savedSnap = "CUSTOM",
            savedNormX = -1f, // No normalized coordinates in older version
            savedNormY = -1f,
            fallbackX = 350,
            fallbackY = 700,
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            safeTopInset = 80,
            safeBottomInset = 120
        )

        assertEquals(350, restoredX)
        assertEquals(700, restoredY)
    }
}
