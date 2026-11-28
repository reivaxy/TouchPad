package fr.reivaxy.touchpad

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Locale

@Composable
fun TouchpadScreen(
    state: BluetoothMouseState,
    initialSpeed: Float,
    initialNaturalScrolling: Boolean,
    onSpeedChanged: (Float) -> Unit,
    onNaturalScrollingChanged: (Boolean) -> Unit,
    onAllowBluetooth: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onPair: () -> Unit,
    onSettings: () -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onRetry: () -> Unit,
    send: (Int, Int, Int, Int) -> Unit
) {
    var speed by rememberSaveable { mutableFloatStateOf(initialSpeed.coerceIn(0.5f, 3f)) }
    var naturalScrolling by rememberSaveable { mutableStateOf(initialNaturalScrolling) }
    var showDevices by rememberSaveable { mutableStateOf(false) }
    val currentSend by rememberUpdatedState(send)
    val context = LocalContext.current
    val gestures = remember {
        TouchpadGestures(
            { b, x, y, w -> currentSend(b, x, y, w) },
            touchSlop = TouchpadView.touchSlopDp(context),
            doubleTapSlop = TouchpadView.doubleTapSlopDp(context),
            movementSlop = TouchpadView.touchSlopDp(context).coerceAtMost(3f)
        )
    }
    gestures.sensitivity = speed
    gestures.naturalScrolling = naturalScrolling
    DisposableEffect(state.connected?.address) {
        gestures.cancel()
        onDispose { gestures.cancel() }
    }
    val connected = state.connected != null
    if (connected) {
        BackHandler {
            gestures.cancel()
            onDisconnect()
        }
        // No Scaffold, padding, scroll container, or interactive overlay in connected mode.
        // Native View coordinates already follow landscape: X is left/right, Y is up/down.
        AndroidView(
            factory = { TouchpadView(it, gestures) },
            update = {
                it.isEnabled = true
                it.connectionText = state.message
                it.fullscreen = true
            },
            modifier = Modifier.fillMaxSize().background(Color(0xFF121D2E)).testTag("connectedTouchpad")
        )
        return
    }
    val heightDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val padHeight = (heightDp.value * 0.40f).coerceIn(240f, 480f).dp

    Scaffold(containerColor = Color(0xFF0B1220)) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("TouchPad", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                    Text("YOUR PHONE. YOUR POINTER.", style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF85A3C7))
                }
                Surface(shape = RoundedCornerShape(50), color = Color(0xFF18263B)) {
                    Text("BLUETOOTH", Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelSmall, color = Color(0xFF8BC1FF))
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF152238)),
                shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(9.dp).background(
                            if (connected) Color(0xFF67DDB0) else Color(0xFFF6C76D), CircleShape))
                        Text(if (connected) state.connected?.name.orEmpty() else "Laptop connection",
                            style = MaterialTheme.typography.titleMedium)
                    }
                    Text(state.message, style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFB7C9E2))
                    when {
                        !state.supported -> Text("A Bluetooth-capable Android phone is required.")
                        !state.permissionGranted -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onAllowBluetooth) { Text("Allow Bluetooth") }
                            TextButton(onClick = onSettings) { Text("App settings") }
                        }
                        !state.enabled -> Button(onClick = onEnableBluetooth) { Text("Turn on Bluetooth") }
                        connected -> OutlinedButton(onClick = {
                            gestures.cancel()
                            onDisconnect()
                        }) { Text("Disconnect") }
                        state.registered -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onPair, enabled = !state.connecting) { Text("Pair laptop") }
                                TextButton(onClick = { showDevices = !showDevices }) {
                                    Text(if (showDevices) "Hide devices" else "Paired devices")
                                }
                            }
                            Text("On Windows: Settings → Bluetooth & devices → Add device.\nOn Mac: System Settings → Bluetooth. Select your phone and confirm pairing.",
                                style = MaterialTheme.typography.bodySmall, color = Color(0xFF91AACB))
                            if (showDevices) {
                                if (state.devices.isEmpty()) Text("No paired devices yet. Pair from your laptop first.")
                                state.devices.forEach { device ->
                                    OutlinedButton(onClick = { onConnect(device.address) },
                                        enabled = !state.connecting, modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.weight(1f)) {
                                            Text(device.name)
                                            Text(device.address, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Text("Connect")
                                    }
                                }
                            }
                        }
                        else -> TextButton(onClick = onRetry) { Text("Retry mouse service") }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("TOUCH SURFACE", style = MaterialTheme.typography.labelMedium, color = Color(0xFF85A3C7))
                    Text(if (connected) "● LIVE" else "○ OFFLINE", style = MaterialTheme.typography.labelMedium,
                        color = if (connected) Color(0xFF67DDB0) else Color(0xFF85A3C7))
                }
                AndroidView(
                    factory = { TouchpadView(it, gestures) },
                    update = { it.isEnabled = connected },
                    modifier = Modifier.fillMaxWidth().height(padHeight).clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF121D2E))
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        gestures.cancel()
                        send(MouseReport.LEFT, 0, 0, 0)
                        send(0, 0, 0, 0)
                    }, enabled = connected, modifier = Modifier.weight(1f)) { Text("Left click") }
                    OutlinedButton(onClick = {
                        gestures.cancel()
                        send(MouseReport.RIGHT, 0, 0, 0)
                        send(0, 0, 0, 0)
                    }, enabled = connected, modifier = Modifier.weight(1f)) { Text("Right click") }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF152238)),
                shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Pointer speed", style = MaterialTheme.typography.titleSmall)
                        Text(String.format(Locale.getDefault(), "%.1f×", speed), color = Color(0xFF8BC1FF))
                    }
                    Slider(value = speed, onValueChange = {
                        speed = it
                        onSpeedChanged(it)
                    }, valueRange = 0.5f..3f)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Natural scrolling")
                        Switch(checked = naturalScrolling, onCheckedChange = {
                            naturalScrolling = it
                            onNaturalScrollingChanged(it)
                        })
                    }
                }
            }
            Text("One finger · Move / tap to click\nTwo fingers · Scroll / tap for right click\nDouble tap + hold · Drag; lift to release",
                style = MaterialTheme.typography.bodySmall, color = Color(0xFF91AACB))
            Text("Keep this app open while using it. No laptop software needed. Bluetooth HID Device support depends on your phone's firmware.",
                style = MaterialTheme.typography.bodySmall, color = Color(0xFF718AAA))
        }
    }
}