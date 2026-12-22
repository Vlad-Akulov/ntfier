package io.github.vladakulov.ntfier

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Times are epoch milliseconds; 0 means "not yet". */
data class Account(
    val platform: Platform,
    val handle: String,
    var latest: Long = 0,
    var seen: Long = 0,
    var checked: Long = 0,
    var error: String = "",
    var attempted: Long = 0,
    var checking: Boolean = false,
    var response: Response? = null, // Not saved.
) {
    val isNew get() = latest > seen
}

class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("ntfier", Context.MODE_PRIVATE)

    fun load(): MutableList<Account> = runCatching {
        val saved = JSONArray(prefs.getString("accounts", "[]"))
        MutableList(saved.length()) { i ->
            val o = saved.getJSONObject(i)
            Account(
                Platform.valueOf(o.getString("platform")),
                o.getString("handle"),
                o.optLong("latest"),
                o.optLong("seen"),
                o.optLong("checked"),
                o.optString("error"),
                o.optLong("attempted"),
            )
        }
    }.getOrDefault(mutableListOf())

    fun save(accounts: List<Account>) {
        val out = JSONArray()
        accounts.forEach {
            out.put(
                JSONObject()
                    .put("platform", it.platform.name)
                    .put("handle", it.handle)
                    .put("latest", it.latest)
                    .put("seen", it.seen)
                    .put("checked", it.checked)
                    .put("error", it.error)
                    .put("attempted", it.attempted),
            )
        }
        prefs.edit().putString("accounts", out.toString()).apply()
    }
}
