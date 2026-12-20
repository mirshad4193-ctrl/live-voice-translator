package com.example.model

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

data class SupportedLanguage(
    val code: String,
    val bcp47: String,
    val englishName: String,
    val nativeName: String,
    val mlKitCode: String
) {
    val locale: Locale
        get() = Locale.forLanguageTag(bcp47)
}

object LanguageCatalog {
    val supported: List<SupportedLanguage> = listOf(
        SupportedLanguage("EN", "en-US", "English", "English", TranslateLanguage.ENGLISH),
        SupportedLanguage("ES", "es-ES", "Spanish", "Español", TranslateLanguage.SPANISH),
        SupportedLanguage("FR", "fr-FR", "French", "Français", TranslateLanguage.FRENCH),
        SupportedLanguage("DE", "de-DE", "German", "Deutsch", TranslateLanguage.GERMAN),
        SupportedLanguage("IT", "it-IT", "Italian", "Italiano", TranslateLanguage.ITALIAN),
        SupportedLanguage("PT", "pt-BR", "Portuguese", "Português", TranslateLanguage.PORTUGUESE),
        SupportedLanguage("HI", "hi-IN", "Hindi", "हिन्दी", TranslateLanguage.HINDI),
        SupportedLanguage("UR", "ur-PK", "Urdu", "اردو", TranslateLanguage.URDU),
        SupportedLanguage("AR", "ar-SA", "Arabic", "العربية", TranslateLanguage.ARABIC),
        SupportedLanguage("ZH", "zh-CN", "Chinese", "中文", TranslateLanguage.CHINESE),
        SupportedLanguage("JA", "ja-JP", "Japanese", "日本語", TranslateLanguage.JAPANESE),
        SupportedLanguage("KO", "ko-KR", "Korean", "한국어", TranslateLanguage.KOREAN),
        SupportedLanguage("RU", "ru-RU", "Russian", "Русский", TranslateLanguage.RUSSIAN),
        SupportedLanguage("TR", "tr-TR", "Turkish", "Türkçe", TranslateLanguage.TURKISH),
        SupportedLanguage("NL", "nl-NL", "Dutch", "Nederlands", TranslateLanguage.DUTCH),
        SupportedLanguage("PL", "pl-PL", "Polish", "Polski", TranslateLanguage.POLISH),
        SupportedLanguage("ID", "id-ID", "Indonesian", "Bahasa Indonesia", TranslateLanguage.INDONESIAN),
        SupportedLanguage("VI", "vi-VN", "Vietnamese", "Tiếng Việt", TranslateLanguage.VIETNAMESE),
        SupportedLanguage("TH", "th-TH", "Thai", "ไทย", TranslateLanguage.THAI),
        SupportedLanguage("BN", "bn-IN", "Bengali", "বাংলা", TranslateLanguage.BENGALI)
    )

    val defaultPersonA: SupportedLanguage = supported[0] // English
    val defaultPersonB: SupportedLanguage = supported[1] // Spanish

    fun findByBcp47(tag: String?): SupportedLanguage {
        if (tag.isNullOrBlank()) return defaultPersonA
        return supported.firstOrNull { it.bcp47.equals(tag, ignoreCase = true) }
            ?: supported.firstOrNull { it.mlKitCode.equals(tag.substringBefore("-"), ignoreCase = true) }
            ?: defaultPersonA
    }
}

enum class SpeakerSlot {
    PERSON_A,
    PERSON_B
}

enum class SessionPhase {
    IDLE,
    PREPARING_MODELS,
    LISTENING,
    TRANSLATING,
    SPEAKING,
    ERROR
}

data class TranscriptEntry(
    val id: String,
    val speaker: SpeakerSlot,
    val sourceLanguage: SupportedLanguage,
    val targetLanguage: SupportedLanguage,
    val originalText: String,
    val translatedText: String,
    val timestampMs: Long = System.currentTimeMillis()
)
