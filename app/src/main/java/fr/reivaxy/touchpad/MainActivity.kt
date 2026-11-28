package fr.reivaxy.touchpad

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import fr.reivaxy.touchpad.ui.theme.TouchPadTheme

class MainActivity : ComponentActivity() {
    private lateinit var mouse: BluetoothMouseController
    private var bluetoothSetupInProgress = false
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        mouse.refresh()
    }
    private val enableBluetooth = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finishBluetoothSetup()
    }
    private val discoverable = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        finishBluetoothSetup()
        if (result.resultCode > 0) {
            mouse.showMessage("Phone is visible for ${result.resultCode} seconds. Select it in your laptop's Bluetooth settings.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // API 28+: allow the input surface to extend into landscape camera-cutout areas.
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        mouse = BluetoothMouseController(this)
        val preferences = getSharedPreferences("touchpad", MODE_PRIVATE)
        setContent {
            TouchPadTheme(darkTheme = true, dynamicColor = false) {
                DisposableEffect(mouse.state.connected != null) {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    if (mouse.state.connected != null) bars.hide(WindowInsetsCompat.Type.systemBars())
                    else bars.show(WindowInsetsCompat.Type.systemBars())
                    onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
                }
                TouchpadScreen(
                    state = mouse.state,
                    initialSpeed = preferences.getFloat("speed", 1.5f),
                    initialNaturalScrolling = preferences.getBoolean("naturalScrolling", true),
                    onSpeedChanged = { speed -> preferences.edit { putFloat("speed", speed) } },
                    onNaturalScrollingChanged = { natural -> preferences.edit { putBoolean("naturalScrolling", natural) } },
                    onAllowBluetooth = ::allowBluetooth,
                    onEnableBluetooth = {
                        launchBluetoothIntent { enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                    },
                    onPair = {
                        launchBluetoothIntent {
                            discoverable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
                            })
                        }
                    },
                    onSettings = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", packageName, null)))
                    },
                    onConnect = mouse::connect,
                    onDisconnect = mouse::disconnect,
                    onRetry = mouse::retry,
                    send = mouse::send
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        mouse.start()
    }

    override fun onResume() {
        super.onResume()
        mouse.refresh()
    }

    override fun onStop() {
        mouse.send(0, 0, 0, 0)
        // Do not tear down advertising while a system Bluetooth pairing prompt covers the app.
        // Android still automatically unregisters HID when the process is no longer foreground.
        if (!bluetoothSetupInProgress) mouse.stop()
        super.onStop()
    }

    override fun onDestroy() {
        mouse.stop()
        super.onDestroy()
    }

    private fun finishBluetoothSetup() {
        bluetoothSetupInProgress = false
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mouse.refresh()
        else mouse.stop()
    }

    private fun allowBluetooth() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE))
        } else mouse.refresh()
    }

    private fun launchBluetoothIntent(launch: () -> Unit) {
        try {
            bluetoothSetupInProgress = true
            launch()
        } catch (_: SecurityException) {
            bluetoothSetupInProgress = false
            mouse.showMessage("Allow Nearby devices permission before using Bluetooth.")
        } catch (_: android.content.ActivityNotFoundException) {
            bluetoothSetupInProgress = false
            mouse.showMessage("Bluetooth setup is not available on this device.")
        }
    }
}