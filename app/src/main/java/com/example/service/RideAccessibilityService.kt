package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.BuildConfig
import com.example.data.AppDatabase
import com.example.data.CoPilotRepository
import com.example.data.EngineMode
import com.example.data.GigPlatform
import com.example.data.RideLogEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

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
    val autoAcceptEnabled: Boolean = false,
    val actionResult: String = OfferActionResult.NO_ACTION.label,
    val lastReason: String = "",
    val stageLatencySummary: String = "—",
    val totalLatencyMs: Long? = null
)

private data class Rules(
    val minFare: Int = CoPilotRepository.DEFAULT_MIN_PAYOUT,
    val voiceEnabled: Boolean = true,
    val autoAcceptEnabled: Boolean = false,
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
    @Volatile private var lastDumpAtMs = 0L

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
        val pkg = resolveForegroundPackage(e)
        val eventName = AccessibilityEvent.eventTypeToString(e.eventType)

        // Ignore own UI, Android system UI, and non-ride apps immediately without blocking callback.
        if (pkg.isBlank() || pkg == applicationContext.packageName || pkg == "com.android.systemui") {
            return
        }

        if (pkg !in activePackageNames) {
            // Do not overwrite diagnostics with unrelated apps or scan non-ride packages.
            return
        }

        val recognized = GigPlatform.fromPackageName(pkg) ?: return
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

        if (!isEngineRunning) {
            _diagnostics.update {
                it.copy(
                    scanStarted = false,
                    actionResult = OfferActionResult.NO_ACTION.label,
                    lastReason = "Engine is stopped"
                )
            }
            return
        }

        val nowUptime = SystemClock.uptimeMillis()
        if (nowUptime - lastScanStartMs >= MIN_SCAN_GAP_MS) {
            requestScan(pkg, eventElapsedMs)
        } else {
            trailingPkg = pkg
            trailingEventElapsedMs = eventElapsedMs
            mainHandler.removeCallbacks(trailingScan)
            mainHandler.postDelayed(trailingScan, MIN_SCAN_GAP_MS)
        }
    }

    private fun resolveForegroundPackage(e: AccessibilityEvent): String {
        val activeRootPkg = activeWindowPackageName()
        val eventPkg = e.packageName?.toString()?.trim().orEmpty()

        if (activeRootPkg.isNotBlank()) {
            // Allow an incoming overlay offer from a supported ride app only if the event came from it.
            if (eventPkg in activePackageNames && hasWindowForPackage(eventPkg)) {
                return eventPkg
            }
            return activeRootPkg
        }
        return eventPkg
    }

    private fun activeWindowPackageName(): String {
        val active = rootInActiveWindow ?: return ""
        return try {
            active.packageName?.toString()?.trim().orEmpty()
        } finally {
            recycleCompat(active)
        }
    }

    private fun hasWindowForPackage(pkg: String): Boolean {
        for (w in windows) {
            val r = w.root ?: continue
            val p = try {
                r.packageName?.toString()?.trim().orEmpty()
            } finally {
                recycleCompat(r)
            }
            if (p == pkg) return true
        }
        return false
    }

    private fun isStillForeground(pkg: String): Boolean {
        val activePkg = activeWindowPackageName()
        if (activePkg == pkg) return true
        return activePkg.isBlank() && hasWindowForPackage(pkg) ||
            (activePkg in activePackageNames && activePkg == pkg) ||
            hasVisibleTopLayerWindow(pkg)
    }

    private fun hasVisibleTopLayerWindow(pkg: String): Boolean {
        val topWindow = windows.maxByOrNull { it.layer } ?: return false
        val root = topWindow.root ?: return false
        return try {
            root.packageName?.toString()?.trim() == pkg
        } finally {
            recycleCompat(root)
        }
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
                pendingPkg?.let { p ->
                    val ts = pendingEventElapsedMs
                    pendingPkg = null
                    pendingEventElapsedMs = 0L
                    mainHandler.post { requestScan(p, ts) }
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

        // 1. Validate foreground & pick topmost window for this app in one pass
        val root = findTopWindowRootFor(pkg)
        val tValidationCompletedMs = SystemClock.elapsedRealtime()
        if (root == null) {
            activeOfferFingerprint = null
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
                    lastReason = "No accessible window root for $pkg"
                )
            }
            return
        }

        var acceptNode: AccessibilityNodeInfo? = null
        var tapOwnsNode = false
        try {
            // 2. Single-pass node collection + platform-specific offer validation
            val scan = collectScreen(root, pkg)
            acceptNode = scan.acceptNode
            val acceptFound = acceptNode != null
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
                val valMs = (tValidationCompletedMs - tEventReceivedMs).coerceAtLeast(0L)
                val extractMs = (tFareExtractedMs - tValidationCompletedMs).coerceAtLeast(0L)
                val totalMs = (tFareExtractedMs - tEventReceivedMs).coerceAtLeast(0L)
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
                        stageLatencySummary = "val=${valMs}ms • scan=${extractMs}ms",
                        totalLatencyMs = totalMs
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

            // 4. Execute immediate Accept click if eligible and permitted (NO network/DB/TTS before tap!)
            var tAcceptAttemptedMs: Long? = null
            var tAcceptConfirmedMs: Long? = null
            var accepted = false
            var tapExpired = false
            var finalActionResult = evaluation.actionResult
            var finalReason = evaluation.reason

            if (evaluation.shouldTap && acceptNode != null) {
                if (!isEngineRunning || BuildConfig.DEBUG || !isAutoAcceptAllowed() || !isStillForeground(pkg)) {
                    tapExpired = true
                    finalActionResult = OfferActionResult.NO_ACTION
                    finalReason = "Offer invalidated before tap (foreground changed or stopped)."
                } else {
                    tapOwnsNode = true
                    tAcceptAttemptedMs = SystemClock.elapsedRealtime()
                    val clicked = try {
                        clickAcceptImmediate(acceptNode)
                    } finally {
                        recycleCompat(acceptNode)
                    }
                    if (clicked) {
                        tAcceptConfirmedMs = SystemClock.elapsedRealtime()
                        accepted = true
                        finalActionResult = OfferActionResult.ACCEPTED
                        finalReason = "Accepted ride offer (₹${card.fareRupees})."
                    } else {
                        tapExpired = !isStillForeground(pkg)
                        finalActionResult = OfferActionResult.NO_ACTION
                        finalReason = "Accept button click failed or offer expired — No action taken."
                    }
                }
            }

            // 5. Async post-action telemetry, diagnostics, TTS, and DB logging
            val valMs = (tValidationCompletedMs - tEventReceivedMs).coerceAtLeast(0L)
            val extractMs = (tFareExtractedMs - tValidationCompletedMs).coerceAtLeast(0L)
            val decisionMs = (tDecisionCompletedMs - tFareExtractedMs).coerceAtLeast(0L)
            val acceptIdMs = if (scan.acceptIdentifiedAtMs > 0L) {
                (scan.acceptIdentifiedAtMs - tValidationCompletedMs).coerceAtLeast(0L)
            } else null
            val tapMs = if (tAcceptAttemptedMs != null) {
                (tAcceptAttemptedMs - tDecisionCompletedMs).coerceAtLeast(0L)
            } else null
            val confirmMs = if (tAcceptAttemptedMs != null && tAcceptConfirmedMs != null) {
                (tAcceptConfirmedMs - tAcceptAttemptedMs).coerceAtLeast(0L)
            } else null
            val totalMs = ((tAcceptConfirmedMs ?: tAcceptAttemptedMs ?: tDecisionCompletedMs) - tEventReceivedMs)
                .coerceAtLeast(0L)

            val latencyParts = buildList {
                add("val=${valMs}ms")
                add("fare=${extractMs}ms")
                add("dec=${decisionMs}ms")
                if (acceptIdMs != null) add("btn=${acceptIdMs}ms")
                if (tapMs != null) add("tap=${tapMs}ms")
                if (confirmMs != null) add("conf=${confirmMs}ms")
            }.joinToString(" • ")

            val isEligible = evaluation.eligibility == FareEligibility.ELIGIBLE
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

            val code = when {
                accepted -> "AUTO_ACCEPTED"
                tapExpired -> "OFFER_EXPIRED"
                tAcceptAttemptedMs != null -> "TAP_FAILED"
                BuildConfig.DEBUG && isEligible -> "DIAGNOSTIC_ELIGIBLE"
                BuildConfig.DEBUG -> "DIAGNOSTIC_REJECT"
                isEligible -> "SAFE_ALERT_MATCH"
                else -> "SKIPPED_LOW_PAYOUT"
            }

            val log = RideLogEntity(
                platformId = platform.id,
                fareRupees = capturedFare,
                pickupKm = 0f,
                dropKm = 0f,
                trueRatePerKm = capturedRate,
                dropZoneName = capturedDrop,
                accepted = accepted,
                statusCode = code,
                fuelSavedRupees = 0,
                timestampMillis = System.currentTimeMillis()
            )

            if (capturedConfidence != ReadConfidence.UNREADABLE) {
                voiceAnnouncer?.announceRideDecision(
                    log = log.copy(accepted = accepted || isEligible),
                    enabled = rules.voiceEnabled
                )
            }

            postActionScope.launch {
                if (accepted) onAutoAccepted()
                maybeDump(pkg, capturedLines, capturedConfidence.name)
                try {
                    AppDatabase.getInstance(applicationContext).coPilotDao().insertRideLog(log)
                } catch (_: Exception) {
                }
            }

            Log.i(
                TAG,
                "OfferProcessed | pkg=$pkg (${platform.displayName}) | fare=₹$capturedFare | min=₹$effectiveMinFare | " +
                    "eligibility=${evaluation.eligibility.label} | action=${finalActionResult.label} | " +
                    "totalLatency=${totalMs}ms | stages=[$latencyParts]"
            )
        } finally {
            if (!tapOwnsNode) recycleCompat(acceptNode)
            recycleCompat(root)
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

    /**
     * Picks the topmost visible window belonging strictly to [pkg] in one pass without
     * running redundant accessibility IPC searches beforehand.
     */
    private fun findTopWindowRootFor(pkg: String): AccessibilityNodeInfo? {
        val matchingWindows = windows
            .filter { w ->
                val r = w.root ?: return@filter false
                val matches = r.packageName?.toString()?.trim() == pkg
                if (!matches) recycleCompat(r)
                matches
            }
            .sortedByDescending { it.layer }

        if (matchingWindows.isNotEmpty()) {
            val top = matchingWindows.first().root
            for (i in 1 until matchingWindows.size) {
                recycleCompat(matchingWindows[i].root)
            }
            if (top != null) return top
        }

        val active = rootInActiveWindow ?: return null
        return if (active.packageName?.toString()?.trim() == pkg) {
            active
        } else {
            recycleCompat(active)
            null
        }
    }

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
        if (h > (screenH * 0.40f).toInt()) return false
        return bounds.right > 0 && bounds.bottom > 0 && bounds.left < screenW && bounds.top < screenH
    }

    // --------------------------------------------------------------- clicking

    private suspend fun clickAcceptImmediate(node: AccessibilityNodeInfo): Boolean {
        if (!isEngineRunning || BuildConfig.DEBUG || !isAutoAcceptAllowed()) return false
        if (!node.refresh()) return false

        val target = resolveClickableButtonNode(node) ?: return false
        try {
            if (!target.isVisibleToUser || !target.isEnabled || !target.isClickable) {
                return false
            }

            if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                Log.i(TAG, "AcceptClick | method=ACTION_CLICK | result=success")
                return true
            }

            Log.w(TAG, "AcceptClick | method=ACTION_CLICK | result=false")
            if (!target.refresh() || !target.isVisibleToUser || !target.isEnabled) {
                return false
            }

            val verifiedBounds = Rect()
            target.getBoundsInScreen(verifiedBounds)
            if (!isValidButtonBounds(verifiedBounds)) return false

            val gestureResult = performTargetedGestureOnBounds(verifiedBounds)
            Log.i(TAG, "AcceptClick | method=TARGETED_GESTURE | result=$gestureResult | bounds=${verifiedBounds.toShortString()}")
            return gestureResult
        } finally {
            if (target !== node) {
                recycleCompat(target)
            }
        }
    }

    private suspend fun performTargetedGestureOnBounds(bounds: Rect): Boolean {
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val strokeDuration = Random.nextLong(MIN_TOUCH_STROKE_MS, MAX_TOUCH_STROKE_MS + 1)
        val path = Path().apply {
            moveTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, strokeDuration))
            .build()

        val deferred = CompletableDeferred<Boolean>()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    deferred.complete(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    deferred.complete(false)
                }
            },
            mainHandler
        )
        if (!dispatched) return false
        return withTimeoutOrNull(1500L) { deferred.await() } ?: false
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
            autoAcceptEnabled = prefs.getBoolean(CoPilotRepository.KEY_AUTO_ACCEPT_ENABLED, false),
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

        const val MIN_TOUCH_STROKE_MS = 45L
        const val MAX_TOUCH_STROKE_MS = 95L

        private const val MIN_SCAN_GAP_MS = 25L
        private const val MAX_NODES = 1200
        private const val MAX_DEPTH = 40
        private const val MAX_BUTTON_PARENT_HOPS = 5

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
                autoAcceptEnabled = liveAutoAcceptOverride ?: false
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
            val autoAccept = prefs.getBoolean(CoPilotRepository.KEY_AUTO_ACCEPT_ENABLED, false)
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
