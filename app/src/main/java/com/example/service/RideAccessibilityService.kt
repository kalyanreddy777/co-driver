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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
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
import kotlin.math.max
import kotlin.math.min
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
    val acceptButtonFound: Boolean? = null,
    val acceptButtonLabel: String = "",
    val acceptButtonDetails: String = "",
    val lastReason: String = ""
)

private data class Rules(
    val minFare: Int = CoPilotRepository.DEFAULT_MIN_PAYOUT,
    val voiceEnabled: Boolean = true,
    val mode: EngineMode = EngineMode.TURBO_AUTO_ACCEPT
)

private class ScreenScan(
    val lines: List<String>,
    val acceptNode: AccessibilityNodeInfo?,
    val acceptLabel: String,
    val acceptClassName: String,
    val acceptClickable: Boolean,
    val acceptBounds: Rect?,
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
    private val mainHandler = Handler(Looper.getMainLooper())

    private var voiceAnnouncer: VoiceAnnouncer? = null
    private lateinit var prefs: SharedPreferences

    @Volatile private var rules = Rules()
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        rules = loadRules()
        if (key == CoPilotRepository.KEY_ENGINE_RUNNING || key == CoPilotRepository.KEY_SELECTED_PACKAGE_NAMES) {
            syncConfigFromPrefs(applicationContext)
        }
    }

    private val scanInFlight = AtomicBoolean(false)
    @Volatile private var pendingPkg: String? = null
    @Volatile private var lastScanStartMs = 0L
    private var trailingPkg: String? = null
    private val trailingScan = Runnable {
        trailingPkg?.let { p ->
            Log.d(TAG, "Trailing scan triggered | package=$p")
            requestScan(p)
        }
    }

    @Volatile private var lastSignature = ""
    @Volatile private var lastSignatureAtMs = 0L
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
                engineRunning = isEngineRunning
            )
        }
        Log.i(
            TAG,
            "Accessibility service connected | engineRunning=$isEngineRunning | diagnosticMode=${BuildConfig.DEBUG} | activePackages=$activePackageNames"
        )
    }

    // ---------------------------------------------------------------- events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        val pkg = resolveEventPackage(e)
        val eventName = AccessibilityEvent.eventTypeToString(e.eventType)
        val nowMs = System.currentTimeMillis()

        // Do not overwrite another app's diagnostic snapshot with Co-Driver's own UI or SystemUI shade events.
        if (pkg == applicationContext.packageName || pkg == "com.android.systemui") {
            return
        }

        val recognized = if (pkg.isNotBlank()) GigPlatform.fromPackageName(pkg) else null
        val isRapidoPkg = pkg.contains("rapido", ignoreCase = true)

        if (pkg.isNotBlank()) {
            _diagnostics.update { current ->
                current.copy(
                    serviceConnected = isServiceActive,
                    engineRunning = isEngineRunning,
                    detectedPackage = pkg,
                    recognizedPlatform = recognized?.displayName ?: "Unrecognized",
                    lastEventReceived = true,
                    lastEventType = eventName,
                    lastEventTimeMillis = nowMs
                )
            }
        }

        if (isRapidoPkg) {
            Log.i(
                TAG,
                "Rapido package detected | package=$pkg | recognizedPlatform=${recognized?.name ?: "UNRECOGNIZED"}"
            )
            Log.i(
                TAG,
                "Rapido accessibility event received | package=$pkg | eventType=$eventName | engineRunning=$isEngineRunning"
            )
        } else {
            Log.d(TAG, "Event | package=$pkg | eventType=$eventName | engineRunning=$isEngineRunning")
        }

        if (!isEngineRunning) {
            _diagnostics.update { it.copy(scanStarted = false, lastReason = "Engine is stopped") }
            Log.w(TAG, "Scanning skipped | reason=engine_is_OFF | package=$pkg | eventType=$eventName")
            return
        }

        if (pkg.isBlank()) {
            Log.d(TAG, "Scanning skipped | reason=blank_package_name | eventType=$eventName")
            return
        }

        if (pkg !in activePackageNames) {
            _diagnostics.update {
                it.copy(
                    scanStarted = false,
                    lastReason = "Unsupported app: $pkg"
                )
            }
            if (isRapidoPkg) {
                Log.w(
                    TAG,
                    "Scanning skipped | reason=rapido_package_not_in_active_set | package=$pkg | expected=${GigPlatform.RAPIDO.packageName} | activePackages=$activePackageNames"
                )
            } else {
                Log.d(TAG, "Scanning skipped | reason=unsupported_package | package=$pkg | eventType=$eventName")
            }
            return
        }

        val nowUptime = SystemClock.uptimeMillis()
        if (nowUptime - lastScanStartMs >= MIN_SCAN_GAP_MS) {
            Log.d(TAG, "Ride-screen scan requested | package=$pkg | eventType=$eventName")
            requestScan(pkg)
        } else {
            trailingPkg = pkg
            mainHandler.removeCallbacks(trailingScan)
            mainHandler.postDelayed(trailingScan, MIN_SCAN_GAP_MS)
            Log.d(TAG, "Scanning throttled | reason=min_scan_gap | trailingScheduledMs=$MIN_SCAN_GAP_MS | package=$pkg")
        }
    }

    private fun resolveEventPackage(e: AccessibilityEvent): String {
        val fromEvent = e.packageName?.toString()?.trim().orEmpty()
        if (fromEvent.isNotBlank()) return fromEvent

        val fromActive = activeWindowPackageName()
        if (fromActive.isNotBlank()) return fromActive

        for (w in windows) {
            val r = w.root ?: continue
            val p = try {
                r.packageName?.toString()?.trim().orEmpty()
            } finally {
                recycleCompat(r)
            }
            if (p in activePackageNames) return p
        }
        return ""
    }

    private fun activeWindowPackageName(): String {
        val active = rootInActiveWindow ?: return ""
        return try {
            active.packageName?.toString()?.trim().orEmpty()
        } finally {
            recycleCompat(active)
        }
    }

    private fun requestScan(pkg: String) {
        if (!scanInFlight.compareAndSet(false, true)) {
            pendingPkg = pkg
            Log.d(TAG, "Scanning queued | reason=scan_already_in_flight | package=$pkg")
            return
        }
        lastScanStartMs = SystemClock.uptimeMillis()
        scope.launch {
            try {
                scanAndDecide(pkg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _diagnostics.update {
                    it.copy(lastReason = "Scan error: ${e.message ?: "unknown"}")
                }
                Log.w(TAG, "Scan failed | package=$pkg | error=${e.message}")
            } finally {
                scanInFlight.set(false)
                pendingPkg?.let { p ->
                    pendingPkg = null
                    mainHandler.post { requestScan(p) }
                }
            }
        }
    }

    // ------------------------------------------------------------- the brain

    private suspend fun scanAndDecide(pkg: String) {
        if (!isEngineRunning) {
            Log.d(TAG, "Scanning aborted | reason=engine_is_OFF | package=$pkg")
            return
        }
        val platform = GigPlatform.fromPackageName(pkg)
        if (platform == null) {
            _diagnostics.update {
                it.copy(scanStarted = false, lastReason = "Unknown platform: $pkg")
            }
            Log.w(TAG, "Scanning skipped | reason=unknown_platform_package | package=$pkg")
            return
        }

        _diagnostics.update {
            it.copy(
                detectedPackage = pkg,
                recognizedPlatform = platform.displayName,
                scanStarted = true
            )
        }
        Log.i(TAG, "Ride screen scan started | package=$pkg | platform=${platform.displayName}")

        val root = findInspectableRootFor(pkg)
        if (root == null) {
            _diagnostics.update {
                it.copy(
                    fareFound = false,
                    parsedFareRupees = null,
                    acceptButtonFound = false,
                    acceptButtonLabel = "",
                    acceptButtonDetails = "",
                    lastReason = "No accessible window root for $pkg"
                )
            }
            Log.w(TAG, "Scanning skipped | reason=no_window_root | package=$pkg (${platform.displayName})")
            return
        }

        var acceptNode: AccessibilityNodeInfo? = null
        var tapOwnsNode = false
        try {
            val scan = collectScreen(root, pkg)
            acceptNode = scan.acceptNode
            val acceptFound = acceptNode != null
            val acceptDetails = if (acceptFound && scan.acceptBounds != null) {
                val shortClass = scan.acceptClassName.substringAfterLast('.').ifBlank { scan.acceptClassName }
                "$shortClass • clickable=${scan.acceptClickable} • ${scan.acceptBounds.toShortString()}"
            } else {
                ""
            }
            val card = RideCardParser.parse(platform, pkg, scan.lines, scan.swipe)
            val effectiveMinFare = liveMinFareOverride ?: rules.minFare

            val fareFound = card != null
            val parsedFare = card?.fareRupees
            val rideScreenDetected = acceptFound || fareFound
            val decision = when {
                parsedFare == null -> "NO_FARE"
                parsedFare >= effectiveMinFare -> "ELIGIBLE"
                else -> "REJECT"
            }

            val scanReason = when {
                card == null -> "No fare found on screen (${scan.lines.size} text lines read)"
                card.confidence == ReadConfidence.UNREADABLE -> "Unreadable ride card"
                parsedFare != null && parsedFare < effectiveMinFare ->
                    "Fare ₹$parsedFare below min ₹$effectiveMinFare"
                BuildConfig.DEBUG -> "Eligible (auto-tap disabled in DEBUG)"
                else -> ""
            }

            _diagnostics.update {
                it.copy(
                    scanStarted = true,
                    fareFound = fareFound,
                    parsedFareRupees = parsedFare,
                    acceptButtonFound = acceptFound,
                    acceptButtonLabel = scan.acceptLabel,
                    acceptButtonDetails = acceptDetails,
                    lastReason = scanReason
                )
            }

            Log.d(
                TAG,
                "ExtractedText | package=$pkg | visitedNodes=${scan.visitedNodes} | lines=${scan.lines.size} | text=${scan.lines.joinToString(" || ")}"
            )
            Log.i(
                TAG,
                "Detection | package=$pkg (${platform.displayName}) | rideScreenDetected=$rideScreenDetected | " +
                    "acceptFound=$acceptFound | acceptLabel=\"${scan.acceptLabel}\" | acceptInfo=\"$acceptDetails\" | " +
                    "fareFound=$fareFound | parsedFare=${parsedFare ?: "none"} | " +
                    "minFare=$effectiveMinFare | decision=$decision"
            )

            if (card == null) {
                Log.d(TAG, "Decision skipped | reason=no_fare_found | package=$pkg")
                return
            }
            if (card.confidence == ReadConfidence.UNREADABLE) {
                Log.d(TAG, "Decision skipped | reason=unreadable_card | package=$pkg")
                return
            }
            maybeDump(pkg, scan.lines, card.confidence.name)

            val signature = "$pkg:${card.fareRupees}:$acceptFound:${card.confidence}"
            val now = SystemClock.uptimeMillis()
            if (signature == lastSignature && now - lastSignatureAtMs < DEDUPE_MS) {
                Log.d(TAG, "Decision skipped | reason=duplicate_within_${DEDUPE_MS}ms | package=$pkg | fare=${card.fareRupees}")
                return
            }
            lastSignature = signature
            lastSignatureAtMs = now

            val isMatch = card.fareRupees >= effectiveMinFare

            if (BuildConfig.DEBUG) {
                Log.i(
                    TAG,
                    "SafeDiagnosticMode | package=$pkg | fare=₹${card.fareRupees} | minFare=₹$effectiveMinFare | " +
                        "decision=$decision | acceptFound=$acceptFound | autoTap=DISABLED_IN_DEBUG"
                )
            }

            // Never automatically tap Accept in DEBUG builds.
            val tapNode = if (BuildConfig.DEBUG) {
                null
            } else {
                scan.acceptNode.takeIf {
                    isMatch &&
                        rules.mode == EngineMode.TURBO_AUTO_ACCEPT &&
                        card.confidence != ReadConfidence.UNREADABLE &&
                        !card.isSwipeToAccept
                }
            }

            val tapJob = tapNode?.let { node ->
                tapOwnsNode = true
                scope.async {
                    delay(Random.nextLong(MIN_HUMAN_REACTION_DELAY_MS, MAX_HUMAN_REACTION_DELAY_MS + 1))
                    try { clickAccept(node) } finally { recycleCompat(node) }
                }
            }

            val tapped: Boolean? = tapJob?.await()
            val accepted = tapped == true
            if (accepted) onAutoAccepted()

            val code = when {
                accepted -> "AUTO_ACCEPTED"
                BuildConfig.DEBUG && isMatch -> "DIAGNOSTIC_ELIGIBLE"
                BuildConfig.DEBUG -> "DIAGNOSTIC_REJECT"
                isMatch -> "SAFE_ALERT_MATCH"
                else -> "SKIPPED_LOW_PAYOUT"
            }

            val log = RideLogEntity(
                platformId = platform.id,
                fareRupees = card.fareRupees,
                pickupKm = card.pickupKm ?: 0f,
                dropKm = card.dropKm ?: 0f,
                trueRatePerKm = card.trueRatePerKm,
                dropZoneName = card.dropLocationText.ifBlank { "—" },
                accepted = accepted,
                statusCode = code,
                fuelSavedRupees = 0,
                timestampMillis = System.currentTimeMillis()
            )

            if (!isEngineRunning) {
                Log.d(TAG, "Decision aborted | reason=engine_stopped_mid_scan | package=$pkg")
                return
            }

            if (card.confidence != ReadConfidence.UNREADABLE) {
                voiceAnnouncer?.announceRideDecision(
                    log = log.copy(accepted = accepted || isMatch),
                    enabled = rules.voiceEnabled
                )
            }

            try {
                AppDatabase.getInstance(applicationContext).coPilotDao().insertRideLog(log)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        } finally {
            if (!tapOwnsNode) recycleCompat(acceptNode)
            recycleCompat(root)
        }
    }

    private fun onAutoAccepted() {
        prefs.edit()
            .putString(KEY_AUTO_DATE, dayKey())
            .putInt(CoPilotRepository.KEY_TODAY_AUTO_ACCEPTS, todayAutoCount() + 1)
            .apply()
    }

    // --------------------------------------------------------- screen reading

    private fun findInspectableRootFor(pkg: String): AccessibilityNodeInfo? {
        val candidates = ArrayList<AccessibilityNodeInfo>(4)
        rootInActiveWindow?.let { active ->
            if (active.packageName?.toString() == pkg) {
                candidates += active
            } else {
                recycleCompat(active)
            }
        }
        for (w in windows) {
            val r = w.root ?: continue
            if (r.packageName?.toString() == pkg) {
                candidates += r
            } else {
                recycleCompat(r)
            }
        }
        if (candidates.isEmpty()) return null

        for (i in candidates.indices) {
            val candidate = candidates[i]
            if (hasAcceptCandidate(candidate)) {
                for (j in candidates.indices) {
                    if (j != i) recycleCompat(candidates[j])
                }
                return candidate
            }
        }

        for (j in 1 until candidates.size) {
            recycleCompat(candidates[j])
        }
        return candidates[0]
    }

    private fun hasAcceptCandidate(root: AccessibilityNodeInfo): Boolean {
        for (word in RideCardParser.ACCEPT_WORDS) {
            val found = root.findAccessibilityNodeInfosByText(word)
            val any = !found.isNullOrEmpty()
            found?.forEach { recycleCompat(it) }
            if (any) return true
        }
        return false
    }

    private fun collectScreen(root: AccessibilityNodeInfo, pkg: String): ScreenScan {
        val lines = ArrayList<String>(48)
        var accept: AccessibilityNodeInfo? = null
        var acceptLabel = ""
        var acceptClass = ""
        var acceptClickable = false
        var acceptBounds: Rect? = null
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
                            Log.i(
                                TAG,
                                "AcceptButtonDetected | package=$pkg | text=\"$matchedAcceptText\" | " +
                                    "class=$cls | clickable=${clickableNode.isClickable} | " +
                                    "enabled=${clickableNode.isEnabled} | bounds=${bounds.toShortString()}"
                            )
                        } else {
                            val nodeBounds = Rect().also { node.getBoundsInScreen(it) }
                            Log.d(
                                TAG,
                                "IgnoredAcceptText | package=$pkg | text=\"$matchedAcceptText\" | " +
                                    "class=${node.className} | clickable=${node.isClickable} | " +
                                    "bounds=${nodeBounds.toShortString()} | reason=no_clickable_button_parent"
                            )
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
            swipe = swipe,
            visitedNodes = visited
        )
    }

    /**
     * Walks up from [startNode] (text/description leaf) to find an enabled clickable button container
     * with valid on-screen button bounds. Returns null if no clickable parent exists.
     */
    private fun resolveClickableButtonNode(startNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = startNode
        var hops = 0
        while (current != null && hops <= MAX_BUTTON_PARENT_HOPS) {
            if (current.isClickable && current.isEnabled) {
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

    private fun clickAccept(node: AccessibilityNodeInfo): Boolean {
        if (!node.refresh()) return false
        var target: AccessibilityNodeInfo? = node
        var hops = 0
        while (target != null && !target.isClickable && hops < 4) {
            target = target.parent
            hops++
        }
        if (target != null && target.isClickable && target.isEnabled &&
            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        ) return true

        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.width() < 24 || r.height() < 24) return false
        val (x, y) = computeHumanizedTapCoordinates(r)
        return performHumanizedAutoAcceptTap(x, y, Random.nextLong(MIN_TOUCH_STROKE_MS, MAX_TOUCH_STROKE_MS + 1))
    }

    fun computeHumanizedTapCoordinates(bounds: Rect): Pair<Float, Float> {
        val width = bounds.width().coerceAtLeast(10)
        val height = bounds.height().coerceAtLeast(10)
        val innerLeft = bounds.left + width * 0.20f
        val innerRight = (bounds.right - width * 0.20f).coerceAtLeast(innerLeft + 1f)
        val innerTop = bounds.top + height * 0.20f
        val innerBottom = (bounds.bottom - height * 0.20f).coerceAtLeast(innerTop + 1f)
        val baseX = innerLeft + Random.nextFloat() * (innerRight - innerLeft)
        val baseY = innerTop + Random.nextFloat() * (innerBottom - innerTop)
        val jx = Random.nextInt(-MAX_PIXEL_JITTER_PX, MAX_PIXEL_JITTER_PX + 1).toFloat()
        val jy = Random.nextInt(-MAX_PIXEL_JITTER_PX, MAX_PIXEL_JITTER_PX + 1).toFloat()
        return Pair(
            min(max(baseX + jx, bounds.left + 4f), bounds.right - 4f),
            min(max(baseY + jy, bounds.top + 4f), bounds.bottom - 4f)
        )
    }

    fun performHumanizedAutoAcceptTap(x: Float, y: Float, strokeDurationMs: Long): Boolean {
        val safeDuration = strokeDurationMs.coerceIn(MIN_TOUCH_STROKE_MS, MAX_TOUCH_STROKE_MS)
        val slide = Random.nextInt(MIN_THUMB_SLIDE_PX, MAX_THUMB_SLIDE_PX + 1).toFloat()
        val dirX = if (Random.nextBoolean()) 1f else -1f
        val dirY = if (Random.nextBoolean()) 1f else -1f
        val endX = x + dirX * slide * 0.7f
        val endY = y + dirY * slide * 0.7f
        val path = Path().apply {
            moveTo(x, y)
            quadTo((x + endX) / 2f + dirY * 2f, (y + endY) / 2f - dirX * 2f, endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, safeDuration))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    // ---------------------------------------------------------------- helpers

    private fun loadRules(): Rules {
        val modeName = prefs.getString(CoPilotRepository.KEY_ENGINE_MODE, EngineMode.TURBO_AUTO_ACCEPT.name)
        return Rules(
            minFare = prefs.getInt(CoPilotRepository.KEY_MIN_PAYOUT, CoPilotRepository.DEFAULT_MIN_PAYOUT),
            voiceEnabled = prefs.getBoolean(CoPilotRepository.KEY_TTS_ENABLED, true),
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
        _diagnostics.update {
            it.copy(serviceConnected = false, engineRunning = false)
        }
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener) }
        mainHandler.removeCallbacksAndMessages(null)
        voiceAnnouncer?.shutdown()
        scope.cancel()
        workerDispatcher.close()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RideAccessibilitySvc"
        private const val KEY_AUTO_DATE = "today_auto_accept_date"

        const val MIN_HUMAN_REACTION_DELAY_MS = 180L
        const val MAX_HUMAN_REACTION_DELAY_MS = 240L
        const val MIN_TOUCH_STROKE_MS = 45L
        const val MAX_TOUCH_STROKE_MS = 95L
        const val MAX_PIXEL_JITTER_PX = 16
        const val MIN_THUMB_SLIDE_PX = 4
        const val MAX_THUMB_SLIDE_PX = 9

        private const val MIN_SCAN_GAP_MS = 80L
        private const val MAX_NODES = 1200
        private const val MAX_DEPTH = 40
        private const val MAX_BUTTON_PARENT_HOPS = 5
        private const val DEDUPE_MS = 3000L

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

        val SUPPORTED_GIG_PACKAGES: Set<String> = GigPlatform.entries.map { it.packageName }.toSet()

        @Volatile var activePackageNames: Set<String> = SUPPORTED_GIG_PACKAGES
            private set
        @Volatile var autoPauseOtherApps: Boolean = false
            private set
        @Volatile var pausedByAcceptedPackage: String? = null
            private set

        fun clearDiagnostics() {
            _diagnostics.value = DiagnosticSnapshot(
                serviceConnected = isServiceActive,
                engineRunning = isEngineRunning && isServiceActive
            )
        }

        fun updateMinFare(minFare: Int) {
            liveMinFareOverride = minFare.coerceIn(
                CoPilotRepository.MIN_PAYOUT_FLOOR,
                CoPilotRepository.MAX_PAYOUT_CEIL
            )
        }

        fun updateActiveBinding(
            engineRunning: Boolean,
            selectedPackages: Set<String>,
            autoPauseOthers: Boolean = false,
            activeTripPackage: String? = null
        ) {
            isEngineRunning = engineRunning
            activePackageNames = selectedPackages + SUPPORTED_GIG_PACKAGES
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
            liveMinFareOverride = prefs.getInt(
                CoPilotRepository.KEY_MIN_PAYOUT,
                CoPilotRepository.DEFAULT_MIN_PAYOUT
            )
            val saved: Set<String>? = try {
                prefs.getStringSet(CoPilotRepository.KEY_SELECTED_PACKAGE_NAMES, null)?.toSet()
            } catch (_: ClassCastException) {
                prefs.getString(CoPilotRepository.KEY_SELECTED_PACKAGE_NAMES, null)
                    ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
            }
            activePackageNames = if (saved.isNullOrEmpty()) {
                SUPPORTED_GIG_PACKAGES
            } else {
                saved + SUPPORTED_GIG_PACKAGES
            }
            _engineActive.value = isEngineRunning && isServiceActive
            _diagnostics.update {
                it.copy(
                    serviceConnected = isServiceActive,
                    engineRunning = isEngineRunning && isServiceActive
                )
            }
        }
    }
}
