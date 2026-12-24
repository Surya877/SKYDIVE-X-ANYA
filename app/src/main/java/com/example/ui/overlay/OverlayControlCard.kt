package com.example.ui.overlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.overlay_engine.AnyaOverlayService
import com.example.overlay_engine.AnyaOverlayStateBus
import com.example.overlay_engine.OverlayDisplayMode
import com.example.overlay_engine.OverlayGeometryMath
import com.example.overlay_engine.OverlayPreferences
import com.example.overlay_engine.OverlayPreferencesStore
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.theme.SurfaceObsidian
import com.example.ui.voice.StatusChip
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun OverlayControlCard() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val overlayState by AnyaOverlayStateBus.state.collectAsStateWithLifecycle()
    val prefsStore = remember(context) { OverlayPreferencesStore(context.applicationContext) }

    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var showOverlayDisclosure by remember { mutableStateOf(false) }

    // Load saved appearance preferences once
    LaunchedEffect(prefsStore) {
        val saved = prefsStore.prefsFlow.first()
        AnyaOverlayStateBus.updateAppearance(
            scale = saved.scale,
            opacity = saved.opacity,
            edgeSnapEnabled = saved.edgeSnapEnabled,
        )
    }

    // Re-check permissions cleanly whenever user returns from Android Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
                hasNotificationPermission =
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPermission = granted
    }

    fun persistPrefs(
        scale: Float = overlayState.scale,
        opacity: Float = overlayState.opacity,
        edgeSnap: Boolean = overlayState.edgeSnapEnabled,
        launchMode: OverlayDisplayMode = if (overlayState.mode == OverlayDisplayMode.HIDDEN) {
            OverlayDisplayMode.FLOATING
        } else {
            overlayState.mode
        },
    ) {
        scope.launch {
            prefsStore.save(
                OverlayPreferences(
                    scale = scale,
                    opacity = opacity,
                    edgeSnapEnabled = edgeSnap,
                    preferredLaunchMode = launchMode,
                )
            )
        }
    }

    if (showOverlayDisclosure) {
        AlertDialog(
            onDismissRequest = { showOverlayDisclosure = false },
            title = { Text("Enable Floating Anya Overlay") },
            text = {
                Text(
                    "Allow \"Display over other apps\" so Anya can float gently over your screen, tuck into real Edge Peek Mode, and bounce to her voice. The overlay never steals keyboard focus or blocks underlying taps, and you can stop it instantly from the persistent notification."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayDisclosure = false
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        )
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                        }
                    },
                    modifier = Modifier.testTag("confirm_overlay_permission_button"),
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayDisclosure = false }) {
                    Text("Not Now")
                }
            },
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (overlayState.isServiceRunning) ElectricBlueGlow.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Layers,
                        contentDescription = null,
                        tint = ElectricBlueGlow,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "System Overlay & Peek Mode",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                StatusChip(
                    label = if (overlayState.isServiceRunning) overlayState.mode.label.uppercase() else "OFF",
                    accent = if (overlayState.isServiceRunning) EmeraldSpark else AmberSignal,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Runs Anya as a real draggable WindowManager overlay synced to live speech amplitude. Drag past a screen bezel to tuck into Edge Peek Mode.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Honest permission chips
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(
                    label = if (hasOverlayPermission) "OVERLAY OK" else "PERMISSION NEEDED",
                    accent = if (hasOverlayPermission) EmeraldSpark else AmberSignal,
                )
                StatusChip(
                    label = if (hasNotificationPermission) "NOTIF OK" else "NOTIF OPTIONAL",
                    accent = if (hasNotificationPermission) ElectricBlueGlow else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            overlayState.lastError?.let { err ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFF87171),
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("request_notifications_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Allow Persistent Notification Controls")
                }
            }

            Spacer(Modifier.height(10.dp))
            if (!hasOverlayPermission) {
                Button(
                    onClick = { showOverlayDisclosure = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("grant_overlay_permission_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Grant Display Over Other Apps")
                }
            } else {
                Button(
                    onClick = {
                        if (overlayState.isServiceRunning) {
                            AnyaOverlayService.stopOverlay(context)
                        } else {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            AnyaOverlayService.startOverlay(context, OverlayDisplayMode.FLOATING)
                            persistPrefs(launchMode = OverlayDisplayMode.FLOATING)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("toggle_overlay_service_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (overlayState.isServiceRunning) Color(0xFFDC2626) else ElectricBlueGlow,
                        contentColor = if (overlayState.isServiceRunning) Color.White else SurfaceObsidian,
                    ),
                ) {
                    Icon(
                        imageVector = if (overlayState.isServiceRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (overlayState.isServiceRunning) "Stop Floating Anya" else "Start Floating Anya",
                    )
                }

                Spacer(Modifier.height(10.dp))
                val modes = listOf(
                    OverlayDisplayMode.FLOATING,
                    OverlayDisplayMode.PEEK_CAMERA,
                    OverlayDisplayMode.PEEK_LEFT,
                    OverlayDisplayMode.PEEK_RIGHT,
                    OverlayDisplayMode.COMPACT,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(modes) { mode ->
                        val active = overlayState.isServiceRunning && overlayState.mode == mode
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    AnyaOverlayService.setOverlayMode(context, mode)
                                    persistPrefs(launchMode = mode)
                                }
                                .testTag("overlay_mode_${mode.name.lowercase(Locale.US)}"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) AnyaRose.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (active) AnyaRose else MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) AnyaRose else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                if (overlayState.isServiceRunning) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Try Travel FX (pat Anya if she trips or crashes!)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    val dm = context.resources.displayMetrics
                    val sw = dm.widthPixels.toFloat()
                    val sh = dm.heightPixels.toFloat()
                    val fxPreviews = listOf(
                        Triple("Walk", com.example.anya_companion.AnyaTravelMode.WALKING, Pair(sw * 0.28f, sh * 0.56f)),
                        Triple("Rock Trip", com.example.anya_companion.AnyaTravelMode.ROCK_TRIP_CRYING, Pair(sw * 0.72f, sh * 0.58f)),
                        Triple("Rocket", com.example.anya_companion.AnyaTravelMode.ROCKET_ASCENT, Pair(sw * 0.50f, sh * 0.18f)),
                        Triple("Crash!", com.example.anya_companion.AnyaTravelMode.ROCKET_CRASH, Pair(sw * 0.50f, sh * 0.18f)),
                        Triple("Parachute", com.example.anya_companion.AnyaTravelMode.PARACHUTE_DESCENT, Pair(sw * 0.52f, sh * 0.76f)),
                        Triple("Slide", com.example.anya_companion.AnyaTravelMode.SLIDE_DESCENT, Pair(sw * 0.76f, sh * 0.74f)),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        AnyaOverlayStateBus.requestFlightCommand(
                                            com.example.anya_companion.AnyaFlightCommand.PREPARE_FLIGHT
                                        )
                                    }
                                    .testTag("overlay_travel_fx_suit_up"),
                                shape = RoundedCornerShape(12.dp),
                                color = AnyaRose.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, AnyaRose.copy(alpha = 0.65f)),
                            ) {
                                Text(
                                    text = "Suit Up",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AnyaRose,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                        item {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        AnyaOverlayStateBus.requestFlightCommand(
                                            com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN
                                        )
                                    }
                                    .testTag("overlay_travel_fx_blast_off"),
                                shape = RoundedCornerShape(12.dp),
                                color = AmberSignal.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, AmberSignal.copy(alpha = 0.7f)),
                            ) {
                                Text(
                                    text = "3, 2, 1 Fly!",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AmberSignal,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                        items(fxPreviews) { (label, mode, target) ->
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        AnyaOverlayStateBus.requestTravelAndTap(
                                            targetX = target.first,
                                            targetY = target.second,
                                            targetLabel = label,
                                            forcedMode = when (mode) {
                                                com.example.anya_companion.AnyaTravelMode.ROCK_TRIP_CRYING ->
                                                    com.example.anya_companion.AnyaTravelMode.WALKING
                                                com.example.anya_companion.AnyaTravelMode.ROCKET_CRASH ->
                                                    com.example.anya_companion.AnyaTravelMode.ROCKET_ASCENT
                                                else -> mode
                                            },
                                            forceTripOnRock = mode == com.example.anya_companion.AnyaTravelMode.ROCK_TRIP_CRYING,
                                            forceRocketCrash = mode == com.example.anya_companion.AnyaTravelMode.ROCKET_CRASH,
                                            executeRealTapOnArrival = false,
                                        )
                                    }
                                    .testTag("overlay_travel_fx_${label.lowercase(Locale.US).replace(" ", "_").replace("!", "")}"),
                                shape = RoundedCornerShape(12.dp),
                                color = ElectricBlueGlow.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricBlueGlow,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Bubble Size", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${String.format(Locale.US, "%.2f", overlayState.scale)}×", style = MaterialTheme.typography.labelMedium, color = ElectricBlueGlow)
            }
            Slider(
                value = overlayState.scale,
                onValueChange = { next ->
                    AnyaOverlayStateBus.updateAppearance(scale = next)
                },
                onValueChangeFinished = { persistPrefs() },
                valueRange = OverlayGeometryMath.MIN_SCALE..OverlayGeometryMath.MAX_SCALE,
                colors = SliderDefaults.colors(thumbColor = ElectricBlueGlow, activeTrackColor = ElectricBlueGlow),
                modifier = Modifier.testTag("overlay_scale_slider"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Opacity", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${(overlayState.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = AnyaRose)
            }
            Slider(
                value = overlayState.opacity,
                onValueChange = { next ->
                    AnyaOverlayStateBus.updateAppearance(opacity = next)
                },
                onValueChangeFinished = { persistPrefs() },
                valueRange = OverlayGeometryMath.MIN_OPACITY..1.0f,
                colors = SliderDefaults.colors(thumbColor = AnyaRose, activeTrackColor = AnyaRose),
                modifier = Modifier.testTag("overlay_opacity_slider"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-snap to screen edge", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Dragging past an edge tucks Anya into Peek Mode",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = overlayState.edgeSnapEnabled,
                    onCheckedChange = { enabled ->
                        AnyaOverlayStateBus.updateAppearance(edgeSnapEnabled = enabled)
                        persistPrefs(edgeSnap = enabled)
                    },
                    modifier = Modifier.testTag("overlay_edge_snap_switch"),
                )
            }
        }
    }
}
