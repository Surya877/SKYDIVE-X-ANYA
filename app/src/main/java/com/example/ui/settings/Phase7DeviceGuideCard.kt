package com.example.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.accessibility_engine.SkydiveAccessibilityService
import com.example.core.DeviceReadinessAdvisor
import com.example.core.DeviceReadinessSnapshot
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.AnyaRose
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.EmeraldSpark
import com.example.ui.voice.StatusChip

@Composable
fun Phase7DeviceGuideCard(
    installedSherpaModels: Int,
    cachedNeuralClips: Int,
    onOpenTtsSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accessibilityConnected by SkydiveAccessibilityService.isConnected.collectAsStateWithLifecycle()

    var snapshot by remember(context, accessibilityConnected, installedSherpaModels, cachedNeuralClips) {
        mutableStateOf(readSnapshot(context, accessibilityConnected, installedSherpaModels, cachedNeuralClips))
    }

    DisposableEffect(lifecycleOwner, context, accessibilityConnected, installedSherpaModels, cachedNeuralClips) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                snapshot = readSnapshot(context, accessibilityConnected, installedSherpaModels, cachedNeuralClips)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val tips = remember(snapshot.manufacturer, snapshot.sdkInt) {
        DeviceReadinessAdvisor.buildTips(snapshot.manufacturer, snapshot.sdkInt)
    }
    val checklist = remember { DeviceReadinessAdvisor.buildAcceptanceChecklist() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Live Hardware & Permission Readiness Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (snapshot.isReadyForFullExperience) EmeraldSpark.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
            ),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            imageVector = Icons.Outlined.PhoneAndroid,
                            contentDescription = null,
                            tint = ElectricBlueGlow,
                            modifier = Modifier.size(18.dp),
                        )
                        Text("Device Readiness Check", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusChip(
                        label = "${snapshot.passedCoreChecks}/${snapshot.totalCoreChecks} CORE OK",
                        accent = if (snapshot.isReadyForFullExperience) EmeraldSpark else AmberSignal,
                    )
                }
                Text(
                    text = "${snapshot.manufacturer} ${snapshot.model} · Android ${snapshot.androidRelease} (API ${snapshot.sdkInt}) · ${if (snapshot.isOnline) "Online" else "Offline"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlueGlow,
                )
                ReadinessRow("Display over other apps (Overlay)", snapshot.overlayGranted, "Required for Floating Anya & Camera Blanket Peek")
                ReadinessRow("ANYADIVE Accessibility Service", snapshot.accessibilityConnected, "Required for taps, YouTube video click & title reading")
                ReadinessRow("Notifications permission", snapshot.notificationsGranted, "Controls Float / Peek / Stop from shade")
                ReadinessRow("Battery unrestricted", snapshot.batteryUnrestricted, "Prevents background overlay kill on Vivo T4 5G & OEMs")
                ReadinessRow(
                    "Offline voice assets",
                    snapshot.installedSherpaModels > 0 || snapshot.cachedNeuralClips > 0,
                    "${snapshot.installedSherpaModels} sherpa-onnx model(s) · ${snapshot.cachedNeuralClips} cached neural clip(s)",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { openAppDetails(context) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("phase7_open_app_info_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("App Info")
                    }
                    OutlinedButton(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("phase7_open_a11y_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Accessibility")
                    }
                }
                OutlinedButton(
                    onClick = onOpenTtsSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("phase7_open_tts_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Android TTS Settings")
                }
            }
        }

        // Vivo T4 5G & Android 16 Setup Guide
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BatteryChargingFull,
                        contentDescription = null,
                        tint = AnyaRose,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Vivo T4 5G & Android 16 Setup Guide", style = MaterialTheme.typography.titleMedium)
                }
                tips.forEach { tip ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(tip.title, style = MaterialTheme.typography.titleSmall, color = ElectricBlueGlow)
                            Text(tip.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Final Real-Device Acceptance Checklist
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, EmeraldSpark.copy(alpha = 0.35f)),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RocketLaunch,
                        contentDescription = null,
                        tint = EmeraldSpark,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("Phase 7 Real-Device Test Checklist", style = MaterialTheme.typography.titleMedium)
                }
                checklist.forEachIndexed { index, item ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "${index + 1}.",
                            style = MaterialTheme.typography.labelMedium,
                            color = AnyaRose,
                        )
                        Text(
                            text = item,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = "Persistence honesty: Uses Room + DataStore locally (no sign-in required) and Firebase AI Logic + App Check for cloud AI/TTS. Firestore cloud sync is not enabled in this build.",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberSignal,
                )
            }
        }
    }
}

@Composable
private fun ReadinessRow(
    label: String,
    ok: Boolean,
    detail: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
            contentDescription = if (ok) "Ready" else "Action recommended",
            tint = if (ok) EmeraldSpark else AmberSignal,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun readSnapshot(
    context: Context,
    accessibilityConnected: Boolean,
    installedSherpaModels: Int,
    cachedNeuralClips: Int,
): DeviceReadinessSnapshot {
    val overlayOk = Settings.canDrawOverlays(context)
    val notifOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val pm = context.getSystemService(PowerManager::class.java)
    val batteryOk = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val activeCaps = cm?.getNetworkCapabilities(cm.activeNetwork)
    val online = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    return DeviceReadinessSnapshot(
        overlayGranted = overlayOk,
        accessibilityConnected = accessibilityConnected,
        notificationsGranted = notifOk,
        batteryUnrestricted = batteryOk,
        isOnline = online,
        installedSherpaModels = installedSherpaModels,
        cachedNeuralClips = cachedNeuralClips,
        manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "Android" },
        model = Build.MODEL.orEmpty().ifBlank { "Device" },
        androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "?" },
        sdkInt = Build.VERSION.SDK_INT,
    )
}

private fun openAppDetails(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}"),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
