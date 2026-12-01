package com.pdfduzenleyici.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pdfduzenleyici.app.data.model.NormalizedPoint
import com.pdfduzenleyici.app.data.model.RecentPdfItem
import com.pdfduzenleyici.app.data.model.SavedSignatureData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pdf_duzenleyici_preferences"
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val RECENT_PDFS_JSON = stringPreferencesKey("recent_pdfs_json")
        val SAVED_SIGNATURE_JSON = stringPreferencesKey("saved_signature_json")
    }

    val isDarkTheme: Flow<Boolean> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            prefs[Keys.DARK_THEME] ?: false
        }

    val recentPdfs: Flow<List<RecentPdfItem>> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            parseRecentList(prefs[Keys.RECENT_PDFS_JSON])
        }

    val savedSignature: Flow<SavedSignatureData?> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            parseSavedSignature(prefs[Keys.SAVED_SIGNATURE_JSON])
        }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = enabled
        }
    }

    suspend fun addOrUpdateRecentPdf(item: RecentPdfItem) {
        context.dataStore.edit { prefs ->
            val existing = parseRecentList(prefs[Keys.RECENT_PDFS_JSON]).toMutableList()
            existing.removeAll { it.uriString == item.uriString }
            existing.add(0, item)
            val trimmed = existing.take(MAX_RECENT_ITEMS)
            prefs[Keys.RECENT_PDFS_JSON] = encodeRecentList(trimmed)
        }
    }

    suspend fun removeRecentPdf(uriString: String) {
        context.dataStore.edit { prefs ->
            val existing = parseRecentList(prefs[Keys.RECENT_PDFS_JSON]).toMutableList()
            existing.removeAll { it.uriString == uriString }
            prefs[Keys.RECENT_PDFS_JSON] = encodeRecentList(existing)
        }
    }

    suspend fun clearAllRecentPdfs() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_PDFS_JSON)
        }
    }

    suspend fun saveSignature(signature: SavedSignatureData) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SAVED_SIGNATURE_JSON] = encodeSavedSignature(signature)
        }
    }

    suspend fun clearSavedSignature() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.SAVED_SIGNATURE_JSON)
        }
    }

    private fun parseRecentList(rawJson: String?): List<RecentPdfItem> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(rawJson)
            val result = ArrayList<RecentPdfItem>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val uri = obj.optString("uri", "")
                val name = obj.optString("name", "")
                val openedAt = obj.optLong("openedAt", 0L)
                if (uri.isNotBlank()) {
                    result.add(
                        RecentPdfItem(
                            uriString = uri,
                            displayName = name.ifBlank { "Belge.pdf" },
                            openedAtMillis = openedAt
                        )
                    )
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeRecentList(items: List<RecentPdfItem>): String {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
            obj.put("uri", item.uriString)
            obj.put("name", item.displayName)
            obj.put("openedAt", item.openedAtMillis)
            array.put(obj)
        }
        return array.toString()
    }

    private fun parseSavedSignature(rawJson: String?): SavedSignatureData? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            val root = JSONObject(rawJson)
            val aspect = root.optDouble("aspect", 2.2).toFloat().coerceIn(0.3f, 8.0f)
            val strokesArr = root.optJSONArray("strokes") ?: return null
            val strokes = ArrayList<List<NormalizedPoint>>(strokesArr.length())
            for (i in 0 until strokesArr.length()) {
                val ptsArr = strokesArr.optJSONArray(i) ?: continue
                val pts = ArrayList<NormalizedPoint>(ptsArr.length())
                for (j in 0 until ptsArr.length()) {
                    val ptObj = ptsArr.optJSONObject(j) ?: continue
                    pts.add(
                        NormalizedPoint(
                            x = ptObj.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f),
                            y = ptObj.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f)
                        )
                    )
                }
                if (pts.isNotEmpty()) {
                    strokes.add(pts)
                }
            }
            if (strokes.isEmpty()) null else SavedSignatureData(strokes, aspect)
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeSavedSignature(data: SavedSignatureData): String {
        val root = JSONObject()
        root.put("aspect", data.aspectRatio.toDouble())
        val strokesArr = JSONArray()
        for (stroke in data.strokes) {
            val ptsArr = JSONArray()
            for (pt in stroke) {
                val ptObj = JSONObject()
                ptObj.put("x", pt.x.toDouble())
                ptObj.put("y", pt.y.toDouble())
                ptsArr.put(ptObj)
            }
            strokesArr.put(ptsArr)
        }
        root.put("strokes", strokesArr)
        return root.toString()
    }

    companion object {
        private const val MAX_RECENT_ITEMS = 30
    }
}
