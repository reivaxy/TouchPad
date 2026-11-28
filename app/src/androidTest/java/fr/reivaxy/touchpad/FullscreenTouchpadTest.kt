package fr.reivaxy.touchpad

import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fr.reivaxy.touchpad.ui.theme.TouchPadTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FullscreenTouchpadTest {
    @get:Rule val compose = createComposeRule()
    private val reports = mutableListOf<List<Int>>()
    private var disconnected = false

    private fun showConnectedScreen() {
        compose.setContent {
            TouchPadTheme {
                TouchpadScreen(
                    state = BluetoothMouseState(permissionGranted = true, enabled = true,
                        registered = true, connected = Laptop("test", "Test laptop"),
                        message = "Connected to Test laptop"),
                    initialSpeed = 1f,
                    initialNaturalScrolling = true,
                    onSpeedChanged = {}, onNaturalScrollingChanged = {},
                    onAllowBluetooth = {}, onEnableBluetooth = {}, onPair = {}, onSettings = {},
                    onConnect = {}, onDisconnect = { disconnected = true }, onRetry = {},
                    send = { b, x, y, w -> reports.add(listOf(b, x, y, w)) }
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun connectedSurfaceFillsRootWithoutSettingsPanels() {
        showConnectedScreen()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val surface = compose.onNodeWithTag("connectedTouchpad").fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, surface.width, 1f)
        assertEquals(root.height, surface.height, 1f)
        compose.onNodeWithText("Pointer speed").assertDoesNotExist()
        compose.onNodeWithText("Pair laptop").assertDoesNotExist()
    }

    @Test fun tappingOnConnectionTextStillLeftClicks() {
        showConnectedScreen()
        compose.onNodeWithTag("connectedTouchpad").performTouchInput {
            // The canvas status label is centered near the top, not a separate hit-test layer.
            click(Offset(center.x, 30f * InstrumentationRegistry.getInstrumentation()
                .targetContext.resources.displayMetrics.density))
        }
        compose.waitUntil(timeoutMillis = 1_000) { reports.size == 2 }
        compose.runOnIdle {
            assertEquals(listOf(listOf(1, 0, 0, 0), listOf(0, 0, 0, 0)), reports)
        }
    }

    @Test fun screenHorizontalAndVerticalMovementKeepTheirAxes() {
        showConnectedScreen()
        compose.onNodeWithTag("connectedTouchpad").performTouchInput {
            swipe(center, center + Offset(100f, 0f), 300)
            advanceEventTime(400)
            swipe(center, center + Offset(0f, 100f), 300)
        }
        compose.runOnIdle {
            assertTrue(reports.any { it[1] > 0 && it[2] == 0 })
            assertTrue(reports.any { it[2] > 0 && it[1] == 0 })
            assertTrue(reports.all { it[0] == 0 && it[3] == 0 })
        }
    }

    @Test fun backDisconnectsInsteadOfLeavingTouchpad() {
        showConnectedScreen()
        Espresso.pressBack()
        compose.runOnIdle { assertTrue(disconnected) }
    }

    @Test fun doubleTapAndMoveHoldsLeftButtonUntilLiftWithRealisticTapSpacing() {
        showConnectedScreen()
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        compose.onNodeWithTag("connectedTouchpad").performTouchInput {
            val first = center - Offset(60f * density, 0f)
            down(first)
            advanceEventTime(50)
            moveTo(first + Offset(4f * density, 0f))
            up()
            advanceEventTime(100)
            val second = first + Offset(25f * density, 0f)
            down(second)
            advanceEventTime(40)
            moveTo(second + Offset(20f * density, 0f))
            advanceEventTime(40)
            moveTo(second + Offset(40f * density, 10f * density))
            up()
        }
        compose.runOnIdle {
            val heldMoves = reports.filter { it[0] == MouseReport.LEFT && (it[1] != 0 || it[2] != 0) }
            assertTrue("The second touch must send movement with the left button held", heldMoves.isNotEmpty())
            assertTrue(heldMoves.sumOf { it[1] } >= 39)
            // No click/release before the held movement: window title bars must see a single drag.
            val firstHeldMove = reports.indexOfFirst { it[0] == MouseReport.LEFT && it[1] != 0 }
            assertTrue(reports.take(firstHeldMove).none { it == listOf(0, 0, 0, 0) })
            assertEquals(listOf(0, 0, 0, 0), reports.last())
        }
    }

    @Test fun resizingDiscardsRemainingEventsFromCancelledGesture() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val events = mutableListOf<List<Int>>()
            val gestures = TouchpadGestures({ b, x, y, w -> events.add(listOf(b, x, y, w)) })
            val view = TouchpadView(InstrumentationRegistry.getInstrumentation().targetContext, gestures)
            view.layout(0, 0, 800, 400)
            val down = MotionEvent.obtain(100, 100, MotionEvent.ACTION_DOWN, 100f, 100f, 0)
            view.onTouchEvent(down)
            down.recycle()
            view.layout(0, 0, 900, 400)
            val up = MotionEvent.obtain(100, 150, MotionEvent.ACTION_UP, 100f, 100f, 0)
            view.onTouchEvent(up)
            up.recycle()
            assertTrue(events.isEmpty())
        }
    }
}