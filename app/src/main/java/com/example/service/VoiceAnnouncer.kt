package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.example.data.RideLogEntity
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

    fun announceRideDecision(
        log: RideLogEntity,
        enabled: Boolean = true
    ): String {
        val teluguScript = if (log.accepted) {
            formatRideAcceptedPhrase(log.fareRupees)
        } else {
            formatRideSkippedPhrase()
        }
        val phoneticFallback = if (log.accepted) {
            "Rupees ${log.fareRupees}, okay cheshaanu"
        } else {
            "Thakkuva rate, skip"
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
