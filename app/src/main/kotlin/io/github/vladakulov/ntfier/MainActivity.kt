package io.github.vladakulov.ntfier

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.format.DateUtils
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.concurrent.Executors
import org.json.JSONException

// Opening the app rechecks an account only after this long, to avoid hitting rate limits.
private const val AUTO_CHECK_GAP = 15 * 60 * 1000L

private val HANDLE = Regex("[A-Za-z0-9._-]{1,60}")

class MainActivity : Activity() {
    private val pool = Executors.newFixedThreadPool(4)
    private lateinit var store: AccountStore
    private lateinit var accounts: MutableList<Account>
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AccountStore(this)
        accounts = store.load()

        list = column()
        val buttons = LinearLayout(this).apply {
            addView(button("Add account") { addDialog() }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(button("Refresh") { refresh() }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        setContentView(column().apply {
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(buttons)
            addView(ScrollView(this@MainActivity).apply { addView(list) })
        })
    }

    /** Shows the saved results at once, then checks again. */
    override fun onResume() {
        super.onResume()
        render()
        val now = System.currentTimeMillis()
        accounts.filter { now - it.attempted >= AUTO_CHECK_GAP }.forEach(::check)
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun refresh() = accounts.forEach(::check)

    private fun check(account: Account) {
        if (account.checking) return
        account.checking = true
        account.attempted = System.currentTimeMillis()
        render()
        pool.execute {
            lastResponse.remove()
            val result = runCatching { account.platform.newestPost(account.handle) }
            val response = lastResponse.get()
            runOnUiThread {
                account.checking = false
                account.response = if (result.isFailure) response else null
                result.onSuccess { newest ->
                    // The first successful check is the baseline, so it is not marked new.
                    if (account.checked == 0L) account.seen = newest
                    account.latest = newest
                    account.checked = System.currentTimeMillis()
                    account.error = ""
                }.onFailure {
                    account.error = when (it) {
                        is IOException -> "no connection"
                        is JSONException -> "site changed its page"
                        else -> it.message ?: "unknown error"
                    }
                }
                store.save(accounts)
                render()
            }
        }
    }

    private fun render() {
        list.removeAllViews()
        if (accounts.isEmpty()) {
            list.addView(text("Add a public account to start.", 16f))
            return
        }
        accounts.forEach { list.addView(row(it)) }
        list.addView(text("Tap to open. Hold to remove.", 12f))
    }

    private fun row(account: Account) = column().apply {
        setPadding(0, dp(14), 0, dp(14))
        addView(text((if (account.isNew) "● NEW  " else "") + account.handle, 20f).apply {
            if (account.isNew) {
                setTypeface(null, Typeface.BOLD)
                setTextColor(0xFF4C8DFF.toInt())
            }
        })
        val when_ = if (account.latest > 0) "posted ${ago(account.latest)}" else "no result yet"
        addView(text("${account.platform.label} · $when_", 15f))
        if (account.checking) {
            addView(text("Checking…", 13f))
        } else if (account.error.isNotEmpty()) {
            val last = if (account.checked > 0) " (last good check ${ago(account.checked)})" else ""
            addView(text("Couldn't check: ${account.error}$last", 13f))
            account.response?.let { response ->
                addView(button("Show response") { showResponse(response) })
            }
        }
        setOnClickListener { open(account) }
        setOnLongClickListener {
            confirmRemove(account)
            true
        }
    }

    private fun open(account: Account) {
        account.seen = account.latest
        store.save(accounts)
        render()
        val url = account.platform.profileUrl(account.handle)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            toast("No app can open this link")
        }
    }

    /** Draws what the site sent, with scripts and further loading turned off. */
    private fun showResponse(response: Response) {
        val page = WebView(this).apply {
            settings.javaScriptEnabled = false
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            }
            loadDataWithBaseURL(null, response.body, "text/html", "UTF-8", null)
        }
        val details = "${response.url}\n${response.summary}"
        val form = column().apply {
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(text(details, 12f).apply { setTextIsSelectable(true) })
            addView(page, LinearLayout.LayoutParams(-1, dp(360)))
        }
        AlertDialog.Builder(this)
            .setView(form)
            .setPositiveButton("Copy text") { _, _ ->
                val clip = ClipData.newPlainText("response", "$details\n\n${response.body.take(20_000)}")
                getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmRemove(account: Account) {
        AlertDialog.Builder(this)
            .setMessage("Remove ${account.handle}?")
            .setPositiveButton("Remove") { _, _ ->
                accounts.remove(account)
                store.save(accounts)
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addDialog() {
        val platform = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                Platform.values().map { it.label },
            )
        }
        val handle = EditText(this).apply {
            hint = "Handle, without @"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val form = column().apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(platform)
            addView(handle)
        }
        AlertDialog.Builder(this)
            .setTitle("Add account")
            .setView(form)
            .setPositiveButton("Add") { _, _ ->
                val name = handle.text.toString().trim().removePrefix("@")
                // Keeps a typed value from changing which page is requested.
                if (!HANDLE.matches(name)) {
                    toast("Enter just the handle, not a link")
                } else {
                    val account = Account(Platform.values()[platform.selectedItemPosition], name)
                    accounts.add(account)
                    store.save(accounts)
                    check(account)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun ago(time: Long) =
        DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun text(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
