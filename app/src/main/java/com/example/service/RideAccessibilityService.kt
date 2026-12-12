package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.BuildConfig
import com.example.data.AppDatabase
import com.example.data.CoPilotRepository
import com.example.data.EngineMode
import com.example.data.GigPlatform
import com.example.data.RideLogEntity
import com.example.data.RideResultState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class DiagnosticSnapshot(
    val serviceConnected: Boolean = false,
    val engineRunning: Boolean = false,
    val detectedPackage: String = "",
    val recognizedPlatform: String = "",
    val lastEventReceived: Boolean = false,
    val lastEventType: String = "",
    val lastEventTimeMillis: Long = 0L,
    val scanStarted: Boolean = false,
    val fareFound: Boolean? = null,
    val parsedFareRupees: Int? = null,
    val configuredMinFare: Int = CoPilotRepository.DEFAULT_MIN_PAYOUT,
    val fareEligibility: String = "Not scanned",
    val acceptButtonFound: Boolean? = null,
    val acceptButtonLabel: String = "",
    val acceptButtonDetails: String = "",
    val autoAcceptEnabled: Boolean = CoPilotRepository.DEFAULT_AUTO_ACCEPT_ENABLED,
    val actionResult: String = OfferActionResult.NO_ACTION.label,
    val lastReason: String = "",
    val stageLatencySummary: String = "—",
    val totalLatencyMs: Long? = null
)

private data class Rules(
    val minFare: Int = CoPilotRepository.DEFAULT_MIN_PAYOUT,
    val voiceEnabled: Boolean = true,
    val autoAcceptEnabled: Boolean = CoPilotRepository.DEFAULT_AUTO_ACCEPT_ENABLED,
    val mode: EngineMode = EngineMode.TURBO_AUTO_ACCEPT
)

private class ScreenScan(
    val lines: List<String>,
    val acceptNode: AccessibilityNodeInfo?,
    val acceptLabel: String,
    val acceptClassName: String,
    val acceptClickable: Boolean,
    val acceptBounds: Rect?,
    val acceptIdentifiedAtMs: Long,
    val swipe: Boolean,
    val visitedNodes: Int
)

class RideAccessibilityService : AccessibilityService() {

    private val workerDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            r.run()
        }.apply { name = "ride-scan" }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + workerDispatcher)
    private val postActionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var voiceAnnouncer: VoiceAnnouncer? = null
    private lateinit var prefs: SharedPreferences

    @Volatile private var rules = Rules()
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        rules = loadRules()
        if (key == CoPilotRepository.KEY_ENGINE_RUNNING ||
            key == CoPilotRepository.KEY_SELECTED_PACKAGE_NAMES ||
            key == CoPilotRepository.KEY_AUTO_ACCEPT_ENABLED ||
            key == CoPilotRepository.KEY_MIN_PAYOUT
        ) {
            syncConfigFromPrefs(applicationContext)
        }
    }

    private val scanInFlight = AtomicBoolean(false)
    @Volatile private var pendingPkg: String? = null
    @Volatile private var pendingEventElapsedMs: Long = 0L
    @Volatile private var lastScanStartMs = 0L
    private var trailingPkg: String? = null
    private var trailingEventElapsedMs: Long = 0L
    private val trailingScan = Runnable {
        trailingPkg?.let { p ->
            requestScan(p, trailingEventElapsedMs)
        }
    }

    @Volatile private var activeOfferFingerprint: String? = null
    @Volatile private var pendingAccept: PendingAcceptAttempt? = null
    @Volatile private var lastDumpAtMs = 0L

    private data class PendingAcceptAttempt(
        val pkg: String,
        val platform: GigPlatform,
        val fareRupees: Int,
        val fingerprint: String,
        val sentElapsedMs: Long,
        val baseLatencySummary: String,
        @Volatile var rowId: Long = 0L,
        @Volatile var resolved: Boolean = false
    )

    private enum class ClickDispatchStatus {
        SENT,
        EXPIRED,
        FAILED
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        isServiceActive = true
        _serviceRunning.value = true
        prefs = applicationContext.getSharedPreferences(CoPilotRepository.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        rules = loadRules()
        voiceAnnouncer = VoiceAnnouncer(applicationContext)
        syncConfigFromPrefs(applicationContext)
        _diagnostics.update {
            it.copy(
                serviceConnected = true,
                engineRunning = isEngineRunning,
                configuredMinFare = liveMinFareOverride ?: rules.minFare,
                autoAcceptEnabled = isAutoAcceptAllowed()
            )
        }
        Log.i(
            TAG,
            "Accessibility service connected | engineRunning=$isEngineRunning | autoAcceptEnabled=${isAutoAcceptAllowed()} | diagnosticMode=${BuildConfig.DEBUG} | activePackages=$activePackageNames"
        )
    }

    // ---------------------------------------------------------------- events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        val eventElapsedMs = SystemClock.elapsedRealtime()
        val pkg = e.packageName?.toString()?.trim() ?: return
        if (pkg !in activePackageNames) return
        val recognized = GigPlatform.fromPackageName(pkg) ?: return
        val eventType = e.eventType

        if (!isEngineRunning) {
            val eventName = AccessibilityEvent.eventTypeToString(eventType)
            val nowWallMs = System.currentTimeMillis()
            _diagnostics.update { current ->
                current.copy(
                    serviceConnected = isServiceActive,
                    engineRunning = false,
                    detectedPackage = pkg,
                    recognizedPlatform = recognized.displayName,
                    lastEventReceived = true,
                    lastEventType = eventName,
                    lastEventTimeMillis = nowWallMs,
                    scanStarted = false,
                    actionResult = OfferActionResult.NO_ACTION.label,
                    lastReason = "Engine is stopped"
                )
            }
            return
        }

        // Prioritize window state transitions immediately with 0ms delay so incoming ride overlays
        // are evaluated right away; lightly coalesce rapid content updates.
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            mainHandler.removeCallbacks(trailingScan)
            trailingPkg = null
            requestScan(pkg, eventElapsedMs)
        } else {
            val nowUptime = SystemClock.uptimeMillis()
            if (nowUptime - lastScanStartMs >= MIN_CONTENT_SCAN_GAP_MS) {
                requestScan(pkg, eventElapsedMs)
            } else {
                trailingPkg = pkg
                trailingEventElapsedMs = eventElapsedMs
                mainHandler.removeCallbacks(trailingScan)
                mainHandler.postDelayed(trailingScan, MIN_CONTENT_SCAN_GAP_MS)
            }
        }

        val eventName = AccessibilityEvent.eventTypeToString(eventType)
        val nowWallMs = System.currentTimeMillis()
        _diagnostics.update { current ->
            current.copy(
                serviceConnected = isServiceActive,
                engineRunning = isEngineRunning,
                detectedPackage = pkg,
                recognizedPlatform = recognized.displayName,
                lastEventReceived = true,
                lastEventType = eventName,
                lastEventTimeMillis = nowWallMs
            )
        }
    }

    private fun activeWindowPackageName(): String {
        val windowList = runCatching { windows }.getOrNull()
        val activeFromWindows = windowList?.firstOrNull { it.isActive }?.root?.let { r ->
            try {
                r.packageName?.toString()?.trim().orEmpty()
            } finally {
                recycleCompat(r)
            }
        }
        if (!activeFromWindows.isNullOrBlank()) return activeFromWindows

        val active = rootInActiveWindow ?: return ""
        return try {
            active.packageName?.toString()?.trim().orEmpty()
        } finally {
            recycleCompat(active)
        }
    }

    private fun isForegroundBlocked(preloadedWindows: List<AccessibilityWindowInfo>? = null): Boolean {
        val windowList = preloadedWindows ?: runCatching { windows }.getOrNull().orEmpty()
        for (win in windowList) {
            if (win.type == AccessibilityWindowInfo.TYPE_SYSTEM) continue
            val root = win.root ?: continue
            val winPkg = try {
                root.packageName?.toString()?.trim().orEmpty()
            } finally {
                recycleCompat(root)
            }
            if (winPkg.isNotBlank() &&
                (win.isActive || win.type == AccessibilityWindowInfo.TYPE_APPLICATION) &&
                AccessibilitySafetyPolicy.isPaymentOrSensitivePackage(winPkg)
            ) {
                return true
            }
        }
        val active = activeWindowPackageName()
        return active.isNotBlank() && AccessibilitySafetyPolicy.isPaymentOrSensitivePackage(active)
    }

    private fun windowPriorityScore(win: AccessibilityWindowInfo): Int {
        // Higher Z-order layer puts floating incoming offer overlays ahead of underlying map/home windows.
        val appWindowBonus = if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) 10_000 else 0
        val activeBonus = if (win.isActive) 1_000 else 0
        val focusedBonus = if (win.isFocused) 500 else 0
        return (win.layer * 100_000) + appWindowBonus + activeBonus + focusedBonus
    }

    private fun scanBestWindow(pkg: String): ScreenScan? {
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        if (isForegroundBlocked(allWindows)) return null

        val prioritizedRoots = ArrayList<AccessibilityNodeInfo>(allWindows.size.coerceAtLeast(1))
        val matchingWindows = allWindows.sortedByDescending { windowPriorityScore(it) }
        for (win in matchingWindows) {
            val root = win.root ?: continue
            val rootPkg = root.packageName?.toString()?.trim()
            if (rootPkg == pkg) {
                prioritizedRoots.add(root)
            } else {
                recycleCompat(root)
            }
        }
        if (prioritizedRoots.isEmpty()) {
            val active = rootInActiveWindow
            if (active != null) {
                if (active.packageName?.toString()?.trim() == pkg) {
                    prioritizedRoots.add(active)
                } else {
                    recycleCompat(active)
                }
            }
        }

        var best: ScreenScan? = null
        for (i in prioritizedRoots.indices) {
            val root = prioritizedRoots[i]
            val scan = collectScreen(root, pkg)
            recycleCompat(root)
            if (best == null) {
                best = scan
            } else if (best.acceptNode == null && (scan.acceptNode != null || scan.lines.size > best.lines.size)) {
                best = scan
            } else {
                recycleCompat(scan.acceptNode)
            }
            // Fast early exit as soon as the highest-priority window yields an Accept control
            if (best.acceptNode != null) {
                for (j in (i + 1) until prioritizedRoots.size) {
                    recycleCompat(prioritizedRoots[j])
                }
                break
            }
        }
        return best
    }

    private fun requestScan(pkg: String, eventElapsedMs: Long) {
        if (!scanInFlight.compareAndSet(false, true)) {
            pendingPkg = pkg
            pendingEventElapsedMs = eventElapsedMs
            return
        }
        lastScanStartMs = SystemClock.uptimeMillis()
        scope.launch {
            try {
                scanAndDecide(pkg, eventElapsedMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Scan failed | package=$pkg | error=${e.message}")
            } finally {
                scanInFlight.set(false)
                val nextPkg = pendingPkg
                if (nextPkg != null && isEngineRunning) {
                    val nextTs = pendingEventElapsedMs
                    pendingPkg = null
                    pendingEventElapsedMs = 0L
                    requestScan(nextPkg, nextTs)
                } else {
                    pendingPkg = null
                    pendingEventElapsedMs = 0L
                }
            }
        }
    }

    // ------------------------------------------------------------- the brain

    private suspend fun scanAndDecide(pkg: String, tEventReceivedMs: Long) {
        if (!isEngineRunning) return
        val platform = GigPlatform.fromPackageName(pkg) ?: return
        if (pkg !in RideOfferValidators.SUPPORTED_RIDE_PACKAGES) return

        val effectiveMinFare = liveMinFareOverride ?: rules.minFare
        val autoAcceptOn = isAutoAcceptAllowed()

        val scan = scanBestWindow(pkg)
        val tWindowCollectedMs = SystemClock.elapsedRealtime()
        if (scan == null) {
            activeOfferFingerprint = null
            postDiagnostics {
                it.copy(
                    scanStarted = true,
                    fareFound = false,
                    acceptButtonFound = false,
                    actionResult = OfferActionResult.NO_ACTION.label,
                    lastReason = "No readable window for $pkg"
                )
            }
            return
        }

        val acceptNode = scan.acceptNode
        var tapOwnsNode = false
        try {
            val acceptFound = acceptNode != null

            // Check if a previously dispatched Accept click is awaiting real UI booking confirmation
            val activePending = pendingAccept
            if (activePending != null && !activePending.resolved && activePending.pkg == pkg) {
                val handled = handlePendingPostAccept(
                    pending = activePending,
                    platform = platform,
                    pkg = pkg,
                    lines = scan.lines,
                    acceptFound = acceptFound,
                    effectiveMinFare = effectiveMinFare,
                    autoAcceptOn = autoAcceptOn
                )
                if (handled) return
            }

            val validation = RideOfferValidators.validateAndParse(
                platform = platform,
                pkg = pkg,
                lines = scan.lines,
                hasAcceptButton = acceptFound,
                swipe = scan.swipe
            )
            val tFareExtractedMs = SystemClock.elapsedRealtime()

            // Non-ride screen (referral, notification, wallet, home/map, searching): do nothing, no log, no TTS!
            if (!validation.isGenuineOffer) {
                activeOfferFingerprint = null
                val eventToFareMs = (tFareExtractedMs - tEventReceivedMs).coerceAtLeast(0L)
                val collectMs = (tWindowCollectedMs - tEventReceivedMs).coerceAtLeast(0L)
                val parseMs = (tFareExtractedMs - tWindowCollectedMs).coerceAtLeast(0L)
                postDiagnostics {
                    it.copy(
                        detectedPackage = pkg,
                        recognizedPlatform = platform.displayName,
                        scanStarted = true,
                        fareFound = false,
                        parsedFareRupees = null,
                        configuredMinFare = effectiveMinFare,
                        fareEligibility = "Not scanned",
                        acceptButtonFound = false,
                        acceptButtonLabel = "",
                        acceptButtonDetails = "",
                        autoAcceptEnabled = autoAcceptOn,
                        actionResult = OfferActionResult.NO_ACTION.label,
                        lastReason = validation.rejectionReason.ifBlank { "Not a genuine ride offer." },
                        stageLatencySummary = "scan=${collectMs}ms • fare=${parseMs}ms",
                        totalLatencyMs = eventToFareMs
                    )
                }
                return
            }

            val card = validation.parsedCard
            val parsedFare = card?.fareRupees
            val fingerprint = if (card != null) {
                AutoAcceptEvaluator.buildOfferFingerprint(
                    packageName = pkg,
                    fareRupees = card.fareRupees,
                    dropText = card.dropLocationText,
                    acceptLabel = scan.acceptLabel,
                    lines = scan.lines
                )
            } else {
                ""
            }

            // 3. Evaluate minimum fare & deduplication
            val evaluation = AutoAcceptEvaluator.evaluate(
                fareRupees = parsedFare,
                minFare = effectiveMinFare,
                confidence = card?.confidence,
                acceptButtonFound = acceptFound,
                isSwipeToAccept = card?.isSwipeToAccept == true,
                autoAcceptEnabled = autoAcceptOn,
                isDebugBuild = BuildConfig.DEBUG,
                offerFingerprint = fingerprint,
                lastProcessedFingerprint = activeOfferFingerprint
            )
            val tDecisionCompletedMs = SystemClock.elapsedRealtime()

            if (evaluation.isDuplicate) {
                return
            }

            val acceptDetails = if (acceptFound && scan.acceptBounds != null) {
                val shortClass = scan.acceptClassName.substringAfterLast('.').ifBlank { scan.acceptClassName }
                "$shortClass • clickable=${scan.acceptClickable} • ${scan.acceptBounds.toShortString()}"
            } else {
                ""
            }

            if (card == null || card.confidence == ReadConfidence.UNREADABLE) {
                postDiagnostics {
                    it.copy(
                        detectedPackage = pkg,
                        recognizedPlatform = platform.displayName,
                        scanStarted = true,
                        fareFound = false,
                        parsedFareRupees = null,
                        configuredMinFare = effectiveMinFare,
                        fareEligibility = FareEligibility.UNREADABLE.label,
                        acceptButtonFound = acceptFound,
                        acceptButtonLabel = scan.acceptLabel,
                        acceptButtonDetails = acceptDetails,
                        autoAcceptEnabled = autoAcceptOn,
                        actionResult = OfferActionResult.NO_ACTION.label,
                        lastReason = evaluation.reason
                    )
                }
                return
            }

            // Mark fingerprint immediately before tap attempt so duplicate events cannot re-trigger.
            activeOfferFingerprint = fingerprint

            // 4. Execute immediate Accept click BEFORE any DB/TTS/diagnostics formatting.
            var tClickDispatchedMs: Long? = null
            var resultState: RideResultState = evaluation.resultState
            var finalActionResult: OfferActionResult = evaluation.actionResult
            var finalReason: String = evaluation.reason

            if (evaluation.shouldTap && acceptNode != null) {
                if (!isEngineRunning || BuildConfig.DEBUG || !isAutoAcceptAllowed() || isForegroundBlocked()) {
                    resultState = RideResultState.OFFER_EXPIRED
                    finalActionResult = OfferActionResult.OFFER_EXPIRED
                    finalReason = "Offer invalidated before tap (foreground changed or stopped)."
                } else {
                    tapOwnsNode = true
                    val dispatchStatus = try {
                        clickAcceptFast(acceptNode, pkg)
                    } finally {
                        recycleCompat(acceptNode)
                    }
                    tClickDispatchedMs = SystemClock.elapsedRealtime()
                    when (dispatchStatus) {
                        ClickDispatchStatus.SENT -> {
                            // ACTION_CLICK returning true is NOT booking confirmation — await real confirmation UI.
                            resultState = RideResultState.ACCEPT_ACTION_SENT
                            finalActionResult = OfferActionResult.ACCEPT_ACTION_SENT
                            finalReason = "Accept click dispatched (₹${card.fareRupees}) — awaiting platform booking confirmation."
                        }
                        ClickDispatchStatus.EXPIRED -> {
                            resultState = RideResultState.OFFER_EXPIRED
                            finalActionResult = OfferActionResult.OFFER_EXPIRED
                            finalReason = "Offer expired or foreground changed before click completed."
                        }
                        ClickDispatchStatus.FAILED -> {
                            resultState = RideResultState.ACCEPT_FAILED
                            finalActionResult = OfferActionResult.ACCEPT_FAILED
                            finalReason = "Accept button click dispatch failed — No action taken."
                        }
                    }
                }
            }

            // 5. Async post-action telemetry, diagnostics, TTS, and DB logging
            val eventToFareMs = (tFareExtractedMs - tEventReceivedMs).coerceAtLeast(0L)
            val fareToDecisionMs = (tDecisionCompletedMs - tFareExtractedMs).coerceAtLeast(0L)
            val btnDetectMs = if (scan.acceptIdentifiedAtMs > 0L) {
                (scan.acceptIdentifiedAtMs - tEventReceivedMs).coerceAtLeast(0L)
            } else null
            val clickDispatchMs = if (tClickDispatchedMs != null) {
                (tClickDispatchedMs - tDecisionCompletedMs).coerceAtLeast(0L)
            } else null
            val totalMs = ((tClickDispatchedMs ?: tDecisionCompletedMs) - tEventReceivedMs).coerceAtLeast(0L)

            val latencyParts = buildList {
                add("fare=${eventToFareMs}ms")
                add("dec=${fareToDecisionMs}ms")
                if (btnDetectMs != null) add("btn=${btnDetectMs}ms")
                if (clickDispatchMs != null) add("click=${clickDispatchMs}ms")
            }.joinToString(" • ")

            val capturedFare = card.fareRupees
            val capturedDrop = card.dropLocationText.ifBlank { "—" }
            val capturedRate = card.trueRatePerKm
            val capturedConfidence = card.confidence
            val capturedAcceptLabel = scan.acceptLabel
            val capturedLines = scan.lines.toList()

            postDiagnostics {
                it.copy(
                    detectedPackage = pkg,
                    recognizedPlatform = platform.displayName,
                    scanStarted = true,
                    fareFound = true,
                    parsedFareRupees = capturedFare,
                    configuredMinFare = effectiveMinFare,
                    fareEligibility = evaluation.eligibility.label,
                    acceptButtonFound = acceptFound,
                    acceptButtonLabel = capturedAcceptLabel,
                    acceptButtonDetails = acceptDetails,
                    autoAcceptEnabled = autoAcceptOn,
                    actionResult = finalActionResult.label,
                    lastReason = finalReason,
                    stageLatencySummary = latencyParts,
                    totalLatencyMs = totalMs
                )
            }

            if (!isEngineRunning) return

            // Accurate TTS strictly matching actual state (never announce ELIGIBLE or SENT as confirmed booking!)
            if (capturedConfidence != ReadConfidence.UNREADABLE) {
                voiceAnnouncer?.announceRideState(
                    state = resultState,
                    fareRupees = capturedFare,
                    enabled = rules.voiceEnabled
                )
            }

            // Always start accepted = false; only verified RIDE_CONFIRMED flips accepted = true!
            val log = RideLogEntity(
                platformId = platform.id,
                fareRupees = capturedFare,
                pickupKm = 0f,
                dropKm = 0f,
                trueRatePerKm = capturedRate,
                dropZoneName = capturedDrop,
                accepted = false,
                statusCode = resultState.name,
                fuelSavedRupees = 0,
                timestampMillis = System.currentTimeMillis()
            )

            val newPending = if (resultState == RideResultState.ACCEPT_ACTION_SENT && tClickDispatchedMs != null) {
                PendingAcceptAttempt(
                    pkg = pkg,
                    platform = platform,
                    fareRupees = capturedFare,
                    fingerprint = fingerprint,
                    sentElapsedMs = tClickDispatchedMs,
                    baseLatencySummary = latencyParts
                ).also { pendingAccept = it }
            } else {
                null
            }

            postActionScope.launch {
                maybeDump(pkg, capturedLines, capturedConfidence.name)
                val insertedId = try {
                    AppDatabase.getInstance(applicationContext).coPilotDao().insertRideLog(log)
                } catch (_: Exception) {
                    0L
                }
                if (newPending != null) {
                    newPending.rowId = insertedId
                    scheduleConfirmationChecks(newPending)
                }
            }

            Log.i(
                TAG,
                "OfferProcessed | pkg=$pkg (${platform.displayName}) | fare=₹$capturedFare | min=₹$effectiveMinFare | " +
                    "state=${resultState.name} | totalLatency=${totalMs}ms | stages=[$latencyParts]"
            )
        } finally {
            if (!tapOwnsNode) recycleCompat(acceptNode)
        }
    }

    private fun handlePendingPostAccept(
        pending: PendingAcceptAttempt,
        platform: GigPlatform,
        pkg: String,
        lines: List<String>,
        acceptFound: Boolean,
        effectiveMinFare: Int,
        autoAcceptOn: Boolean
    ): Boolean {
        val elapsedSinceSent = (SystemClock.elapsedRealtime() - pending.sentElapsedMs).coerceAtLeast(0L)
        val outcome = RideOfferValidators.detectPostAcceptOutcome(
            platform = platform,
            pkg = pkg,
            lines = lines,
            hasAcceptButton = acceptFound,
            expectedFareRupees = pending.fareRupees
        )

        val resolvedState: RideResultState? = when (outcome) {
            PostAcceptOutcome.CONFIRMED -> RideResultState.RIDE_CONFIRMED
            PostAcceptOutcome.EXPIRED -> RideResultState.OFFER_EXPIRED
            PostAcceptOutcome.FAILED -> RideResultState.ACCEPT_FAILED
            PostAcceptOutcome.STILL_ON_OFFER -> {
                if (elapsedSinceSent >= SAME_OFFER_STILL_VISIBLE_TIMEOUT_MS) {
                    RideResultState.ACCEPT_FAILED
                } else {
                    return true // Hold briefly while platform transitions; avoid double clicking
                }
            }
            PostAcceptOutcome.INCONCLUSIVE -> {
                // If another offer with an Accept button & different fare replaced it, close old pending as expired and process new offer.
                if (acceptFound) {
                    val altCheck = RideOfferValidators.validateAndParse(platform, pkg, lines, hasAcceptButton = true, swipe = false)
                    if (altCheck.isGenuineOffer && altCheck.parsedCard != null && altCheck.parsedCard.fareRupees != pending.fareRupees) {
                        resolvePendingOutcome(pending, RideResultState.OFFER_EXPIRED, elapsedSinceSent, effectiveMinFare, autoAcceptOn)
                        return false
                    }
                }
                if (elapsedSinceSent >= CONFIRMATION_TIMEOUT_MS) {
                    RideResultState.OFFER_EXPIRED
                } else {
                    return true
                }
            }
        }

        if (resolvedState != null) {
            resolvePendingOutcome(pending, resolvedState, elapsedSinceSent, effectiveMinFare, autoAcceptOn)
            return true
        }
        return false
    }

    private fun resolvePendingOutcome(
        pending: PendingAcceptAttempt,
        finalState: RideResultState,
        confirmDelayMs: Long,
        effectiveMinFare: Int,
        autoAcceptOn: Boolean
    ) {
        if (pending.resolved) return
        pending.resolved = true
        if (pendingAccept === pending) {
            pendingAccept = null
        }
        activeOfferFingerprint = null

        val isConfirmed = finalState == RideResultState.RIDE_CONFIRMED
        val actionResult = when (finalState) {
            RideResultState.RIDE_CONFIRMED -> OfferActionResult.RIDE_CONFIRMED
            RideResultState.OFFER_EXPIRED -> OfferActionResult.OFFER_EXPIRED
            RideResultState.ACCEPT_FAILED -> OfferActionResult.ACCEPT_FAILED
            else -> OfferActionResult.NO_ACTION
        }
        val reason = when (finalState) {
            RideResultState.RIDE_CONFIRMED ->
                "${pending.platform.displayName} active trip UI confirmed (₹${pending.fareRupees}, +${confirmDelayMs}ms)."
            RideResultState.OFFER_EXPIRED ->
                "Offer expired or taken before booking confirmation."
            RideResultState.ACCEPT_FAILED ->
                "Accept action failed to book ride on ${pending.platform.displayName}."
            else -> finalState.label
        }

        postDiagnostics {
            it.copy(
                detectedPackage = pending.pkg,
                recognizedPlatform = pending.platform.displayName,
                configuredMinFare = effectiveMinFare,
                autoAcceptEnabled = autoAcceptOn,
                actionResult = actionResult.label,
                lastReason = reason,
                stageLatencySummary = "${pending.baseLatencySummary} • conf=${confirmDelayMs}ms"
            )
        }

        if (isEngineRunning) {
            voiceAnnouncer?.announceRideState(
                state = finalState,
                fareRupees = pending.fareRupees,
                enabled = rules.voiceEnabled
            )
        }

        postActionScope.launch {
            if (isConfirmed) onAutoAccepted()
            if (pending.rowId > 0L) {
                try {
                    AppDatabase.getInstance(applicationContext).coPilotDao().updateRideOutcome(
                        id = pending.rowId,
                        accepted = isConfirmed,
                        statusCode = finalState.name
                    )
                } catch (_: Exception) {
                }
            }
        }

        Log.i(
            TAG,
            "PendingAcceptResolved | pkg=${pending.pkg} (${pending.platform.displayName}) | " +
                "fare=₹${pending.fareRupees} | state=${finalState.name} | confDelay=${confirmDelayMs}ms"
        )
    }

    private fun scheduleConfirmationChecks(pending: PendingAcceptAttempt) {
        postActionScope.launch {
            for (waitMs in longArrayOf(650L, 1400L, 2500L, 3500L)) {
                delay(waitMs)
                if (pending.resolved || !isEngineRunning) return@launch
                requestScan(pending.pkg, SystemClock.elapsedRealtime())
            }
            if (!pending.resolved) {
                val elapsed = (SystemClock.elapsedRealtime() - pending.sentElapsedMs).coerceAtLeast(0L)
                resolvePendingOutcome(
                    pending = pending,
                    finalState = RideResultState.OFFER_EXPIRED,
                    confirmDelayMs = elapsed,
                    effectiveMinFare = liveMinFareOverride ?: rules.minFare,
                    autoAcceptOn = isAutoAcceptAllowed()
                )
            }
        }
    }

    private fun postDiagnostics(transform: (DiagnosticSnapshot) -> DiagnosticSnapshot) {
        _diagnostics.update(transform)
    }

    private fun onAutoAccepted() {
        prefs.edit()
            .putString(KEY_AUTO_DATE, dayKey())
            .putInt(CoPilotRepository.KEY_TODAY_AUTO_ACCEPTS, todayAutoCount() + 1)
            .apply()
    }

    // --------------------------------------------------------- screen reading

    private fun collectScreen(root: AccessibilityNodeInfo, pkg: String): ScreenScan {
        val lines = ArrayList<String>(48)
        var accept: AccessibilityNodeInfo? = null
        var acceptLabel = ""
        var acceptClass = ""
        var acceptClickable = false
        var acceptBounds: Rect? = null
        var acceptIdentifiedAtMs = 0L
        var swipe = false
        var budget = MAX_NODES
        var visited = 0

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (budget <= 0 || depth > MAX_DEPTH) return
            if (node.isPassword) return
            val nodePkg = node.packageName?.toString()?.trim()
            if (!nodePkg.isNullOrBlank() && nodePkg != pkg) return
            budget--
            visited++

            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val primaryText = rawText.ifBlank { rawDesc }

            if (node.isVisibleToUser && primaryText.isNotBlank()) {
                if (primaryText.length <= 200) {
                    lines += primaryText
                }
                if (rawDesc.isNotBlank() && rawDesc != primaryText && rawDesc.length <= 200) {
                    lines += rawDesc
                }

                val matchedSwipe = RideCardParser.isSwipeLabel(primaryText) ||
                    (rawDesc.isNotBlank() && RideCardParser.isSwipeLabel(rawDesc))
                if (matchedSwipe) {
                    swipe = true
                } else if (accept == null) {
                    val matchedAcceptText = when {
                        RideCardParser.isAcceptLabel(primaryText) -> primaryText
                        rawDesc.isNotBlank() && RideCardParser.isAcceptLabel(rawDesc) -> rawDesc
                        else -> null
                    }
                    if (matchedAcceptText != null) {
                        val clickableNode = resolveClickableButtonNode(node)
                        if (clickableNode != null) {
                            val bounds = Rect().also { clickableNode.getBoundsInScreen(it) }
                            val cls = clickableNode.className?.toString().orEmpty()
                            accept = clickableNode
                            acceptLabel = matchedAcceptText
                            acceptClass = cls
                            acceptClickable = clickableNode.isClickable
                            acceptBounds = bounds
                            acceptIdentifiedAtMs = SystemClock.elapsedRealtime()
                        }
                    }
                }
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
                if (child !== accept) recycleCompat(child)
            }
        }
        walk(root, 0)
        return ScreenScan(
            lines = lines,
            acceptNode = accept,
            acceptLabel = acceptLabel,
            acceptClassName = acceptClass,
            acceptClickable = acceptClickable,
            acceptBounds = acceptBounds,
            acceptIdentifiedAtMs = acceptIdentifiedAtMs,
            swipe = swipe,
            visitedNodes = visited
        )
    }

    private fun resolveClickableButtonNode(startNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = startNode
        var hops = 0
        while (current != null && hops <= MAX_BUTTON_PARENT_HOPS) {
            if (current.isClickable && current.isEnabled && current.isVisibleToUser) {
                val bounds = Rect()
                current.getBoundsInScreen(bounds)
                if (isValidButtonBounds(bounds)) {
                    return current
                }
            }
            val parent = current.parent
            if (current !== startNode) {
                recycleCompat(current)
            }
            current = parent
            hops++
        }
        if (current != null && current !== startNode) {
            recycleCompat(current)
        }
        return null
    }

    private fun isValidButtonBounds(bounds: Rect): Boolean {
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(1)
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val w = bounds.width()
        val h = bounds.height()
        if (w < 24 || h < 24) return false
        // Reject oversized card containers so parent walking stops strictly on the CTA pill/button.
        if (h > (screenH * 0.22f).toInt()) return false
        return bounds.right > 0 && bounds.bottom > 0 && bounds.left < screenW && bounds.top < screenH
    }

    // --------------------------------------------------------------- clicking

    private fun clickAcceptFast(node: AccessibilityNodeInfo, expectedPkg: String): ClickDispatchStatus {
        if (!node.refresh()) return ClickDispatchStatus.EXPIRED
        val target = if (node.isClickable && node.isEnabled && node.isVisibleToUser) {
            node
        } else {
            resolveClickableButtonNode(node) ?: return ClickDispatchStatus.FAILED
        }
        try {
            val targetPkg = target.packageName?.toString()?.trim()
            if (targetPkg != expectedPkg || !AccessibilitySafetyPolicy.canExecuteAcceptAction(
                    targetPkg, targetPkg, isEngineRunning, BuildConfig.DEBUG, isAutoAcceptAllowed()
                )
            ) {
                return ClickDispatchStatus.EXPIRED
            }
            val clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.i(TAG, "AcceptClick | pkg=$expectedPkg | dispatched=$clicked")
            return if (clicked) ClickDispatchStatus.SENT else ClickDispatchStatus.FAILED
        } finally {
            if (target !== node) recycleCompat(target)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun isAutoAcceptAllowed(): Boolean {
        return liveAutoAcceptOverride ?: rules.autoAcceptEnabled
    }

    private fun loadRules(): Rules {
        val modeName = prefs.getString(CoPilotRepository.KEY_ENGINE_MODE, EngineMode.TURBO_AUTO_ACCEPT.name)
        return Rules(
            minFare = prefs.getInt(CoPilotRepository.KEY_MIN_PAYOUT, CoPilotRepository.DEFAULT_MIN_PAYOUT),
            voiceEnabled = prefs.getBoolean(CoPilotRepository.KEY_TTS_ENABLED, true),
            autoAcceptEnabled = prefs.getBoolean(
                CoPilotRepository.KEY_AUTO_ACCEPT_ENABLED,
                CoPilotRepository.DEFAULT_AUTO_ACCEPT_ENABLED
            ),
            mode = runCatching { EngineMode.valueOf(modeName ?: "") }.getOrDefault(EngineMode.TURBO_AUTO_ACCEPT)
        )
    }

    private fun dayKey(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun todayAutoCount(): Int {
        val today = dayKey()
        if (prefs.getString(KEY_AUTO_DATE, "") != today) {
            prefs.edit().putString(KEY_AUTO_DATE, today)
                .putInt(CoPilotRepository.KEY_TODAY_AUTO_ACCEPTS, 0).apply()
            return 0
        }
        return prefs.getInt(CoPilotRepository.KEY_TODAY_AUTO_ACCEPTS, 0)
    }

    @Suppress("DEPRECATION")
    private fun recycleCompat(node: AccessibilityNodeInfo?) {
        if (node != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            try { node.recycle() } catch (_: Exception) {}
        }
    }

    private fun maybeDump(pkg: String, lines: List<String>, tag: String) {
        if (!BuildConfig.DEBUG) return
        val now = SystemClock.uptimeMillis()
        if (now - lastDumpAtMs < 4000L) return
        lastDumpAtMs = now
        val body = lines.mapIndexed { i, s -> "$i: $s" }.joinToString("\n")
        Log.d(TAG, "DUMP[$tag] $pkg\n$body")
        runCatching { File(filesDir, "last_popup_$pkg.txt").writeText("[$tag]\n$body") }
    }

    private fun stopPendingScans() {
        trailingPkg = null
        pendingPkg = null
        pendingEventElapsedMs = 0L
        trailingEventElapsedMs = 0L
        activeOfferFingerprint = null
        pendingAccept = null
        mainHandler.removeCallbacks(trailingScan)
    }

    override fun onInterrupt() {
        Log.w(TAG, "RideAccessibilityService interrupted.")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isServiceActive = false
        activeInstance = null
        _serviceRunning.value = false
        _engineActive.value = false
        stopPendingScans()
        _diagnostics.update {
            it.copy(serviceConnected = false, engineRunning = false)
        }
        Log.w(TAG, "RideAccessibilityService unbound.")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isServiceActive = false
        activeInstance = null
        _serviceRunning.value = false
        _engineActive.value = false
        stopPendingScans()
        _diagnostics.update {
            it.copy(serviceConnected = false, engineRunning = false)
        }
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener) }
        mainHandler.removeCallbacksAndMessages(null)
        voiceAnnouncer?.shutdown()
        scope.cancel()
        postActionScope.cancel()
        workerDispatcher.close()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RideAccessibilitySvc"
        private const val KEY_AUTO_DATE = "today_auto_accept_date"

        private const val MIN_CONTENT_SCAN_GAP_MS = 10L
        private const val MAX_NODES = 900
        private const val MAX_DEPTH = 36
        private const val MAX_BUTTON_PARENT_HOPS = 8
        private const val SAME_OFFER_STILL_VISIBLE_TIMEOUT_MS = 1200L
        private const val CONFIRMATION_TIMEOUT_MS = 8000L

        private val _diagnostics = MutableStateFlow(DiagnosticSnapshot())
        val diagnostics: StateFlow<DiagnosticSnapshot> = _diagnostics.asStateFlow()

        private val _serviceRunning = MutableStateFlow(false)
        val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

        private val _engineActive = MutableStateFlow(false)
        val engineActive: StateFlow<Boolean> = _engineActive.asStateFlow()

        @Volatile private var activeInstance: RideAccessibilityService? = null

        @Volatile var isServiceActive: Boolean = false
            private set
        @Volatile var isEngineRunning: Boolean = false
            private set
        @Volatile private var liveMinFareOverride: Int? = null
        @Volatile private var liveAutoAcceptOverride: Boolean? = null

        val SUPPORTED_GIG_PACKAGES: Set<String> = RideOfferValidators.SUPPORTED_RIDE_PACKAGES

        @Volatile var activePackageNames: Set<String> = SUPPORTED_GIG_PACKAGES
            private set
        @Volatile var autoPauseOtherApps: Boolean = false
            private set
        @Volatile var pausedByAcceptedPackage: String? = null
            private set

        fun clearDiagnostics() {
            activeInstance?.activeOfferFingerprint = null
            _diagnostics.value = DiagnosticSnapshot(
                serviceConnected = isServiceActive,
                engineRunning = isEngineRunning && isServiceActive,
                configuredMinFare = liveMinFareOverride ?: CoPilotRepository.DEFAULT_MIN_PAYOUT,
                autoAcceptEnabled = liveAutoAcceptOverride ?: CoPilotRepository.DEFAULT_AUTO_ACCEPT_ENABLED
            )
        }

        fun updateMinFare(minFare: Int) {
            val clamped = minFare.coerceIn(
                CoPilotRepository.MIN_PAYOUT_FLOOR,
                CoPilotRepository.MAX_PAYOUT_CEIL
            )
            liveMinFareOverride = clamped
            _diagnostics.update {
                it.copy(configuredMinFare = clamped)
            }
        }

        fun updateAutoAcceptEnabled(enabled: Boolean) {
            liveAutoAcceptOverride = enabled
            _diagnostics.update {
                it.copy(autoAcceptEnabled = enabled)
            }
        }

        fun updateActiveBinding(
            engineRunning: Boolean,
            selectedPackages: Set<String>,
            autoPauseOthers: Boolean = false,
            activeTripPackage: String? = null
        ) {
            isEngineRunning = engineRunning
            activePackageNames = SUPPORTED_GIG_PACKAGES
            autoPauseOtherApps = autoPauseOthers
            pausedByAcceptedPackage = if (engineRunning) activeTripPackage else null
            if (!engineRunning) {
                activeInstance?.stopPendingScans()
            }
            _engineActive.value = engineRunning && isServiceActive
            _diagnostics.update {
                it.copy(
                    serviceConnected = isServiceActive,
                    engineRunning = engineRunning && isServiceActive
                )
            }
        }

        fun syncConfigFromPrefs(context: Context) {
            val prefs = context.getSharedPreferences(CoPilotRepository.PREFS_NAME, Context.MODE_PRIVATE)
            isEngineRunning = prefs.getBoolean(CoPilotRepository.KEY_ENGINE_RUNNING, false)
            val minFare = prefs.getInt(
                CoPilotRepository.KEY_MIN_PAYOUT,
                CoPilotRepository.DEFAULT_MIN_PAYOUT
            )
            val autoAccept = prefs.getBoolean(
                CoPilotRepository.KEY_AUTO_ACCEPT_ENABLED,
                CoPilotRepository.DEFAULT_AUTO_ACCEPT_ENABLED
            )
            liveMinFareOverride = minFare
            liveAutoAcceptOverride = autoAccept
            activePackageNames = SUPPORTED_GIG_PACKAGES
            _engineActive.value = isEngineRunning && isServiceActive
            _diagnostics.update {
                it.copy(
                    serviceConnected = isServiceActive,
                    engineRunning = isEngineRunning && isServiceActive,
                    configuredMinFare = minFare,
                    autoAcceptEnabled = autoAccept
                )
            }
        }
    }
}
