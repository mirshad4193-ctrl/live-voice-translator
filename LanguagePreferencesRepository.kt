package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.LanguageCatalog
import com.example.model.SupportedLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.languageDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "voice_translator_prefs"
)

data class SavedLanguagePrefs(
    val personA: SupportedLanguage = LanguageCatalog.defaultPersonA,
    val personB: SupportedLanguage = LanguageCatalog.defaultPersonB,
    val callLanguage: SupportedLanguage = LanguageCatalog.defaultPersonA
)

class LanguagePreferencesRepository(private val context: Context) {

    private object Keys {
        val PERSON_A_LANG = stringPreferencesKey("person_a_bcp47")
        val PERSON_B_LANG = stringPreferencesKey("person_b_bcp47")
        val CALL_LANG = stringPreferencesKey("call_bcp47")
    }

    val preferences: Flow<SavedLanguagePrefs> = context.languageDataStore.data.map { prefs ->
        val personA = LanguageCatalog.findByBcp47(prefs[Keys.PERSON_A_LANG] ?: LanguageCatalog.defaultPersonA.bcp47)
        val personB = LanguageCatalog.findByBcp47(prefs[Keys.PERSON_B_LANG] ?: LanguageCatalog.defaultPersonB.bcp47)
        val callLang = LanguageCatalog.findByBcp47(prefs[Keys.CALL_LANG] ?: personA.bcp47)
        SavedLanguagePrefs(
            personA = personA,
            personB = personB,
            callLanguage = callLang
        )
    }

    suspend fun savePersonALanguage(language: SupportedLanguage) {
        context.languageDataStore.edit { prefs ->
            prefs[Keys.PERSON_A_LANG] = language.bcp47
        }
    }

    suspend fun savePersonBLanguage(language: SupportedLanguage) {
        context.languageDataStore.edit { prefs ->
            prefs[Keys.PERSON_B_LANG] = language.bcp47
        }
    }

    suspend fun saveCallLanguage(language: SupportedLanguage) {
        context.languageDataStore.edit { prefs ->
            prefs[Keys.CALL_LANG] = language.bcp47
        }
    }

    suspend fun swapConversationLanguages(currentA: SupportedLanguage, currentB: SupportedLanguage) {
        context.languageDataStore.edit { prefs ->
            prefs[Keys.PERSON_A_LANG] = currentB.bcp47
            prefs[Keys.PERSON_B_LANG] = currentA.bcp47
        }
    }
}
