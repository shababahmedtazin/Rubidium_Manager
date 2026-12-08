package com.shabab.rubidium.data.real.files

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.data.model.ClipboardOp
import com.shabab.rubidium.data.model.FileClipboard
import com.shabab.rubidium.data.model.FileNode
import kotlinx.coroutines.flow.firstOrNull
import org.json.JSONArray
import org.json.JSONObject

private val Context.fileClipboardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_file_clipboard"
)

/**
 * W8.2 — the copy/cut tray survives process death (prompt §5): the
 * clipboard is persisted in DataStore as well as held in memory.
 * Only paths are stored (the nodes are re-resolved from the index on
 * restore); a path that no longer exists is dropped on restore.
 */
class FileClipboardStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val OP = stringPreferencesKey("clipboard_op")
        val ITEMS_JSON = stringPreferencesKey("clipboard_items_json")
        val SOURCE_FOLDER_ID = stringPreferencesKey("clipboard_source_folder_id")
    }

    suspend fun save(clipboard: FileClipboard) {
        val arr = JSONArray()
        for (item in clipboard.items) {
            val o = JSONObject()
            o.put("path", item.path)
            o.put("name", item.name)
            arr.put(o)
        }
        appContext.fileClipboardDataStore.edit { prefs ->
            prefs[Keys.OP] = clipboard.operation.name
            prefs[Keys.ITEMS_JSON] = arr.toString()
            prefs[Keys.SOURCE_FOLDER_ID] = clipboard.sourceFolderId
        }
    }

    suspend fun clear() {
        appContext.fileClipboardDataStore.edit { prefs ->
            prefs.remove(Keys.OP)
            prefs.remove(Keys.ITEMS_JSON)
            prefs.remove(Keys.SOURCE_FOLDER_ID)
        }
    }

    /**
     * Restores the tray from the index: items whose path is still in
     * [allNodes] come back, the rest are dropped silently.
     */
    suspend fun restore(allNodes: List<FileNode>): FileClipboard? {
        val prefs = appContext.fileClipboardDataStore.data.firstOrNull() ?: return null
        val opName = prefs[Keys.OP] ?: return null
        val op = runCatching { ClipboardOp.valueOf(opName) }.getOrNull() ?: return null
        val itemsJson = prefs[Keys.ITEMS_JSON] ?: return null
        val sourceFolderId = prefs[Keys.SOURCE_FOLDER_ID] ?: return null
        val byPath = allNodes.associateBy { it.path }
        val items = ArrayList<FileNode>()
        val arr = runCatching { JSONArray(itemsJson) }.getOrNull() ?: return null
        for (i in 0 until arr.length()) {
            val path = arr.getJSONObject(i).optString("path")
            byPath[path]?.let { items += it }
        }
        if (items.isEmpty()) return null
        return FileClipboard(op, items, sourceFolderId)
    }
}
