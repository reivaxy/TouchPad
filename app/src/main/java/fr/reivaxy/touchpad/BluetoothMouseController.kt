package fr.reivaxy.touchpad

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

data class Laptop(val address: String, val name: String)

data class BluetoothMouseState(
    val supported: Boolean = true,
    val permissionGranted: Boolean = false,
    val enabled: Boolean = false,
    val registered: Boolean = false,
    val devices: List<Laptop> = emptyList(),
    val connected: Laptop? = null,
    val connecting: Boolean = false,
    val message: String = "Allow Bluetooth access to get started."
)

/** All calls and callbacks run on the main thread; lifecycle bounds HID registration. */
@SuppressLint("MissingPermission") // Checked at every public entry point and in guarded().
class BluetoothMouseController(private val context: Context) {
    var state by mutableStateOf(BluetoothMouseState())
        private set
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var pendingHost: BluetoothDevice? = null
    private var active = false
    private var receiverRegistered = false
    private var requestingProxy = false
    private var registering = false
    private var generation = 0
    private var buttons = 0
    private var bootProtocol = false

    private val connectionTimeout = Runnable {
        val pending = pendingHost
        pendingHost = null
        if (pending != null && host == null) {
            guarded { hid?.disconnect(pending) }
            state = state.copy(connecting = false,
                message = "Connection timed out. Try connecting from the laptop's Bluetooth settings.")
        }
    }
    private val profileTimeout = Runnable {
        if (active && !state.registered && state.enabled) {
            registering = false
            state = state.copy(message = "Bluetooth mouse service did not become ready. Retry, or check whether this phone supports Bluetooth HID Device.")
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_OFF) {
                    closeProfile()
                    state = state.copy(enabled = false, registered = false, connected = null,
                        connecting = false, message = "Turn on Bluetooth to connect.")
                } else if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) {
                    refresh()
                }
            } else {
                refreshDevices()
            }
        }
    }

    fun hasPermissions(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED

    fun start() {
        active = true
        refresh()
    }

    fun refresh() {
        if (!active) return
        val permitted = hasPermissions()
        state = state.copy(supported = adapter != null, permissionGranted = permitted)
        if (adapter == null) {
            state = state.copy(message = "This device has no Bluetooth adapter.")
            return
        }
        if (!permitted) {
            state = state.copy(registered = false, connected = null,
                message = "Nearby devices permission is required. Allow Bluetooth access, or enable it in Android app settings.")
            return
        }
        guarded {
            if (!receiverRegistered) {
                ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
                    addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                    addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                }, ContextCompat.RECEIVER_EXPORTED) // Bluetooth broadcasts originate from privileged system apps.
                receiverRegistered = true
            }
            state = state.copy(enabled = adapter.isEnabled)
            if (!state.enabled) {
                state = state.copy(message = "Turn on Bluetooth to connect.")
                return@guarded
            }
            refreshDevices()
            if (hid == null && !requestingProxy) requestProfile()
            else if (hid != null && !state.registered && !registering) registerApp(generation)
        }
    }

    private fun requestProfile() {
        val token = ++generation
        requestingProxy = true
        state = state.copy(message = "Starting Bluetooth mouse service…")
        handler.postDelayed(profileTimeout, 10_000)
        val accepted = adapter?.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (!active || token != generation) {
                    adapter?.closeProfileProxy(profile, proxy)
                    return
                }
                requestingProxy = false
                hid = proxy as BluetoothHidDevice
                guarded { registerApp(token) }
            }

            override fun onServiceDisconnected(profile: Int) {
                if (token != generation) return
                hid = null
                host = null
                pendingHost = null
                registering = false
                buttons = 0
                state = state.copy(registered = false, connected = null, connecting = false,
                    message = "Bluetooth mouse service disconnected. Tap Retry to restart it.")
            }
        }, BluetoothProfile.HID_DEVICE) == true
        if (!accepted) {
            requestingProxy = false
            handler.removeCallbacks(profileTimeout)
            state = state.copy(message = "Bluetooth HID Device is unavailable on this phone.")
        }
    }

    private fun registerApp(token: Int) {
        registering = true
        handler.removeCallbacks(profileTimeout)
        handler.postDelayed(profileTimeout, 10_000)
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "TouchPad", "Android Bluetooth touchpad", "TouchPad",
            BluetoothHidDevice.SUBCLASS1_MOUSE, MouseReport.descriptor
        )
        // Best-effort L2CAP request: 800 bytes/s, small burst, 8 ms desired latency (microseconds).
        // This is advisory; firmware/host control the actual Bluetooth scheduling.
        val outQos = BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
            800, 9, 0, 8_000, BluetoothHidDeviceAppQosSettings.MAX
        )
        val accepted = hid?.registerApp(sdp, null, outQos, ContextCompat.getMainExecutor(context),
            object : BluetoothHidDevice.Callback() {
                private fun current() = active && token == generation && hasPermissions()

                override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                    if (!current()) return
                    registering = false
                    handler.removeCallbacks(profileTimeout)
                    state = state.copy(registered = registered,
                        message = if (registered) "Ready. Pair from your laptop, or select a paired device."
                        else "Mouse registration ended. Tap Retry. Keep TouchPad open while using it.")
                    if (!registered) {
                        host = null
                        pendingHost = null
                        buttons = 0
                        state = state.copy(connected = null, connecting = false)
                    } else guarded {
                        hid?.connectedDevices?.firstOrNull()?.let { connected(it) }
                    }
                }

                override fun onConnectionStateChanged(device: BluetoothDevice, newState: Int) {
                    if (!current()) return
                    guarded {
                        when (newState) {
                            BluetoothProfile.STATE_CONNECTED -> connected(device)
                            BluetoothProfile.STATE_CONNECTING -> {
                                pendingHost = device
                                state = state.copy(connecting = true, message = "Connecting to ${device.name ?: "laptop"}…")
                                handler.removeCallbacks(connectionTimeout)
                                handler.postDelayed(connectionTimeout, 15_000)
                            }
                            BluetoothProfile.STATE_DISCONNECTED -> {
                                if (host == device || pendingHost == device) {
                                    handler.removeCallbacks(connectionTimeout)
                                    host = null
                                    pendingHost = null
                                    buttons = 0
                                    bootProtocol = false
                                    state = state.copy(connected = null, connecting = false,
                                        message = "Disconnected. Select your laptop to reconnect.")
                                }
                            }
                        }
                        refreshDevices()
                    }
                }

                override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
                    if (!current()) return
                    guarded {
                        if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && id.toInt() == 0) {
                            hid?.replyReport(device, type, id, MouseReport.encode(buttons, boot = bootProtocol))
                        } else hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                    }
                }

                override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
                    if (current() && device == host) {
                        bootProtocol = protocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE
                        send(0, 0, 0, 0)
                    }
                }

                override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
                    if (current()) guarded {
                        hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
                    }
                }

                override fun onVirtualCableUnplug(device: BluetoothDevice) {
                    if (!current()) return
                    host = null
                    pendingHost = null
                    buttons = 0
                    state = state.copy(connected = null, connecting = false,
                        message = "Laptop removed the mouse. Pair again from Bluetooth settings.")
                }
            }) == true
        if (!accepted) {
            registering = false
            handler.removeCallbacks(profileTimeout)
            state = state.copy(message = "Cannot register as a Bluetooth mouse. Another HID app may be active, or this phone may not support HID Device.")
        }
    }

    private fun connected(device: BluetoothDevice) {
        handler.removeCallbacks(connectionTimeout)
        host = device
        pendingHost = null
        bootProtocol = false
        buttons = 0
        val laptop = Laptop(device.address, device.name ?: "Paired laptop")
        state = state.copy(connected = laptop, connecting = false, message = "Connected to ${laptop.name}")
        send(0, 0, 0, 0)
    }

    private fun refreshDevices() {
        if (!hasPermissions()) return
        guarded {
            state = state.copy(devices = adapter?.bondedDevices.orEmpty()
                .map { Laptop(it.address, it.name ?: "Unnamed device") }.sortedBy { it.name.lowercase() })
        }
    }

    fun connect(address: String) {
        if (!state.registered || state.connecting || host != null) return
        guarded {
            val device = adapter?.bondedDevices?.firstOrNull { it.address == address } ?: return@guarded
            pendingHost = device
            if (hid?.connect(device) == true) {
                state = state.copy(connecting = true, message = "Connecting to ${device.name ?: "laptop"}…")
                handler.removeCallbacks(connectionTimeout)
                handler.postDelayed(connectionTimeout, 15_000)
            } else {
                pendingHost = null
                state = state.copy(message = "Connection rejected. Try connecting from the laptop's Bluetooth settings.")
            }
        }
    }

    fun disconnect() {
        guarded {
            send(0, 0, 0, 0)
            val device = host ?: pendingHost ?: return@guarded
            if (hid?.disconnect(device) != true) {
                state = state.copy(message = "Could not disconnect. Turn off Bluetooth on the laptop if necessary.")
            }
        }
    }

    fun send(buttons: Int, x: Int, y: Int, wheel: Int) {
        val device = host ?: return
        if (!active || !state.registered) return
        guarded {
            this.buttons = buttons
            // Avoid building a List and allocating all split reports ahead of every input event.
            var remainingX = x
            var remainingY = y
            var remainingWheel = if (bootProtocol) 0 else wheel
            do {
                val dx = remainingX.coerceIn(-127, 127)
                val dy = remainingY.coerceIn(-127, 127)
                val dw = remainingWheel.coerceIn(-127, 127)
                val report = MouseReport.encode(buttons, dx, dy, dw, bootProtocol)
                if (hid?.sendReport(device, 0, report) != true) {
                    this.buttons = 0
                    hid?.sendReport(device, 0, MouseReport.encode(0, boot = bootProtocol))
                    state = state.copy(message = "Mouse report could not be sent. Reconnect if the pointer is not responding.")
                    break
                }
                remainingX -= dx
                remainingY -= dy
                remainingWheel -= dw
            } while (remainingX != 0 || remainingY != 0 || remainingWheel != 0)
        }
    }

    fun showMessage(message: String) {
        state = state.copy(message = message)
    }

    fun retry() {
        if (state.registered || registering) return
        // A live proxy can register again without racing an asynchronous unregister/register pair.
        if (hid == null) closeProfile()
        refresh()
    }

    fun stop() {
        closeProfile()
        active = false
        if (receiverRegistered) {
            context.unregisterReceiver(receiver)
            receiverRegistered = false
        }
        state = state.copy(registered = false, connected = null, connecting = false)
    }

    private fun closeProfile() {
        send(0, 0, 0, 0)
        ++generation // Ignore callbacks from a previous registration or activity lifecycle.
        handler.removeCallbacks(connectionTimeout)
        handler.removeCallbacks(profileTimeout)
        guarded { hid?.unregisterApp() }
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        hid = null
        host = null
        pendingHost = null
        requestingProxy = false
        registering = false
        buttons = 0
        bootProtocol = false
        state = state.copy(registered = false, connected = null, connecting = false)
    }

    private inline fun guarded(block: () -> Unit) {
        if (!hasPermissions()) return
        try {
            block()
        } catch (_: SecurityException) {
            state = state.copy(permissionGranted = false, registered = false, connected = null,
                message = "Bluetooth permission was revoked. Allow Nearby devices in Android app settings.")
        } catch (_: IllegalStateException) {
            state = state.copy(message = "Bluetooth is unavailable. Turn it on and tap Retry.")
        }
    }
}