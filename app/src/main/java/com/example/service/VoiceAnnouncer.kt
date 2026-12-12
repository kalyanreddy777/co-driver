package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.example.data.RideLogEntity
import com.example.data.RideResultState
import java.util.Locale

/**
 * Natural Male Telugu Voice Module.
 * Selects an installed local high-quality male voice for te-IN (with en-IN fallback),
 * configured at a brisk conversational pace (rate = 1.18f, pitch = 0.95f) and QUEUE_FLUSH
 * for zero-lag spoken feedback.
 */
class VoiceAnnouncer(context: Context) {
    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady: Boolean = false
    @Volatile
    private var useNativeTelugu: Boolean = false

    private val teluguLocale: Locale = Locale("te", "IN")
    private val indianEnglishLocale: Locale = Locale("en", "IN")

    companion object {
        const val SPEECH_RATE = 1.18f
        const val MALE_VOICE_PITCH = 0.95f

        fun formatRideAcceptedPhrase(fareRupees: Int): String =
            "రూపాయలు $fareRupees, ఓకే చేశాను"

        fun formatRideSkippedPhrase(): String =
            "తక్కువ రేటు, స్కిప్"

        fun formatRidePhraseForState(state: RideResultState, fareRupees: Int): Pair<String, String> {
            return when (state) {
                RideResultState.BELOW_MINIMUM ->
                    formatRideSkippedPhrase() to "Thakkuva rate, skip"
                RideResultState.ELIGIBLE ->
                    "రూపాయలు $fareRupees, అర్హమైన రైడ్" to "Rupees $fareRupees, eligible ride"
                RideResultState.ACCEPT_ACTION_SENT ->
                    "రూపాయలు $fareRupees, యాక్సెప్ట్ పంపించాను" to "Rupees $fareRupees, accept pampinchaanu"
                RideResultState.RIDE_CONFIRMED ->
                    "రూపాయలు $fareRupees, రైడ్ కన్ఫర్మ్ అయ్యింది" to "Rupees $fareRupees, ride confirm ayyindi"
                RideResultState.ACCEPT_FAILED ->
                    "యాక్సెప్ట్ ఫెయిల్ అయ్యింది" to "Accept fail ayyindi"
                RideResultState.OFFER_EXPIRED ->
                    "ఆఫర్ ముగిసింది" to "Offer mugisindi"
            }
        }

        private fun isPreferredMaleVoiceName(name: String): Boolean {
            return name.contains("male", ignoreCase = true) ||
                name.contains("te-in-x-tem", ignoreCase = true) ||
                name.contains("te-in-x-ted", ignoreCase = true) ||
                name.contains("en-in-x-end", ignoreCase = true) ||
                name.contains("en-in-x-ene", ignoreCase = true)
        }
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                useNativeTelugu = configureNaturalMaleVoice()
            }
        }
    }

    fun announceRideState(
        state: RideResultState,
        fareRupees: Int,
        enabled: Boolean = true
    ): String {
        val (teluguScript, phoneticFallback) = formatRidePhraseForState(state, fareRupees)
        if (enabled && isReady) {
            speakInstant(teluguScript, phoneticFallback)
        }
        return teluguScript
    }

    fun announceRideDecision(
        log: RideLogEntity,
        enabled: Boolean = true
    ): String {
        val code = log.statusCode.trim().uppercase()
        val (teluguScript, phoneticFallback) = when {
            log.accepted && code == RideResultState.RIDE_CONFIRMED.name ->
                formatRidePhraseForState(RideResultState.RIDE_CONFIRMED, log.fareRupees)
            log.accepted ->
                formatRideAcceptedPhrase(log.fareRupees) to "Rupees ${log.fareRupees}, okay cheshaanu"
            code == RideResultState.ACCEPT_ACTION_SENT.name || code == "TAP_ATTEMPTED" ->
                formatRidePhraseForState(RideResultState.ACCEPT_ACTION_SENT, log.fareRupees)
            code == RideResultState.ELIGIBLE.name || code == "DIAGNOSTIC_ELIGIBLE" || code == "SAFE_ALERT_MATCH" ->
                formatRidePhraseForState(RideResultState.ELIGIBLE, log.fareRupees)
            code == RideResultState.ACCEPT_FAILED.name || code == "TAP_FAILED" ->
                formatRidePhraseForState(RideResultState.ACCEPT_FAILED, log.fareRupees)
            code == RideResultState.OFFER_EXPIRED.name ->
                formatRidePhraseForState(RideResultState.OFFER_EXPIRED, log.fareRupees)
            else ->
                formatRidePhraseForState(RideResultState.BELOW_MINIMUM, log.fareRupees)
        }

        if (enabled && isReady) {
            speakInstant(teluguScript, phoneticFallback)
        }
        return teluguScript
    }

    fun announceEngineToggle(running: Boolean) {
        val teluguScript = if (running) "ఇంజిన్ ఆన్ అయ్యింది" else "ఇంజిన్ ఆఫ్ అయ్యింది"
        val phoneticFallback = if (running) "Engine on ayyindi" else "Engine off ayyindi"
        if (isReady) {
            speakInstant(teluguScript, phoneticFallback)
        }
    }

    fun announcePassActivated(isDaily10: Boolean) {
        val teluguScript = if (isDaily10) {
            "డైలీ పాస్ యాక్టివేట్ అయ్యింది"
        } else {
            "ప్రో పాస్ యాక్టివేట్ అయ్యింది"
        }
        val phoneticFallback = if (isDaily10) {
            "Daily pass activate ayyindi"
        } else {
            "Pro pass activate ayyindi"
        }
        if (isReady) {
            speakInstant(teluguScript, phoneticFallback)
        }
    }

    private fun configureNaturalMaleVoice(): Boolean {
        val engine = tts ?: return false
        val result = engine.setLanguage(teluguLocale)
        val hasNativeTelugu = result != TextToSpeech.LANG_MISSING_DATA &&
            result != TextToSpeech.LANG_NOT_SUPPORTED
        val targetLocale = if (hasNativeTelugu) {
            teluguLocale
        } else {
            engine.setLanguage(indianEnglishLocale)
            indianEnglishLocale
        }

        try {
            val voices = engine.voices
            if (!voices.isNullOrEmpty()) {
                val localeCandidates = voices.filter { voice ->
                    voice.locale.language.equals(targetLocale.language, ignoreCase = true)
                }
                val regionalCandidates = localeCandidates.filter { voice ->
                    voice.locale.country.equals("IN", ignoreCase = true)
                }.ifEmpty { localeCandidates }

                val preferredVoice = pickBestMaleLocalVoice(regionalCandidates)
                if (preferredVoice != null) {
                    engine.voice = preferredVoice
                }
            }
        } catch (_: Exception) {
        }

        engine.setSpeechRate(SPEECH_RATE)
        engine.setPitch(MALE_VOICE_PITCH)
        return hasNativeTelugu
    }

    private fun pickBestMaleLocalVoice(candidates: List<Voice>): Voice? {
        return candidates.firstOrNull { voice ->
            !voice.isNetworkConnectionRequired &&
                voice.quality >= Voice.QUALITY_HIGH &&
                isPreferredMaleVoiceName(voice.name)
        } ?: candidates.firstOrNull { voice ->
            !voice.isNetworkConnectionRequired &&
                isPreferredMaleVoiceName(voice.name)
        } ?: candidates.firstOrNull { voice ->
            !voice.isNetworkConnectionRequired &&
                voice.quality >= Voice.QUALITY_HIGH
        } ?: candidates.firstOrNull { voice ->
            !voice.isNetworkConnectionRequired
        } ?: candidates.firstOrNull()
    }

    private fun speakInstant(teluguScript: String, phoneticFallback: String) {
        val engine = tts ?: return
        engine.setSpeechRate(SPEECH_RATE)
        engine.setPitch(MALE_VOICE_PITCH)
        val textToSpeak = if (useNativeTelugu) teluguScript else phoneticFallback
        engine.speak(
            textToSpeak,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "copilot_tts_${System.currentTimeMillis()}"
        )
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
