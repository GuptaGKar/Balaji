package com.balaji.provision.data.printer

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.balaji.provision.domain.model.PrinterProtocol
import com.balaji.provision.domain.model.PrinterSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Printer setup survives app restarts. Millimetres are stored as integer tenths so a
 * saved 50.0 mm is exactly 500, with no float drift between sessions.
 */
interface PrinterSettingsRepository {
    val settings: Flow<PrinterSettings>
    suspend fun save(settings: PrinterSettings)
    suspend fun update(transform: (PrinterSettings) -> PrinterSettings)
}

@Singleton
class PrinterSettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : PrinterSettingsRepository {
    override val settings: Flow<PrinterSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it.toSettings() }

    override suspend fun save(settings: PrinterSettings) {
        dataStore.edit { it.write(settings) }
    }

    override suspend fun update(transform: (PrinterSettings) -> PrinterSettings) {
        dataStore.edit { preferences ->
            preferences.write(transform(preferences.toSettings()))
        }
    }

    private fun Preferences.toSettings(): PrinterSettings {
        val protocolName = this[KEY_PROTOCOL] ?: PrinterProtocol.ESC_POS.wireName
        val protocol = PrinterProtocol.entries.firstOrNull { it.wireName == protocolName }
            ?: PrinterProtocol.ESC_POS
        return PrinterSettings(
            protocol = protocol,
            density = PrinterSettings.clampDensity(this[KEY_DENSITY] ?: 8),
            labelWidthMm = tenthsToMm(this[KEY_WIDTH] ?: 500).coerceIn(
                PrinterSettings.MIN_WIDTH_MM,
                PrinterSettings.MAX_WIDTH_MM
            ),
            labelHeightMm = tenthsToMm(this[KEY_HEIGHT] ?: 250).coerceIn(
                PrinterSettings.MIN_HEIGHT_MM,
                PrinterSettings.MAX_HEIGHT_MM
            ),
            gapMm = tenthsToMm(this[KEY_GAP] ?: 20).coerceIn(0f, PrinterSettings.MAX_GAP_MM),
            offsetXMm = PrinterSettings.clampOffsetMm(tenthsToMm(this[KEY_OFFSET_X] ?: 0)),
            offsetYMm = PrinterSettings.clampOffsetMm(tenthsToMm(this[KEY_OFFSET_Y] ?: 0)),
            showStoreName = this[KEY_SHOW_STORE] ?: true,
            showPrice = this[KEY_SHOW_PRICE] ?: true,
            showMrp = this[KEY_SHOW_MRP] ?: true,
            printerName = this[KEY_PRINTER_NAME],
            printerAddress = this[KEY_PRINTER_ADDRESS]
        )
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(settings: PrinterSettings) {
        this[KEY_PROTOCOL] = settings.protocol.wireName
        this[KEY_DENSITY] = PrinterSettings.clampDensity(settings.density)
        this[KEY_WIDTH] = mmToTenths(settings.labelWidthMm)
        this[KEY_HEIGHT] = mmToTenths(settings.labelHeightMm)
        this[KEY_GAP] = mmToTenths(settings.gapMm)
        this[KEY_OFFSET_X] = mmToTenths(settings.offsetXMm)
        this[KEY_OFFSET_Y] = mmToTenths(settings.offsetYMm)
        this[KEY_SHOW_STORE] = settings.showStoreName
        this[KEY_SHOW_PRICE] = settings.showPrice
        this[KEY_SHOW_MRP] = settings.showMrp
        settings.printerName?.let { this[KEY_PRINTER_NAME] = it }
        settings.printerAddress?.let { this[KEY_PRINTER_ADDRESS] = it }
    }

    private fun mmToTenths(mm: Float): Int = (mm * 10f).roundToInt()

    private fun tenthsToMm(tenths: Int): Float = tenths / 10f

    private companion object {
        val KEY_PROTOCOL = stringPreferencesKey("label_printer_protocol")
        val KEY_DENSITY = intPreferencesKey("label_printer_density")
        val KEY_WIDTH = intPreferencesKey("label_printer_width_tenths")
        val KEY_HEIGHT = intPreferencesKey("label_printer_height_tenths")
        val KEY_GAP = intPreferencesKey("label_printer_gap_tenths")
        val KEY_OFFSET_X = intPreferencesKey("label_printer_offset_x_tenths")
        val KEY_OFFSET_Y = intPreferencesKey("label_printer_offset_y_tenths")
        val KEY_SHOW_STORE = booleanPreferencesKey("label_show_store_name")
        val KEY_SHOW_PRICE = booleanPreferencesKey("label_show_price")
        val KEY_SHOW_MRP = booleanPreferencesKey("label_show_mrp")
        val KEY_PRINTER_NAME = stringPreferencesKey("label_printer_name")
        val KEY_PRINTER_ADDRESS = stringPreferencesKey("label_printer_address")
    }
}
