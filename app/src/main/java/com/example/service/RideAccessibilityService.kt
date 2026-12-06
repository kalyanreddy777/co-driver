package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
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
import com.example.data.ZoneType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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

private data class Rules(
    val minFare: Int = 120,
    val minRatePerKm: Int = 13,
    val maxPickupKm: Float = 1.5f,
    val dailyLimit: Int = 25,
    val voiceEnabled: Boolean = true,
    val mode: EngineMode = EngineMode.SAFE_COPILOT
)

private class ScreenScan(
    val lines: List<String>,
    val acceptNode: AccessibilityNodeInfo?,
    val swipe: Boolean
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
    private var pill: AccessibilityPill? = null
    private lateinit var prefs: SharedPreferences

    @Volatile private var rules = Rules()
    @Volatile private var blockedZones: List<String> = emptyList()
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        rules = loadRules()
    }

    private val scanInFlight = AtomicBoolean(false)
    @Volatile private var pendingPkg: String? = null
    @Volatile private var lastScanStartMs = 0L
    private var trailingPkg: String? = null
    private val trailingScan = Runnable { trailingPkg?.let { requestScan(it) } }

    @Volatile private var lastSignature = ""
    @Volatile private var lastSignatureAtMs = 0L
    @Volatile private var lastDumpAtMs = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceActive = true
        prefs = applicationContext.getSharedPreferences(CoPilotRepository.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        rules = loadRules()
        voiceAnnouncer = VoiceAnnouncer(applicationContext)
        pill = AccessibilityPill(this)
        syncConfigFromPrefs(applicationContext)

        // Use the zones the driver actually set in the Rules screen.
        scope.launch {
            try {
                AppDatabase.getInstance(applicationContext).coPilotDao().observeZoneTags().collect { tags ->
                    blockedZones = tags
                        .filter { it.zoneType == ZoneType.BLOCKED.name && it.name.isNotBlank() }
                        .map { it.name }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "zone observer failed: ${e.message}")
            }
        }
    }

    // ---------------------------------------------------------------- events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (!isEngineRunning) return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            e.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg !in activePackageNames || isPausedFor(pkg)) return

        val now = SystemClock.uptimeMillis()
        if (now - lastScanStartMs >= MIN_SCAN_GAP_MS) {
            requestScan(pkg)
        } else {
            // Burst of events: scan once more after it settles so the final popup state is never missed.
            trailingPkg = pkg
            mainHandler.removeCallbacks(trailingScan)
            mainHandler.postDelayed(trailingScan, MIN_SCAN_GAP_MS)
        }
    }

    private fun requestScan(pkg: String) {
        if (!scanInFlight.compareAndSet(false, true)) {
            pendingPkg = pkg
            return
        }
        lastScanStartMs = SystemClock.uptimeMillis()
        scope.launch {
            try {
                scanAndDecide(pkg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "scan failed: ${e.message}")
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
        val platform = GigPlatform.fromPackageName(pkg) ?: return
        val root = findRootFor(pkg) ?: return
        var acceptNode: AccessibilityNodeInfo? = null
        var tapOwnsNode = false
        try {
            if (!hasAcceptCandidate(root)) return          // cheap gate: no Accept button = no popup

            val scan = collectScreen(root)
            acceptNode = scan.acceptNode
            val card = RideCardParser.parse(platform, pkg, scan.lines, scan.swipe) ?: return
            maybeDump(pkg, scan.lines, card.confidence.name)

            val signature = "$pkg:${card.fareRupees}:${card.pickupKm}:${card.dropKm}:${card.confidence}"
            val now = SystemClock.uptimeMillis()
            if (signature == lastSignature && now - lastSignatureAtMs < DEDUPE_MS) return
            lastSignature = signature
            lastSignatureAtMs = now

            val r = rules
            val rate = card.trueRatePerKm
            val rateInt = rate.toInt()

            val status = when {
                card.confidence == ReadConfidence.UNREADABLE -> "UNREADABLE"
                blockedZones.any { card.dropLocationText.contains(it, ignoreCase = true) } -> "SKIPPED_DEAD_ZONE"
                (card.pickupKm ?: 0f) > r.maxPickupKm -> "SKIPPED_FAR_PICKUP"
                card.fareRupees < r.minFare -> "SKIPPED_LOW_PAYOUT"
                rate < r.minRatePerKm -> "SKIPPED_LOW_RATE"
                else -> "MATCH"
            }
            val isMatch = status == "MATCH"

            // Auto-tap only for a fully, explicitly read ride, a tap-style button, and under the daily cap.
            val tapNode = scan.acceptNode.takeIf {
                isMatch &&
                    r.mode == EngineMode.TURBO_AUTO_ACCEPT &&
                    card.confidence == ReadConfidence.FULL &&
                    !card.isSwipeToAccept &&
                    todayAutoCount() < r.dailyLimit
            }

            // 1) Start the tap FIRST. Everything else (pill, voice, DB) happens while its short delay runs.
            val tapJob = tapNode?.let { node ->
                tapOwnsNode = true
                scope.async {
                    delay(Random.nextLong(MIN_HUMAN_REACTION_DELAY_MS, MAX_HUMAN_REACTION_DELAY_MS + 1))
                    try { clickAccept(node) } finally { recycleCompat(node) }
                }
            }

            // 2) Pill
            val pillText = when (status) {
                "UNREADABLE" -> "COULDN'T READ RIDE — DECIDE YOURSELF"
                "SKIPPED_DEAD_ZONE" -> "SKIP — DEAD ZONE"
                "SKIPPED_FAR_PICKUP" -> "SKIP — FAR PICKUP"
                "SKIPPED_LOW_PAYOUT", "SKIPPED_LOW_RATE" -> "SKIP — LOW ₹/KM (₹$rateInt)"
                else -> when {
                    tapJob != null -> "ACCEPTING ₹${card.fareRupees} (₹$rateInt/km)"
                    card.confidence == ReadConfidence.GUESSED -> "UNVERIFIED ₹${card.fareRupees} (₹$rateInt/km) — CHECK"
                    card.isSwipeToAccept -> "GOOD ₹${card.fareRupees} (₹$rateInt/km) — SWIPE"
                    else -> "GOOD ₹${card.fareRupees} (₹$rateInt/km) — TAP ACCEPT"
                }
            }
            val positive: Boolean? = when {
                status == "UNREADABLE" || card.confidence == ReadConfidence.GUESSED -> null
                else -> isMatch
            }
            pill?.show(pillText, positive)

            if (status == "UNREADABLE") return

            // 3) Wait for the tap result (if any) and record honestly what happened.
            val tapped: Boolean? = tapJob?.await()
            if (tapped == false) {
                pill?.show("TAP FAILED — TAP ACCEPT NOW", true)
            }
            val accepted = tapped == true
            if (accepted) onAutoAccepted(card)

            val code = when {
                accepted -> "AUTO_ACCEPTED"
                isMatch -> "SAFE_ALERT_MATCH"
                else -> status
            }
            val estimatedFuelSaved = if (!isMatch) {
                ((card.pickupKm ?: 0f) + (card.dropKm ?: 0f) * 0.45f).times(6.5f).toInt().coerceIn(20, 65)
            } else 0

            val log = RideLogEntity(
                platformId = platform.id,
                fareRupees = card.fareRupees,
                pickupKm = card.pickupKm ?: 0f,
                dropKm = card.dropKm ?: 0f,
                trueRatePerKm = rate,
                dropZoneName = card.dropLocationText.ifBlank { "—" },
                accepted = accepted,
                statusCode = code,
                fuelSavedRupees = estimatedFuelSaved,
                timestampMillis = System.currentTimeMillis()
            )

            // Voice only for fully-read rides (never speak a guess as fact).
            if (card.confidence == ReadConfidence.FULL) {
                val voiceMode = if (accepted) EngineMode.TURBO_AUTO_ACCEPT else EngineMode.SAFE_COPILOT
                voiceAnnouncer?.announceRideDecision(
                    log = log.copy(accepted = accepted || isMatch),
                    mode = voiceMode,
                    enabled = r.voiceEnabled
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

    private fun onAutoAccepted(card: ParsedRideCard) {
        val edit = prefs.edit()
            .putString(KEY_AUTO_DATE, dayKey())
            .putInt(CoPilotRepository.KEY_TODAY_AUTO_ACCEPTS, todayAutoCount() + 1)
            .putInt(CoPilotRepository.KEY_CONSECUTIVE_SKIPS, 0)
            .putBoolean(CoPilotRepository.KEY_COOLDOWN_PAUSED, false)   // old cooldown deadlock is gone
        if (autoPauseOtherApps) {
            pausedByAcceptedPackage = card.packageName
            pausedAtMs = SystemClock.elapsedRealtime()
            edit.putString(CoPilotRepository.KEY_ACTIVE_TRIP_PLATFORM, card.platform.id)
        }
        edit.apply()
    }

    // --------------------------------------------------------- screen reading

    /** The popup may live in an overlay window of the driver app, not the "active" window. */
    private fun findRootFor(pkg: String): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null) {
            if (active.packageName?.toString() == pkg) return active
            recycleCompat(active)
        }
        for (w in windows) {
            val r = w.root ?: continue
            if (r.packageName?.toString() == pkg) return r
            recycleCompat(r)
        }
        return null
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

    private fun collectScreen(root: AccessibilityNodeInfo): ScreenScan {
        val lines = ArrayList<String>(48)
        var accept: AccessibilityNodeInfo? = null
        var swipe = false
        var budget = MAX_NODES

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (budget <= 0 || depth > MAX_DEPTH) return
            budget--
            val text = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
            if (text.isNotEmpty() && text.length <= 120 && node.isVisibleToUser) {
                lines += text
                if (RideCardParser.isSwipeLabel(text)) swipe = true
                else if (accept == null && RideCardParser.isAcceptLabel(text)) accept = node
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
                if (child !== accept) recycleCompat(child)
            }
        }
        walk(root, 0)
        return ScreenScan(lines, accept, swipe)
    }

    // --------------------------------------------------------------- clicking

    /** Prefer a real click action on the button (fast, exact); fall back to the humanized gesture. */
    private fun clickAccept(node: AccessibilityNodeInfo): Boolean {
        if (!node.refresh()) return false   // popup already gone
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
        val modeName = prefs.getString(CoPilotRepository.KEY_ENGINE_MODE, EngineMode.SAFE_COPILOT.name)
        return Rules(
            minFare = prefs.getInt(CoPilotRepository.KEY_MIN_PAYOUT, 120),
            minRatePerKm = prefs.getInt(CoPilotRepository.KEY_MIN_RATE_KM, 13),
            maxPickupKm = prefs.getFloat(CoPilotRepository.KEY_MAX_PICKUP_KM, 1.5f),
            dailyLimit = prefs.getInt(CoPilotRepository.KEY_DAILY_AUTO_LIMIT, 25),
            voiceEnabled = prefs.getBoolean(CoPilotRepository.KEY_TTS_ENABLED, true),
            mode = runCatching { EngineMode.valueOf(modeName ?: "") }.getOrDefault(EngineMode.SAFE_COPILOT)
        )
    }

    private fun dayKey(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    /** Daily counter that actually resets each day. */
    private fun todayAutoCount(): Int {
        val today = dayKey()
        if (prefs.getString(KEY_AUTO_DATE, "") != today) {
            prefs.edit().putString(KEY_AUTO_DATE, today)
                .putInt(CoPilotRepository.KEY_TODAY_AUTO_ACCEPTS, 0).apply()
            return 0
        }
        return prefs.getInt(CoPilotRepository.KEY_TODAY_AUTO_ACCEPTS, 0)
    }

    private fun isPausedFor(pkg: String): Boolean {
        val p = pausedByAcceptedPackage ?: return false
        if (!autoPauseOtherApps || p == pkg) return false
        if (SystemClock.elapsedRealtime() - pausedAtMs > AUTO_PAUSE_MAX_MS) {
            pausedByAcceptedPackage = null   // safety net so a forgotten pause can't last forever
            return false
        }
        return true
    }

    @Suppress("DEPRECATION")
    private fun recycleCompat(node: AccessibilityNodeInfo?) {
        if (node != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            try { node.recycle() } catch (_: Exception) {}
        }
    }

    /** Debug builds only: saves the text the parser saw, so we can tune it per app from real popups. */
    private fun maybeDump(pkg: String, lines: List<String>, tag: String) {
        if (!BuildConfig.DEBUG) return
        val now = SystemClock.uptimeMillis()
        if (now - lastDumpAtMs < 4000L) return
        lastDumpAtMs = now
        val body = lines.mapIndexed { i, s -> "$i: $s" }.joinToString("\n")
        Log.d(TAG, "DUMP[$tag] $pkg\n$body")
        runCatching { File(filesDir, "last_popup_$pkg.txt").writeText("[$tag]\n$body") }
    }

    override fun onInterrupt() {
        Log.w(TAG, "RideAccessibilityService interrupted.")
    }

    override fun onDestroy() {
        isServiceActive = false
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener) }
        mainHandler.removeCallbacksAndMessages(null)
        pill?.remove()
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
        private const val MAX_NODES = 300
        private const val MAX_DEPTH = 25
        private const val DEDUPE_MS = 3000L
        private const val AUTO_PAUSE_MAX_MS = 60L * 60L * 1000L

        @Volatile var isServiceActive: Boolean = false
            private set
        @Volatile var isEngineRunning: Boolean = false
            private set

        val SUPPORTED_GIG_PACKAGES: Set<String> = GigPlatform.entries.map { it.packageName }.toSet()

        @Volatile var activePackageNames: Set<String> = SUPPORTED_GIG_PACKAGES
            private set
        @Volatile var autoPauseOtherApps: Boolean = true
            private set
        @Volatile var pausedByAcceptedPackage: String? = null
            private set
        @Volatile private var pausedAtMs: Long = 0L

        fun updateActiveBinding(
            engineRunning: Boolean,
            selectedPackages: Set<String>,
            autoPauseOthers: Boolean,
            activeTripPackage: String? = pausedByAcceptedPackage
        ) {
            isEngineRunning = engineRunning
            activePackageNames = selectedPackages
            autoPauseOtherApps = autoPauseOthers
            pausedByAcceptedPackage = if (engineRunning) activeTripPackage else null
        }

        fun clearAutoPausedTrip() {
            pausedByAcceptedPackage = null
        }

        fun syncConfigFromPrefs(context: Context) {
            val prefs = context.getSharedPreferences(CoPilotRepository.PREFS_NAME, Context.MODE_PRIVATE)
            isEngineRunning = prefs.getBoolean(CoPilotRepository.KEY_ENGINE_RUNNING, false)
            autoPauseOtherApps = prefs.getBoolean(CoPilotRepository.KEY_AUTO_PAUSE_OTHERS, true)
            val saved: Set<String>? = try {
                prefs.getStringSet(CoPilotRepository.KEY_SELECTED_PACKAGE_NAMES, null)?.toSet()
            } catch (_: ClassCastException) {
                prefs.getString(CoPilotRepository.KEY_SELECTED_PACKAGE_NAMES, null)
                    ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
            }
            if (!saved.isNullOrEmpty()) activePackageNames = saved
        }
    }
}
