package com.example.service

/**
 * Runtime defense-in-depth policy enforcing strict app allowlisting, payment/banking isolation,
 * and authorized-click verification for RideAccessibilityService.
 */
object AccessibilitySafetyPolicy {

    val SUPPORTED_DRIVER_PACKAGES: Set<String> = RideOfferValidators.SUPPORTED_RIDE_PACKAGES

    private val BLOCKED_SENSITIVE_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app",                        // PhonePe
        "net.one97.paytm",                        // Paytm
        "in.org.npci.upiapp",                     // BHIM UPI
        "com.dreamplug.androidapp",               // CRED
        "com.csam.icici.bank.imobile",            // iMobile Pay
        "com.snapwork.hdfc",                      // HDFC MobileBanking
        "com.sbi.lotusintouch",                   // YONO SBI
        "com.sbi.SBIFreedomPlus",                 // YONO Lite SBI
        "com.axis.mobile",                        // Axis Mobile
        "com.msf.kbank.mobile",                   // Kotak Mobile Banking
        "com.android.systemui",
        "com.android.settings",
        "com.android.vending",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller"
    )

    private val SENSITIVE_PACKAGE_TOKENS: List<String> = listOf(
        "paisa", "upi", "paytm", "phonepe", "bhim", "gpay",
        "wallet", "bank", "banking", "netbanking",
        "credential", "keystore", "authenticator", "password", "autofill"
    )

    fun isPaymentOrSensitivePackage(pkg: String?): Boolean {
        val cleaned = pkg?.trim()?.lowercase().orEmpty()
        if (cleaned.isBlank()) return true
        if (cleaned in BLOCKED_SENSITIVE_PACKAGES) return true
        return SENSITIVE_PACKAGE_TOKENS.any { token -> cleaned.contains(token) }
    }

    fun isVerifiedSupportedDriverApp(
        activeWindowPkg: String?,
        eventPkg: String?,
        selfPackage: String?
    ): Boolean {
        val active = activeWindowPkg?.trim().orEmpty()
        if (active.isBlank()) return false
        if (!selfPackage.isNullOrBlank() && active == selfPackage.trim()) return false
        if (isPaymentOrSensitivePackage(active)) return false
        if (active !in SUPPORTED_DRIVER_PACKAGES) return false

        val evt = eventPkg?.trim().orEmpty()
        if (evt.isNotBlank()) {
            if (isPaymentOrSensitivePackage(evt)) return false
            if (evt != active) return false
        }
        return true
    }

    fun resolveSafeActivePackage(
        activeRootPkg: String?,
        eventPkg: String?,
        selfPackage: String?
    ): String? {
        if (!isVerifiedSupportedDriverApp(activeRootPkg, eventPkg, selfPackage)) {
            return null
        }
        return activeRootPkg?.trim()
    }

    fun canExecuteAcceptAction(
        activeWindowPkg: String?,
        nodePkg: String?,
        engineRunning: Boolean,
        isDebugBuild: Boolean,
        autoAcceptEnabled: Boolean
    ): Boolean {
        if (isDebugBuild) return false
        if (!engineRunning || !autoAcceptEnabled) return false
        if (!isVerifiedSupportedDriverApp(activeWindowPkg, nodePkg, null)) return false
        return true
    }
}
