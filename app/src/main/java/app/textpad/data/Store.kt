package app.textpad.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Tiny SharedPreferences-backed store for settings and the recent-files list. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("textpad", Context.MODE_PRIVATE)

    fun loadSettings(): Settings {
        val d = Settings()
        return Settings(
            fontSize = prefs.getFloat("fontSize", d.fontSize),
            font = enumOr(prefs.getString("font", null), d.font),
            lineSpacing = prefs.getFloat("lineSpacing", d.lineSpacing),
            theme = enumOr(prefs.getString("theme", null), d.theme),
        )
    }

    fun saveSettings(s: Settings) {
        prefs.edit()
            .putFloat("fontSize", s.fontSize)
            .putString("font", s.font.name)
            .putFloat("lineSpacing", s.lineSpacing)
            .putString("theme", s.theme.name)
            .apply()
    }

    fun loadRecents(): List<RecentFile> = try {
        val arr = JSONArray(prefs.getString("recents", "[]"))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            RecentFile(o.getString("uri"), o.getString("name"), o.getLong("at"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveRecents(list: List<RecentFile>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("uri", it.uri).put("name", it.name).put("at", it.openedAt))
        }
        prefs.edit().putString("recents", arr.toString()).apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
