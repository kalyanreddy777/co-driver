package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.example.data.EngineMode
import com.example.data.RideLogEntity
import com.example.data.VehiclePreset
import java.util.Locale

/**
 * Natural Telugu Spoken Voice Module.
 * Configures Android TextToSpeech with Locale("te", "IN"), speechRate = 0.92f,
 * and pitch = 1.02f so spoken Telugu sounds clear and authentic over traffic noise
 * and Bluetooth earphones using natural conversational phrases drivers use daily.
 */
class VoiceAnnouncer(context: Context) {
    private var tts: TextToSpeech? = null
    private var isReady: Boolean = false
    private val teluguLocale: Locale = Locale("te", "IN")
    private val indianEnglishLocale: Locale = Locale("en", "IN")

    companion object {
        const val TELUGU_SPEECH_RATE = 0.92f
        const val TELUGU_VOICE_PITCH = 1.02f

        fun formatGoodRideAcceptedPhrase(ratePerKm: Int): String =
            "కిలోమీటరుకు $ratePerKm రూపాయలు, మంచి రైడ్ ఓకే చేశాను."

        fun formatGoodRideSafeAlertPhrase(ratePerKm: Int): String =
            "కిలోమీటరుకు $ratePerKm రూపాయలు, మంచి రైడ్ — వెంటనే యాక్సెప్ట్ చేయండి!"

        fun formatLongPickupSkippedPhrase(pickupKmText: String): String =
            "పికప్ $pickupKmText కిలోమీటర్లు దూరం ఉంది, స్కిప్ చేశాను."

        fun formatLowRateSkippedPhrase(ratePerKm: Int): String =
            "కిలోమీటరుకు $ratePerKm రూపాయలే వస్తోంది, లాభం లేదు — స్కిప్ చేశాను."

        fun formatDeadZoneWarningPhrase(): String =
            "ఇది డెడ్ జోన్ ఏరియా, రిటర్న్ రైడ్ దొరకదు — స్కిప్ చేశాను."

        fun formatUpiPaymentReceivedPhrase(amountRupees: Int, appNameTe: String = "ఫోన్ పే"): String =
            "$appNameTe లో $amountRupees రూపాయలు జమ అయ్యాయి."
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                configureNaturalTeluguVoice()
            }
        }
    }

    fun announceRideDecision(
        log: RideLogEntity,
        mode: EngineMode = EngineMode.TURBO_AUTO_ACCEPT,
        enabled: Boolean = true
    ): String {
        val rateInt = log.trueRatePerKm.toInt()
        val pickupFormatted = if (log.pickupKm % 1f == 0f) {
            log.pickupKm.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", log.pickupKm)
        }

        val teluguScript = when {
            log.accepted && mode == EngineMode.SAFE_COPILOT -> {
                formatGoodRideSafeAlertPhrase(rateInt)
            }
            log.accepted -> {
                formatGoodRideAcceptedPhrase(rateInt)
            }
            log.statusCode == "SKIPPED_DEAD_ZONE" -> {
                formatDeadZoneWarningPhrase()
            }
            log.statusCode == "SKIPPED_FAR_PICKUP" -> {
                formatLongPickupSkippedPhrase(pickupFormatted)
            }
            else -> {
                formatLowRateSkippedPhrase(rateInt)
            }
        }

        val phoneticFallback = when {
            log.accepted && mode == EngineMode.SAFE_COPILOT -> {
                "Kilometer ki $rateInt roopaayalu, manchi ride — ventane accept cheyandi!"
            }
            log.accepted -> {
                "Kilometer ki $rateInt roopaayalu, manchi ride okay cheshaanu."
            }
            log.statusCode == "SKIPPED_DEAD_ZONE" -> {
                "Idi dead zone area, return ride dorakadu — skip cheshaanu."
            }
            log.statusCode == "SKIPPED_FAR_PICKUP" -> {
                "Pickup $pickupFormatted kilometers dooram undi, skip cheshaanu."
            }
            else -> {
                "Kilometer ki $rateInt roopaayale vasthondi, laabham ledu — skip cheshaanu."
            }
        }

        if (enabled && isReady) {
            speakNativeTelugu(teluguScript, phoneticFallback)
        }
        return teluguScript
    }

    fun announceUpiVerification(
        amountRupees: Int,
        appName: String = "PhonePe"
    ): String {
        val appSpoken = when {
            appName.contains("GPay", ignoreCase = true) || appName.contains("Google", ignoreCase = true) -> "గూగుల్ పే"
            appName.contains("Paytm", ignoreCase = true) -> "పేటీఎం"
            else -> "ఫోన్ పే"
        }

        val teluguScript = formatUpiPaymentReceivedPhrase(amountRupees, appSpoken)
        val phoneticFallback = "PhonePe lo $amountRupees roopaayalu jama ayyaayi."

        if (isReady) {
            speakNativeTelugu(teluguScript, phoneticFallback)
        }
        return teluguScript
    }

    fun announcePresetSelected(preset: VehiclePreset): String {
        val teluguScript =
            "${preset.titleTe} రూల్స్ సెట్ అయ్యాయి. కనీసం ${preset.minPayout} రూపాయలు, కిలోమీటరుకు ${preset.minRatePerKm} రూపాయలు."
        val phoneticFallback =
            "${preset.titleEn} rules set ayyaayi. Kaneesam ${preset.minPayout} roopaayalu, kilometer ki ${preset.minRatePerKm} roopaayalu."

        if (isReady) {
            speakNativeTelugu(teluguScript, phoneticFallback)
        }
        return teluguScript
    }

    fun announceEngineToggle(running: Boolean) {
        val teluguScript = if (running) {
            "ఇంజిన్ ఆన్ అయ్యింది. మంచి రైడ్ రాగానే అలర్ట్ ఇస్తాను."
        } else {
            "ఇంజిన్ ఆఫ్ అయ్యింది."
        }
        val phoneticFallback = if (running) {
            "Engine on ayyindi. Manchi ride raagaane alert isthaanu."
        } else {
            "Engine off ayyindi."
        }

        if (isReady) {
            speakNativeTelugu(teluguScript, phoneticFallback)
        }
    }

    fun announceModeChange(isAutoAccept: Boolean) {
        val teluguScript = if (isAutoAccept) {
            "స్మార్ట్ టర్బో మోడ్ ఆన్ అయ్యింది. మంచి రైడ్ రాగానే ఆటోమేటిక్ గా యాక్సెప్ట్ అవుతుంది."
        } else {
            "సేఫ్ కో-పైలట్ మోడ్ ఆన్ అయ్యింది. మంచి రైడ్ రాగానే వాయిస్ చెప్తాను, మీరే యాక్సెప్ట్ నొక్కండి."
        }
        val phoneticFallback = if (isAutoAccept) {
            "Smart Turbo Mode on ayyindi. Manchi ride raagaane automatic gaa accept avuthundi."
        } else {
            "Safe Co-Pilot Mode on ayyindi. Manchi ride raagaane voice chepthaanu, meere accept nokkandi."
        }

        if (isReady) {
            speakNativeTelugu(teluguScript, phoneticFallback)
        }
    }

    fun speakScreenGuide(tabIndex: Int): String {
        val (teluguScript, phoneticFallback) = when (tabIndex) {
            0 -> Pair(
                "మీరు వాడే యాప్స్ సెలెక్ట్ చేసి, స్టార్ట్ ఇంజిన్ బటన్ నొక్కండి.",
                "Meeru vaade apps select chesi, Start Engine button nokkandi."
            )
            1 -> Pair(
                "ఇక్కడ కిలోమీటరుకు ఎంత రేటు కావాలో, పికప్ ఎంత దూరం ఉండాలో సెట్ చేసుకోండి.",
                "Ikkada kilometer ki entha rate kaavaalo, pickup entha dooram undaalo set chesukondi."
            )
            2 -> Pair(
                "ఈరోజు యాక్సెప్ట్ అయిన రైడ్స్, వచ్చిన సంపాదన, ఇంకా స్కిప్ చేసిన రైడ్స్ ఇక్కడ చూడండి.",
                "Eeroju accept ayina rides, vachina sampaadana, inkaa skip chesina rides ikkada choodandi."
            )
            else -> Pair(
                "ఇక్కడ పది రూపాయల రోజు పాస్ లేదా తొంభై తొమ్మిది రూపాయల నెల పాస్ ఆన్ చేసుకోవచ్చు.",
                "Ikkada padi roopaayala roju pass ledaa thombhai thommidi roopaayala nela pass on chesukovachu."
            )
        }

        if (isReady) {
            speakNativeTelugu(teluguScript, phoneticFallback)
        }
        return teluguScript
    }

    fun announcePassActivated(isDaily10: Boolean) {
        val teluguScript = if (isDaily10) {
            "పది రూపాయల డైలీ పాస్ యాక్టివేట్ అయ్యింది."
        } else {
            "ముప్పై రోజుల ప్రో పాస్ యాక్టివేట్ అయ్యింది."
        }
        val phoneticFallback = if (isDaily10) {
            "Padi roopaayala daily pass activate ayyindi."
        } else {
            "Muppai rojula pro pass activate ayyindi."
        }

        if (isReady) {
            speakNativeTelugu(teluguScript, phoneticFallback)
        }
    }

    private fun configureNaturalTeluguVoice(): Boolean {
        val engine = tts ?: return false
        val avail = engine.isLanguageAvailable(teluguLocale)
        val hasNativeTelugu = avail >= TextToSpeech.LANG_AVAILABLE

        val activeLocale = if (hasNativeTelugu) teluguLocale else indianEnglishLocale
        engine.setLanguage(activeLocale)

        try {
            val voices = engine.voices
            if (voices != null) {
                val matchingVoices = voices.filter {
                    it.locale.language.equals(activeLocale.language, ignoreCase = true)
                }
                val preferredVoice: Voice? = matchingVoices.firstOrNull { voice ->
                    val name = voice.name.lowercase(Locale.ROOT)
                    name.contains("te-in") && !voice.isNetworkConnectionRequired
                } ?: matchingVoices.firstOrNull { !it.isNetworkConnectionRequired }
                    ?: matchingVoices.firstOrNull()

                if (preferredVoice != null) {
                    engine.voice = preferredVoice
                }
            }
        } catch (_: Exception) {
        }

        engine.setSpeechRate(TELUGU_SPEECH_RATE)
        engine.setPitch(TELUGU_VOICE_PITCH)
        return hasNativeTelugu
    }

    private fun speakNativeTelugu(teluguScript: String, phoneticFallback: String) {
        val engine = tts ?: return
        val hasNativeTelugu = configureNaturalTeluguVoice()
        val textToSpeak = if (hasNativeTelugu) teluguScript else phoneticFallback
        engine.speak(
            textToSpeak,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "copilot_te_in_${System.currentTimeMillis()}"
        )
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
