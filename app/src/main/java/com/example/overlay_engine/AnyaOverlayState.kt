package com.example.overlay_engine

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.anya_companion.AnyaDragBehavior
import com.example.anya_companion.AnyaHitZone
import com.example.anya_companion.AnyaPoseKey
import com.example.anya_companion.AnyaTravelMode
import com.example.voice_engine.AnyaEmotion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

enum class OverlayDisplayMode(val label: String) {
    HIDDEN("Hidden"),
    FLOATING("Float"),
    PEEK_CAMERA("Camera Peek"),
    PEEK_LEFT("Peek Left"),
    PEEK_RIGHT("Peek Right"),
    COMPACT("Compact"),
}

sealed interface OverlayBuddyEvent {
    data class Hit(val zone: AnyaHitZone, val recentCount: Int) : OverlayBuddyEvent
    data object HeavyShake : OverlayBuddyEvent
    data object ExitCameraPeek : OverlayBuddyEvent
    data class TravelArrived(val commandId: Long, val targetX: Float, val targetY: Float, val label: String) : OverlayBuddyEvent
    data class TravelPatRetry(val mode: AnyaTravelMode, val label: String) : OverlayBuddyEvent
    data class VoiceCommand(val commandText: String, val rawTranscript: String) : OverlayBuddyEvent
    data class VoiceWakeParachute(val heardPhrase: String) : OverlayBuddyEvent
    data class VoiceApproval(
        val decision: com.example.agent_orchestrator.VoiceConfirmDecision,
        val rawTranscript: String,
    ) : OverlayBuddyEvent
}

data class OverlayTravelRequest(
    val id: Long,
    val targetX: Float,
    val targetY: Float,
    val targetLabel: String,
    val forcedMode: AnyaTravelMode? = null,
    val forceTripOnRock: Boolean = false,
    val forceRocketCrash: Boolean = false,
    val executeRealTapOnArrival: Boolean = true,
)

data class OverlayPreferences(
    val scale: Float = 1.0f,
    val opacity: Float = 0.96f,
    val edgeSnapEnabled: Boolean = false,
    val preferredLaunchMode: OverlayDisplayMode = OverlayDisplayMode.FLOATING,
)

data class OverlaySnapshot(
    val isServiceRunning: Boolean = false,
    val mode: OverlayDisplayMode = OverlayDisplayMode.HIDDEN,
    val pose: AnyaPoseKey = AnyaPoseKey.HAPPY,
    val emotion: AnyaEmotion = AnyaEmotion.HAPPY,
    val customSpritePaths: Map<AnyaPoseKey, String> = emptyMap(),
    val statusCaption: String = "",
    val speechBubbleText: String = "",
    val isCrying: Boolean = false,
    val isFainted: Boolean = false,
    val dragBehavior: AnyaDragBehavior = AnyaDragBehavior.IDLE,
    val travelMode: AnyaTravelMode = AnyaTravelMode.IDLE,
    val pausedForPat: Boolean = false,
    val isEmergencyStopped: Boolean = false,
    val isVoiceListening: Boolean = false,
    val lastVoiceTranscript: String = "",
    val scale: Float = 1.0f,
    val opacity: Float = 0.96f,
    val edgeSnapEnabled: Boolean = false,
    val quickMenuExpanded: Boolean = false,
    val lastError: String? = null,
)

/**
 * Shared state & event bus connecting the in-app ViewModels (Voice / Emotion / SKYDIVE / Buddy)
 * with the live WindowManager Foreground Service overlay.
 */
object AnyaOverlayStateBus {
    private val _state = MutableStateFlow(OverlaySnapshot())
    val state: StateFlow<OverlaySnapshot> = _state.asStateFlow()

    private val _events = MutableSharedFlow<OverlayBuddyEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<OverlayBuddyEvent> = _events.asSharedFlow()

    private val _travelRequests = MutableSharedFlow<OverlayTravelRequest>(extraBufferCapacity = 8)
    val travelRequests: SharedFlow<OverlayTravelRequest> = _travelRequests.asSharedFlow()

    private val _flightCommands = MutableSharedFlow<com.example.anya_companion.AnyaFlightCommand>(extraBufferCapacity = 4)
    val flightCommands: SharedFlow<com.example.anya_companion.AnyaFlightCommand> = _flightCommands.asSharedFlow()

    private val travelSeq = java.util.concurrent.atomic.AtomicLong(1L)

    @Volatile
    var isUiAttached: Boolean = false
        private set

    @Volatile
    var hasPendingVoiceApproval: Boolean = false
        private set

    fun setUiAttached(attached: Boolean) {
        isUiAttached = attached
    }

    fun setPendingVoiceApproval(pending: Boolean) {
        hasPendingVoiceApproval = pending
    }

    fun emitBuddyEvent(event: OverlayBuddyEvent) {
        _events.tryEmit(event)
    }

    fun requestFlightCommand(command: com.example.anya_companion.AnyaFlightCommand) {
        if (command != com.example.anya_companion.AnyaFlightCommand.NONE) {
            _flightCommands.tryEmit(command)
        }
    }

    fun requestTravelAndTap(
        targetX: Float,
        targetY: Float,
        targetLabel: String,
        forcedMode: AnyaTravelMode? = null,
        forceTripOnRock: Boolean = false,
        forceRocketCrash: Boolean = false,
        executeRealTapOnArrival: Boolean = true,
    ): Long {
        val id = travelSeq.getAndIncrement()
        _travelRequests.tryEmit(
            OverlayTravelRequest(
                id = id,
                targetX = targetX,
                targetY = targetY,
                targetLabel = targetLabel,
                forcedMode = forcedMode,
                forceTripOnRock = forceTripOnRock,
                forceRocketCrash = forceRocketCrash,
                executeRealTapOnArrival = executeRealTapOnArrival,
            )
        )
        return id
    }

    fun setTravelState(mode: AnyaTravelMode, pausedForPat: Boolean = false, bubbleText: String? = null) {
        _state.update {
            it.copy(
                travelMode = mode,
                pausedForPat = pausedForPat,
                speechBubbleText = bubbleText ?: it.speechBubbleText,
                isCrying = if (mode == AnyaTravelMode.ROCK_TRIP_CRYING) true else if (mode == AnyaTravelMode.IDLE) false else it.isCrying,
                isFainted = if (mode == AnyaTravelMode.ROCKET_CRASH) true else if (mode == AnyaTravelMode.IDLE) false else it.isFainted,
            )
        }
    }

    fun setServiceRunning(running: Boolean, initialMode: OverlayDisplayMode? = null) {
        _state.update {
            it.copy(
                isServiceRunning = running,
                mode = when {
                    !running -> OverlayDisplayMode.HIDDEN
                    initialMode != null && initialMode != OverlayDisplayMode.HIDDEN -> initialMode
                    it.mode == OverlayDisplayMode.HIDDEN -> OverlayDisplayMode.FLOATING
                    else -> it.mode
                },
                quickMenuExpanded = if (running) it.quickMenuExpanded else false,
                dragBehavior = if (running) it.dragBehavior else AnyaDragBehavior.IDLE,
                lastError = if (running) null else it.lastError,
            )
        }
    }

    fun setMode(mode: OverlayDisplayMode) {
        _state.update {
            it.copy(
                mode = mode,
                quickMenuExpanded = false,
                lastError = null,
            )
        }
    }

    fun toggleQuickMenu() {
        _state.update { it.copy(quickMenuExpanded = !it.quickMenuExpanded) }
    }

    fun setQuickMenuExpanded(expanded: Boolean) {
        _state.update { it.copy(quickMenuExpanded = expanded) }
    }

    fun updateCompanion(
        emotion: AnyaEmotion,
        pose: AnyaPoseKey = AnyaPoseKey.forEmotion(emotion),
        customSpritePaths: Map<AnyaPoseKey, String>? = null,
        caption: String? = null,
        speechBubbleText: String? = null,
        isCrying: Boolean? = null,
        isFainted: Boolean? = null,
    ) {
        _state.update {
            it.copy(
                emotion = emotion,
                pose = pose,
                customSpritePaths = customSpritePaths ?: it.customSpritePaths,
                statusCaption = caption ?: it.statusCaption,
                speechBubbleText = speechBubbleText ?: it.speechBubbleText,
                isCrying = isCrying ?: it.isCrying,
                isFainted = isFainted ?: it.isFainted,
            )
        }
    }

    fun setDragBehavior(behavior: AnyaDragBehavior, bubbleText: String? = null) {
        _state.update {
            it.copy(
                dragBehavior = behavior,
                speechBubbleText = bubbleText ?: it.speechBubbleText,
            )
        }
    }

    fun setEmergencyStopped(stopped: Boolean) {
        _state.update {
            it.copy(
                isEmergencyStopped = stopped,
                statusCaption = if (stopped) "STOP active" else "",
            )
        }
    }

    fun updateAppearance(
        scale: Float? = null,
        opacity: Float? = null,
        edgeSnapEnabled: Boolean? = null,
    ) {
        _state.update {
            it.copy(
                scale = (scale ?: it.scale).coerceIn(OverlayGeometryMath.MIN_SCALE, OverlayGeometryMath.MAX_SCALE),
                opacity = (opacity ?: it.opacity).coerceIn(OverlayGeometryMath.MIN_OPACITY, 1.0f),
                edgeSnapEnabled = edgeSnapEnabled ?: it.edgeSnapEnabled,
            )
        }
    }

    fun setVoiceListening(listening: Boolean) {
        _state.update { it.copy(isVoiceListening = listening) }
    }

    fun setLastVoiceTranscript(text: String) {
        _state.update { it.copy(lastVoiceTranscript = text.take(120)) }
    }

    fun setError(message: String?) {
        _state.update { it.copy(lastError = message) }
    }
}

/**
 * Pure-Kotlin overlay positioning, edge-snapping, and Peek Mode tuck calculations.
 */
object OverlayGeometryMath {
    const val MIN_SCALE = 0.70f
    const val MAX_SCALE = 1.40f
    const val MIN_OPACITY = 0.45f
    const val PEEK_TUCK_FRACTION = 0.34f

    fun computeBubbleSizePx(baseSizePx: Int, scale: Float, mode: OverlayDisplayMode): Int {
        val clampedScale = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val modeFactor = when (mode) {
            OverlayDisplayMode.COMPACT -> 0.62f
            OverlayDisplayMode.PEEK_CAMERA -> 0.96f
            OverlayDisplayMode.PEEK_LEFT, OverlayDisplayMode.PEEK_RIGHT -> 0.92f
            OverlayDisplayMode.FLOATING, OverlayDisplayMode.HIDDEN -> 1.0f
        }
        return (baseSizePx * clampedScale * modeFactor).roundToInt().coerceAtLeast(48)
    }

    /**
     * Computes top-center coordinates tucked directly beneath the front camera punch-hole cutout
     * using the actual DisplayCutout center X and bottom edge so Anya peeks dead-center from under
     * her blanket even when the overlay container is wider than the sprite (e.g. speech bubble).
     */
    fun computeCameraPeekPositionForCutout(
        screenWidthPx: Int,
        windowWidthPx: Int,
        bubbleHeightPx: Int,
        cutoutCenterXPx: Int,
        cutoutBottomPx: Int,
    ): Pair<Int, Int> {
        val effectiveW = windowWidthPx.coerceAtLeast(1)
        val rawX = cutoutCenterXPx - (effectiveW / 2)
        val maxX = (screenWidthPx - effectiveW).coerceAtLeast(0)
        val x = rawX.coerceIn(0, maxX)
        // Tuck the very top of Anya's sprite slightly under the bottom rim of the round camera hole
        // so her hair frames the round cutout and her eyes sit clearly visible right below it.
        val overlapPx = (bubbleHeightPx * 0.14f).roundToInt()
        val y = (cutoutBottomPx - overlapPx).coerceAtLeast(0)
        return x to y
    }

    /**
     * Fallback top-center camera peek calculation when explicit cutout rect bounds aren't provided.
     */
    fun computeCameraPeekPosition(
        screenWidthPx: Int,
        bubbleWidthPx: Int,
        topCutoutInsetPx: Int,
    ): Pair<Int, Int> = computeCameraPeekPositionForCutout(
        screenWidthPx = screenWidthPx,
        windowWidthPx = bubbleWidthPx,
        bubbleHeightPx = bubbleWidthPx,
        cutoutCenterXPx = screenWidthPx / 2,
        cutoutBottomPx = topCutoutInsetPx,
    )

    fun clampY(
        rawY: Int,
        screenHeightPx: Int,
        bubbleHeightPx: Int,
        topInsetPx: Int,
        bottomInsetPx: Int,
    ): Int {
        val minY = topInsetPx.coerceAtLeast(0)
        val maxY = (screenHeightPx - bottomInsetPx - bubbleHeightPx).coerceAtLeast(minY)
        return rawY.coerceIn(minY, maxY)
    }

    fun clampX(
        rawX: Int,
        screenWidthPx: Int,
        bubbleWidthPx: Int,
        edgeMarginPx: Int,
    ): Int {
        val minX = edgeMarginPx.coerceAtLeast(0)
        val maxX = (screenWidthPx - bubbleWidthPx - edgeMarginPx).coerceAtLeast(minX)
        return rawX.coerceIn(minX, maxX)
    }

    fun computeSnappedX(
        currentX: Int,
        screenWidthPx: Int,
        bubbleWidthPx: Int,
        edgeMarginPx: Int,
        peekMode: OverlayDisplayMode?,
    ): Pair<Int, Boolean> {
        val center = currentX + bubbleWidthPx / 2
        val isLeftSide = center < screenWidthPx / 2
        val tuckPx = (bubbleWidthPx * PEEK_TUCK_FRACTION).roundToInt()

        val targetX = when (peekMode) {
            OverlayDisplayMode.PEEK_LEFT -> -tuckPx
            OverlayDisplayMode.PEEK_RIGHT -> screenWidthPx - bubbleWidthPx + tuckPx
            else -> if (isLeftSide) {
                edgeMarginPx.coerceAtLeast(0)
            } else {
                (screenWidthPx - bubbleWidthPx - edgeMarginPx).coerceAtLeast(0)
            }
        }
        val onLeft = when (peekMode) {
            OverlayDisplayMode.PEEK_LEFT -> true
            OverlayDisplayMode.PEEK_RIGHT -> false
            else -> isLeftSide
        }
        return targetX to onLeft
    }

    fun shouldAutoPeekOnRelease(
        releasedX: Int,
        screenWidthPx: Int,
        bubbleWidthPx: Int,
        thresholdPx: Int,
    ): OverlayDisplayMode? = when {
        releasedX <= -thresholdPx -> OverlayDisplayMode.PEEK_LEFT
        releasedX + bubbleWidthPx >= screenWidthPx + thresholdPx -> OverlayDisplayMode.PEEK_RIGHT
        else -> null
    }
}

private val Context.overlayPrefsStore: DataStore<Preferences> by preferencesDataStore(
    name = "anya_overlay_prefs"
)

class OverlayPreferencesStore(private val context: Context) {
    private object Keys {
        val SCALE = floatPreferencesKey("overlay_scale")
        val OPACITY = floatPreferencesKey("overlay_opacity")
        val EDGE_SNAP = booleanPreferencesKey("overlay_edge_snap")
        val LAUNCH_MODE = stringPreferencesKey("overlay_launch_mode")
    }

    val prefsFlow: Flow<OverlayPreferences> = context.overlayPrefsStore.data.map { prefs ->
        val rawMode = prefs[Keys.LAUNCH_MODE]
        val mode = OverlayDisplayMode.entries.firstOrNull {
            it.name == rawMode && it != OverlayDisplayMode.HIDDEN
        } ?: OverlayDisplayMode.FLOATING
        OverlayPreferences(
            scale = (prefs[Keys.SCALE] ?: 1.0f).coerceIn(OverlayGeometryMath.MIN_SCALE, OverlayGeometryMath.MAX_SCALE),
            opacity = (prefs[Keys.OPACITY] ?: 0.96f).coerceIn(OverlayGeometryMath.MIN_OPACITY, 1.0f),
            edgeSnapEnabled = prefs[Keys.EDGE_SNAP] ?: false,
            preferredLaunchMode = mode,
        )
    }

    suspend fun save(prefs: OverlayPreferences) {
        context.overlayPrefsStore.edit { p ->
            p[Keys.SCALE] = prefs.scale.coerceIn(OverlayGeometryMath.MIN_SCALE, OverlayGeometryMath.MAX_SCALE)
            p[Keys.OPACITY] = prefs.opacity.coerceIn(OverlayGeometryMath.MIN_OPACITY, 1.0f)
            p[Keys.EDGE_SNAP] = prefs.edgeSnapEnabled
            p[Keys.LAUNCH_MODE] = prefs.preferredLaunchMode.name
        }
    }
}
