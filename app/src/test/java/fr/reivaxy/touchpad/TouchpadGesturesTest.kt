package fr.reivaxy.touchpad

import org.junit.Assert.*
import org.junit.Test

class TouchpadGesturesTest {
    private val reports = mutableListOf<List<Int>>()
    private val gestures = TouchpadGestures({ b, x, y, w -> reports.add(listOf(b, x, y, w)) }).apply {
        sensitivity = 1f
    }
    private fun one(x: Float = 0f, y: Float = 0f) = mapOf(0 to TouchPoint(x, y))
    private fun two(y: Float = 0f) = mapOf(0 to TouchPoint(0f, y), 1 to TouchPoint(30f, y))

    @Test fun tapPressesAndReleasesLeftButtonWithoutMoving() {
        gestures.begin(one(), 0)
        gestures.move(one(2f, 1f))
        gestures.finish(100)
        assertTrue(reports.isEmpty())
        gestures.flushPendingTap()
        assertEquals(listOf(listOf(1, 0, 0, 0), listOf(0, 0, 0, 0)), reports)
    }

    @Test fun movementDoesNotClickAndRetainsFractionalDistance() {
        gestures.begin(one(), 0)
        gestures.move(one(10.5f, -10.5f))
        gestures.move(one(11f, -11f))
        gestures.finish(100)
        assertEquals(listOf(listOf(0, 10, -10, 0), listOf(0, 1, -1, 0)), reports)
    }

    @Test fun longPressDoesNotClick() {
        gestures.begin(one(), 0)
        gestures.finish(600)
        assertTrue(reports.isEmpty())
    }

    @Test fun twoFingerTapRightClicksEvenWhenFingersLiftSeparately() {
        gestures.begin(one(), 0)
        gestures.changeContacts(two())
        gestures.changeContacts(one())
        gestures.finish(100)
        assertEquals(listOf(listOf(2, 0, 0, 0), listOf(0, 0, 0, 0)), reports)
    }

    @Test fun twoFingerScrollingDoesNotClickOrMovePointerAfterOneFingerLifts() {
        gestures.begin(one(), 0)
        gestures.changeContacts(two())
        gestures.move(two(64f))
        gestures.changeContacts(one(0f, 64f))
        gestures.move(one(0f, 100f))
        gestures.finish(200)
        assertEquals(listOf(listOf(0, 0, 0, 2)), reports)
    }

    @Test fun reversedScrollingChangesWheelDirection() {
        gestures.naturalScrolling = false
        gestures.begin(two(), 0)
        gestures.move(two(64f))
        gestures.finish(200)
        assertEquals(listOf(listOf(0, 0, 0, -2)), reports)
    }

    @Test fun secondTapHoldsButtonForDraggingAndReleasesOnLift() {
        gestures.begin(one(), 0)
        gestures.finish(100)
        gestures.begin(one(), 200)
        gestures.move(one(20f, 10f))
        gestures.finish(1_000)
        assertEquals(listOf(listOf(1, 0, 0, 0), listOf(1, 20, 10, 0), listOf(0, 0, 0, 0)), reports)
    }

    @Test fun cancelledDragAlwaysReleasesButton() {
        gestures.begin(one(), 0)
        gestures.finish(100)
        gestures.begin(one(), 200)
        gestures.hold()
        gestures.cancel()
        assertEquals(listOf(0, 0, 0, 0), reports.last())
        reports.clear()
        gestures.begin(one(), 250)
        assertTrue(reports.isEmpty())
    }

    @Test fun twoFingerTapAfterLeftTapStillRightClicks() {
        gestures.begin(one(), 0)
        gestures.finish(100)
        gestures.begin(one(), 200)
        gestures.changeContacts(two())
        gestures.finish(250)
        assertEquals(4, reports.size)
        assertEquals(listOf(2, 0, 0, 0), reports[2])
        assertEquals(listOf(0, 0, 0, 0), reports.last())
    }

    @Test fun doubleTapWithoutMovementProducesTwoClicks() {
        gestures.begin(one(), 0)
        gestures.finish(100)
        gestures.begin(one(), 200)
        assertEquals(0, reports.size)
        gestures.finish(250)
        assertEquals(listOf(listOf(1, 0, 0, 0), listOf(0, 0, 0, 0),
            listOf(1, 0, 0, 0), listOf(0, 0, 0, 0)), reports)
    }

    @Test fun addingFingerDuringHeldDragReleasesWithoutRightClick() {
        gestures.begin(one(), 0)
        gestures.finish(100)
        gestures.begin(one(), 200)
        gestures.hold()
        gestures.changeContacts(two())
        gestures.finish(500)
        assertEquals(2, reports.size)
        assertEquals(listOf(0, 0, 0, 0), reports.last())
    }

    @Test fun threeFingersDoNotClick() {
        gestures.begin(two() + (2 to TouchPoint(60f, 0f)), 0)
        gestures.changeContacts(one())
        gestures.finish(100)
        assertTrue(reports.isEmpty())
    }

    @Test fun tapOutsideDoubleTapWindowIsNotDrag() {
        gestures.begin(one(), 0)
        gestures.finish(100)
        gestures.flushPendingTap()
        reports.clear()
        gestures.begin(one(), 500)
        gestures.move(one(20f))
        gestures.finish(600)
        assertEquals(listOf(listOf(0, 20, 0, 0)), reports)
    }

    @Test fun secondTapCanLandAwayFromFirstAndStillDrag() {
        val engine = TouchpadGestures({ b, x, y, w -> reports.add(listOf(b, x, y, w)) },
            touchSlop = 8f, doubleTapSlop = 48f, movementSlop = 3f).apply { sensitivity = 1f }
        engine.begin(one(), 0)
        engine.finish(80)
        engine.begin(one(30f, 10f), 180)
        engine.move(one(35f, 10f))
        engine.move(one(60f, 20f))
        engine.finish(600)
        assertEquals(listOf(listOf(1, 0, 0, 0), listOf(1, 5, 0, 0), listOf(1, 25, 10, 0),
            listOf(0, 0, 0, 0)), reports)
    }

    @Test fun firstTapJitterDoesNotPreventNextTouchFromDragging() {
        val engine = TouchpadGestures({ b, x, y, w -> reports.add(listOf(b, x, y, w)) },
            touchSlop = 8f, movementSlop = 3f).apply { sensitivity = 1f }
        engine.begin(one(), 0)
        engine.move(one(5f))
        engine.finish(80)
        engine.begin(one(20f), 180)
        engine.hold()
        engine.move(one(40f))
        engine.finish(600)
        assertEquals(listOf(1, 20, 0, 0), reports[reports.lastIndex - 1])
        assertEquals(listOf(0, 0, 0, 0), reports.last())
    }

    @Test fun distantSecondTouchDoesNotStartDrag() {
        gestures.begin(one(), 0)
        gestures.finish(80)
        gestures.flushPendingTap()
        reports.clear()
        gestures.begin(one(100f), 180)
        gestures.hold()
        gestures.move(one(120f))
        gestures.finish(600)
        assertEquals(listOf(listOf(0, 20, 0, 0)), reports)
    }

    @Test fun heldSecondTouchDoesNotDoubleClickWindowTitleBar() {
        gestures.begin(one(), 0)
        gestures.finish(80)
        assertTrue(reports.isEmpty())
        gestures.begin(one(), 180)
        gestures.hold()
        assertEquals(listOf(listOf(1, 0, 0, 0)), reports)
        gestures.move(one(30f))
        assertTrue(reports.all { it[0] == MouseReport.LEFT })
        gestures.finish(800)
        assertEquals(1, reports.count { it[0] == 0 })
        gestures.flushPendingTap()
        assertEquals(listOf(0, 0, 0, 0), reports.last())
    }

    @Test fun cancellationDiscardsPendingClick() {
        gestures.begin(one(), 0)
        gestures.finish(80)
        gestures.cancel()
        gestures.flushPendingTap()
        assertTrue(reports.isEmpty())
    }
}