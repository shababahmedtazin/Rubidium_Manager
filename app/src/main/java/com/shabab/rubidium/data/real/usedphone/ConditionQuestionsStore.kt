package com.shabab.rubidium.data.real.usedphone

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.BackGlassCondition
import com.shabab.rubidium.data.model.BodyCondition
import com.shabab.rubidium.data.model.ConditionExportFormat
import com.shabab.rubidium.data.model.ConditionQuestionsInput
import com.shabab.rubidium.data.model.ResaleCurrency
import com.shabab.rubidium.data.model.ScreenCondition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.conditionReportDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_condition_report"
)

/**
 * W10.4 — the condition report's 4-step wizard answers, IMEI opt-in and
 * export format, persisted field-by-field in DataStore (no invented
 * defaults: purchase date and original price start empty, so no resale
 * estimate is shown until the user enters a price).
 *
 * `ConditionQuestionsInput` is not `@Serializable`, so each field gets its
 * own preferences key.
 */
class ConditionQuestionsStore(context: Context) {
    private val appContext = context.applicationContext

    private object Keys {
        val SCREEN = stringPreferencesKey("condition_screen")
        val BODY = stringPreferencesKey("condition_body")
        val BACK_GLASS = stringPreferencesKey("condition_back_glass")
        val BUTTONS_ALL_WORKING = booleanPreferencesKey("condition_buttons_all_working")
        val HAS_BOX = booleanPreferencesKey("condition_has_box")
        val HAS_CHARGER = booleanPreferencesKey("condition_has_charger")
        val WARRANTY_MONTHS_LEFT = intPreferencesKey("condition_warranty_months_left")
        val PURCHASE_DATE_ISO = stringPreferencesKey("condition_purchase_date_iso")
        val ORIGINAL_PRICE_INPUT = stringPreferencesKey("condition_original_price_input")
        val CURRENCY = stringPreferencesKey("condition_currency")
        val INCLUDE_IMEI = booleanPreferencesKey("condition_include_imei")
        val EXPORT_FORMAT = stringPreferencesKey("condition_export_format")
    }

    fun observeQuestions(): Flow<ConditionQuestionsInput> =
        appContext.conditionReportDataStore.data.map { prefs -> prefs.toQuestions() }

    fun observeIncludeImei(): Flow<Boolean> =
        appContext.conditionReportDataStore.data.map { prefs ->
            prefs[Keys.INCLUDE_IMEI] ?: false
        }

    fun observeExportFormat(): Flow<ConditionExportFormat> =
        appContext.conditionReportDataStore.data.map { prefs ->
            prefs[Keys.EXPORT_FORMAT]?.let { name ->
                runCatching { ConditionExportFormat.valueOf(name) }.getOrNull()
            } ?: ConditionExportFormat.PDF
        }

    suspend fun updateQuestions(transform: (ConditionQuestionsInput) -> ConditionQuestionsInput) {
        val updated = transform(observeQuestions().first())
        appContext.conditionReportDataStore.edit { prefs ->
            prefs[Keys.SCREEN] = updated.screen.name
            prefs[Keys.BODY] = updated.body.name
            prefs[Keys.BACK_GLASS] = updated.backGlass.name
            prefs[Keys.BUTTONS_ALL_WORKING] = updated.buttonsAllWorking
            prefs[Keys.HAS_BOX] = updated.hasBox
            prefs[Keys.HAS_CHARGER] = updated.hasCharger
            prefs[Keys.WARRANTY_MONTHS_LEFT] = updated.warrantyMonthsLeft
            prefs[Keys.PURCHASE_DATE_ISO] = updated.purchaseDateIso
            prefs[Keys.ORIGINAL_PRICE_INPUT] = updated.originalPriceInput
            prefs[Keys.CURRENCY] = updated.currency.name
        }
    }

    suspend fun setIncludeImei(include: Boolean) {
        appContext.conditionReportDataStore.edit { prefs ->
            prefs[Keys.INCLUDE_IMEI] = include
        }
    }

    suspend fun setExportFormat(format: ConditionExportFormat) {
        appContext.conditionReportDataStore.edit { prefs ->
            prefs[Keys.EXPORT_FORMAT] = format.name
        }
    }

    private fun Preferences.toQuestions(): ConditionQuestionsInput = ConditionQuestionsInput(
        screen = this[Keys.SCREEN]?.let { name ->
            runCatching { ScreenCondition.valueOf(name) }.getOrNull()
        } ?: ScreenCondition.LIKE_NEW,
        body = this[Keys.BODY]?.let { name ->
            runCatching { BodyCondition.valueOf(name) }.getOrNull()
        } ?: BodyCondition.LIKE_NEW,
        backGlass = this[Keys.BACK_GLASS]?.let { name ->
            runCatching { BackGlassCondition.valueOf(name) }.getOrNull()
        } ?: BackGlassCondition.INTACT,
        buttonsAllWorking = this[Keys.BUTTONS_ALL_WORKING] ?: true,
        hasBox = this[Keys.HAS_BOX] ?: true,
        hasCharger = this[Keys.HAS_CHARGER] ?: true,
        warrantyMonthsLeft = this[Keys.WARRANTY_MONTHS_LEFT] ?: 6,
        purchaseDateIso = this[Keys.PURCHASE_DATE_ISO] ?: "",
        originalPriceInput = this[Keys.ORIGINAL_PRICE_INPUT] ?: "",
        currency = this[Keys.CURRENCY]?.let { name ->
            runCatching { ResaleCurrency.valueOf(name) }.getOrNull()
        } ?: ResaleCurrency.USD
    )
}
