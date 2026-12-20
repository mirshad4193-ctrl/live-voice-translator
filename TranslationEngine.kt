package com.example.engine

import android.util.Log
import com.example.model.SupportedLanguage
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class TranslationEngine {

    private val translators = mutableMapOf<String, Translator>()
    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }

    private fun pairKey(source: SupportedLanguage, target: SupportedLanguage): String =
        "${source.mlKitCode}->${target.mlKitCode}"

    private fun getOrCreateTranslator(
        source: SupportedLanguage,
        target: SupportedLanguage
    ): Translator {
        val key = pairKey(source, target)
        return translators.getOrPut(key) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(source.mlKitCode)
                .setTargetLanguage(target.mlKitCode)
                .build()
            Translation.getClient(options)
        }
    }

    suspend fun getDownloadedLanguageCodes(): Set<String> {
        return try {
            val models = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).await()
            models.map { it.language }.toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query downloaded ML Kit models", e)
            emptySet()
        }
    }

    suspend fun ensurePairReady(
        source: SupportedLanguage,
        target: SupportedLanguage
    ): Result<Unit> {
        if (source.mlKitCode == target.mlKitCode) {
            return Result.success(Unit)
        }
        return try {
            val translator = getOrCreateTranslator(source, target)
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Model download failed for ${source.englishName} -> ${target.englishName}", e)
            Result.failure(e)
        }
    }

    suspend fun ensureBidirectionalReady(
        langA: SupportedLanguage,
        langB: SupportedLanguage
    ): Result<Unit> {
        val first = ensurePairReady(langA, langB)
        if (first.isFailure) return first
        return ensurePairReady(langB, langA)
    }

    suspend fun translate(
        text: String,
        source: SupportedLanguage,
        target: SupportedLanguage
    ): Result<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success("")
        if (source.mlKitCode == target.mlKitCode) return Result.success(trimmed)

        return try {
            val translator = getOrCreateTranslator(source, target)
            val translated = translator.translate(trimmed).await()
            Result.success(translated.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Translation failed for ${source.code}->${target.code}", e)
            Result.failure(e)
        }
    }

    fun closeAll() {
        translators.values.forEach { translator ->
            try {
                translator.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing translator", e)
            }
        }
        translators.clear()
    }

    private companion object {
        const val TAG = "TranslationEngine"
    }
}
