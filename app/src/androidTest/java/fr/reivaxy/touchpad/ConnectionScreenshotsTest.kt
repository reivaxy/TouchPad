package fr.reivaxy.touchpad

import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.app.UiAutomation
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fr.reivaxy.touchpad.ui.theme.TouchPadTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.After
import org.junit.runner.RunWith

/** Documentation captures: real UI with deliberately synthetic, privacy-safe connection state. */
@RunWith(AndroidJUnit4::class)
class ConnectionScreenshotsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val laptop = Laptop("00:00:00:00:00:01", "My laptop")

    private fun show(state: BluetoothMouseState) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90)
        compose.runOnUiThread {
            compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        compose.runOnUiThread {
            WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
            WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)
                .hide(WindowInsetsCompat.Type.systemBars())
        }
        compose.setContent {
            TouchPadTheme(darkTheme = true, dynamicColor = false) {
                TouchpadScreen(
                    state = state, initialSpeed = 1.5f, initialNaturalScrolling = true,
                    onSpeedChanged = {}, onNaturalScrollingChanged = {}, onAllowBluetooth = {},
                    onEnableBluetooth = {}, onPair = {}, onSettings = {}, onConnect = {},
                    onDisconnect = {}, onRetry = {}, send = { _, _, _, _ -> }
                )
            }
        }
        compose.waitForIdle()
    }

    @After fun restoreRotation() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // Capture the actual view hierarchy, not the compositor's display-rotation animation.
        val bounds = compose.onRoot().fetchSemanticsNode().boundsInWindow
        lateinit var screenshot: Bitmap
        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            screenshot = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            decor.draw(Canvas(screenshot))
        }
        val image = Bitmap.createBitmap(screenshot, bounds.left.toInt(), bounds.top.toInt(),
            bounds.width.toInt(), bounds.height.toInt())
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "readme-screenshots")
        directory.mkdirs()
        File(directory, "$name.png").outputStream().use {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        image.recycle()
        if (image !== screenshot) screenshot.recycle()
    }

    @Test fun permission() {
        show(BluetoothMouseState(message = "Allow Bluetooth access to get started."))
        capture("01-bluetooth-permission")
    }

    @Test fun pairLaptop() {
        show(BluetoothMouseState(permissionGranted = true, enabled = true, registered = true,
            message = "Ready. Pair from your laptop, or select a paired device."))
        capture("02-pair-laptop")
    }

    @Test fun selectPairedLaptop() {
        show(BluetoothMouseState(permissionGranted = true, enabled = true, registered = true,
            devices = listOf(laptop), message = "Ready. Pair from your laptop, or select a paired device."))
        compose.onNodeWithText("Paired devices").performClick()
        compose.onNodeWithText("My laptop").performScrollTo()
        capture("03-paired-devices")
    }

    @Test fun connectedTouchpad() {
        show(BluetoothMouseState(permissionGranted = true, enabled = true, registered = true,
            devices = listOf(laptop), connected = laptop, message = "Connected to My laptop"))
        capture("04-connected-touchpad")
    }
}