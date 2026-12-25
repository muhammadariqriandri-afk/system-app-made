package com.litebrowser

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.*
import android.net.Uri
import android.os.*
import android.util.Patterns
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*

class MainActivity : Activity() {
    private inner class Tab(var url: String) {
        val web = createWeb()
        var loaded = false
    }

    private val tabs = mutableListOf<Tab>()
    private var current = 0
    private var mode = 0 // 0 terang, 1 gelap, 2 gradient
    private var desktop = false
    private var upload: ValueCallback<Array<Uri>>? = null
    private var fullscreen: View? = null
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var content: FrameLayout
    private lateinit var home: ScrollView
    private lateinit var count: Button
    private lateinit var root: LinearLayout
    private val prefs by lazy { getSharedPreferences("browser", 0) }
    private val tab get() = tabs[current]
    private val fg get() = if (mode == 0) 0xFF1B1B1F.toInt() else Color.WHITE
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val engines = listOf(
        "Google" to "https://www.google.com/search?q=",
        "DuckDuckGo" to "https://duckduckgo.com/?q=",
        "Bing" to "https://www.bing.com/search?q=")
    private val sites = listOf(
        "Google" to "google.com", "YouTube" to "youtube.com", "Wikipedia" to "wikipedia.org", "Facebook" to "facebook.com",
        "Instagram" to "instagram.com", "X" to "x.com", "TikTok" to "tiktok.com", "WhatsApp" to "web.whatsapp.com",
        "Reddit" to "reddit.com", "Amazon" to "amazon.com", "GitHub" to "github.com", "LinkedIn" to "linkedin.com",
        "Netflix" to "netflix.com", "Tokopedia" to "tokopedia.com", "Shopee" to "shopee.co.id", "Detik" to "detik.com")

    private fun background(): Drawable = when (mode) {
        0 -> ColorDrawable(0xFFF6F4FB.toInt())
        1 -> ColorDrawable(0xFF16161C.toInt())
        else -> GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF23155B.toInt(), 0xFF6A1B7A.toInt(), 0xFF0B5563.toInt()))
    }

    override fun onCreate(state: Bundle?) {
        mode = prefs.getInt("theme", 0); desktop = prefs.getBoolean("desktop", false)
        setTheme(if (mode == 0) android.R.style.Theme_Material_Light_NoActionBar else android.R.style.Theme_Material_NoActionBar)
        super.onCreate(state)

        address = EditText(this).apply {
            setHint(R.string.hint); isSingleLine = true; setTextColor(fg); setSelectAllOnFocus(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { v, _, _ -> go(v.text.toString()); true }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        content = FrameLayout(this)
        home = createHome()
        content.addView(home)

        val bar = LinearLayout(this)
        fun button(label: String, action: () -> Unit) = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = label; textSize = 18f; setTextColor(fg); setOnClickListener { action() }
            bar.addView(this, LinearLayout.LayoutParams(0, dp(52), 1f))
        }
        button("◀") { if (tab.url.isNotEmpty() && tab.web.canGoBack()) tab.web.goBack() }
        button("▶") { if (tab.web.canGoForward()) tab.web.goForward() }
        button("🏠") { replace("") }
        button("⟳") { if (tab.url.isNotEmpty()) tab.web.reload() }
        count = button("1") { showTabs() }
        button("🎨") { save(); prefs.edit().putInt("theme", (mode + 1) % 3).apply(); recreate() }
        button("⋮") { menu() }

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; this.background = this@MainActivity.background()
            isFocusableInTouchMode = true
            addView(address); addView(progress, -1, dp(4))
            addView(content, LinearLayout.LayoutParams(-1, 0, 1f)); addView(bar)
        }
        setContentView(root)

        prefs.getString("tabs", "")!!.split("\n").take(8).forEach { tabs.add(Tab(it)) }
        current = prefs.getInt("current", 0).coerceIn(0, tabs.size - 1)
        show()
        if (state == null) open(intent)
    }

    private fun createHome() = ScrollView(this).apply {
        val grid = GridLayout(context).apply { columnCount = 4; setPadding(dp(8), dp(16), dp(8), dp(16)) }
        val width = resources.displayMetrics.widthPixels - dp(16)
        sites.forEachIndexed { i, (name, host) ->
            val icon = TextView(context).apply {
                text = name.take(1); textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                this.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.HSVToColor(floatArrayOf((i * 47 % 360).toFloat(), .65f, .75f)))
                }
            }
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10))
                addView(icon, dp(52), dp(52))
                addView(TextView(context).apply { text = name; textSize = 12f; setTextColor(fg); gravity = Gravity.CENTER; isSingleLine = true })
                setOnClickListener { load("https://$host") }
            }
            grid.addView(cell, ViewGroup.LayoutParams(width / 4, -2))
        }
        addView(grid)
    }

    private fun createWeb() = WebView(this).apply {
        val main = this@MainActivity
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        if (desktop) settings.userAgentString = settings.userAgentString
            .replace(Regex("\\(Linux; Android[^)]*\\)"), "(X11; Linux x86_64)").replace("Mobile ", "")
        if (Build.VERSION.SDK_INT >= 33) settings.isAlgorithmicDarkeningAllowed = mode == 1
        CookieManager.getInstance().setAcceptCookie(true)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                return when (uri.scheme?.lowercase()) {
                    "http", "https" -> false
                    "file", "content", "javascript" -> true
                    else -> { if (request.hasGesture()) external(view, uri.toString()); true }
                }
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = visit(view, url)
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = visit(view, url)
            override fun onPageFinished(view: WebView, url: String) {
                if (url.startsWith("http")) main.remember("history", url, view.title ?: url)
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, value: Int) {
                if (main.tabs.isNotEmpty() && view === main.tab.web) {
                    main.progress.progress = value
                    main.progress.visibility = if (value < 100) View.VISIBLE else View.INVISIBLE
                }
            }
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                main.upload?.onReceiveValue(null)
                main.upload = callback
                return try { main.startActivityForResult(params.createIntent(), 1); true }
                catch (e: Exception) { main.upload = null; false }
            }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                main.fullscreen = view; main.fullscreenDone = callback
                main.root.visibility = View.GONE
                main.addContentView(view, ViewGroup.LayoutParams(-1, -1))
                main.window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            }
            override fun onHideCustomView() = main.leaveFullscreen()
        }
        setDownloadListener { url, agent, disposition, mime, _ -> main.download(url, agent, disposition, mime) }
    }

    private fun leaveFullscreen() {
        val view = fullscreen ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        fullscreen = null
        fullscreenDone?.onCustomViewHidden()
        root.visibility = View.VISIBLE
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
    }

    private fun visit(view: WebView, url: String) {
        val owner = tabs.find { it.web === view } ?: return
        if (!url.startsWith("http")) return
        owner.url = url
        if (owner === tab && !address.hasFocus()) address.setText(url)
    }

    private fun show() {
        val t = tab
        for (i in content.childCount - 1 downTo 0) if (content.getChildAt(i) is WebView) content.removeViewAt(i)
        home.visibility = if (t.url.isEmpty()) View.VISIBLE else View.GONE
        if (t.url.isNotEmpty()) {
            content.addView(t.web)
            if (!t.loaded) { t.loaded = true; t.web.loadUrl(t.url) }
        }
        address.setText(t.url)
        progress.visibility = View.INVISIBLE
        count.text = "⧉${tabs.size}"
    }
    private fun load(url: String) {
        tab.url = url; tab.loaded = true; tab.web.loadUrl(url)
        address.clearFocus(); show()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
    }
    private fun go(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val lower = text.lowercase()
        val search = engines[prefs.getInt("engine", 0)].second + Uri.encode(text)
        load(when {
            lower.startsWith("http://") || lower.startsWith("https://") -> text
            ' ' !in text && Patterns.WEB_URL.matcher(text).matches() -> "https://$text"
            else -> search
        })
    }
    private fun replace(url: String) {
        val old = tab.web
        content.removeView(old)
        tabs[current] = Tab(url)
        old.destroy()
        show()
    }
    private fun addTab(url: String) {
        if (tabs.size >= 8) return toast(R.string.limit)
        tabs.add(Tab(url)); current = tabs.size - 1; show()
    }
    private fun closeTab() {
        if (tabs.size == 1) return replace("")
        val old = tabs.removeAt(current)
        content.removeView(old.web); old.web.destroy()
        current = current.coerceAtMost(tabs.size - 1); show()
    }
    private fun showTabs() {
        val names = tabs.mapIndexed { i, t -> (if (i == current) "● " else "") + (t.web.title?.takeIf { t.url.isNotEmpty() } ?: t.url.ifEmpty { getString(R.string.new_tab) }) }
        AlertDialog.Builder(this).setTitle(R.string.tabs)
            .setItems(names.toTypedArray()) { _, i -> current = i; show() }
            .setPositiveButton(R.string.new_tab) { _, _ -> addTab("") }
            .setNegativeButton(R.string.close_tab) { _, _ -> closeTab() }.show()
    }

    private fun items(key: String) = prefs.getString(key, "")!!.split("\n").filter { it.isNotEmpty() }
    private fun remember(key: String, url: String, title: String) {
        val line = url + "\t" + title.replace("\n", " ").replace("\t", " ")
        val list = listOf(line) + items(key).filter { it.substringBefore("\t") != url }
        prefs.edit().putString(key, list.take(100).joinToString("\n")).apply()
    }
    private fun showList(key: String, title: Int) {
        val list = items(key)
        if (list.isEmpty()) return toast(R.string.empty)
        AlertDialog.Builder(this).setTitle(title)
            .setItems(list.map { it.substringAfter("\t") }.toTypedArray()) { _, i -> load(list[i].substringBefore("\t")) }
            .setNeutralButton(R.string.clear) { _, _ -> prefs.edit().remove(key).apply() }.show()
    }

    private fun menu() {
        val ids = listOf(R.string.bookmarks, R.string.add_bookmark, R.string.history, R.string.desktop,
            R.string.find, R.string.share, R.string.engine, R.string.clear_data)
        val names = ids.map { getString(it) + if (it == R.string.desktop && desktop) " ✓" else "" }
        AlertDialog.Builder(this).setItems(names.toTypedArray()) { _, i ->
            val url = tab.url
            when (ids[i]) {
                R.string.bookmarks -> showList("bookmarks", R.string.bookmarks)
                R.string.add_bookmark -> if (url.isNotEmpty()) { remember("bookmarks", url, tab.web.title ?: url); toast(R.string.saved) }
                R.string.history -> showList("history", R.string.history)
                R.string.desktop -> { desktop = !desktop; prefs.edit().putBoolean("desktop", desktop).apply(); save(); recreate() }
                R.string.find -> if (url.isNotEmpty()) find()
                R.string.share -> if (url.isNotEmpty()) startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null))
                R.string.engine -> AlertDialog.Builder(this).setSingleChoiceItems(
                    engines.map { it.first }.toTypedArray(), prefs.getInt("engine", 0)) { d, n ->
                    prefs.edit().putInt("engine", n).apply(); d.dismiss() }.show()
                R.string.clear_data -> {
                    prefs.edit().remove("history").apply()
                    CookieManager.getInstance().removeAllCookies(null)
                    WebStorage.getInstance().deleteAllData()
                    tab.web.clearCache(true); toast(R.string.saved)
                }
            }
        }.show()
    }
    private fun find() {
        val input = EditText(this).apply { isSingleLine = true }
        val web = tab.web
        val dialog = AlertDialog.Builder(this).setTitle(R.string.find).setView(input)
            .setPositiveButton("▼", null).setNegativeButton(android.R.string.cancel, null).create()
        dialog.setOnDismissListener { web.clearMatches() }
        dialog.show()
        var last = ""
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val q = input.text.toString()
            if (q == last) web.findNext(true) else { last = q; web.findAllAsync(q) }
        }
    }

    private fun external(view: WebView, url: String) {
        var intent: Intent? = null
        try {
            intent = if (url.startsWith("intent:")) Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            else Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addCategory(Intent.CATEGORY_BROWSABLE); intent.component = null; intent.selector = null
            startActivity(intent)
        } catch (e: Exception) {
            val fallback = intent?.getStringExtra("browser_fallback_url")
            if (fallback != null && fallback.startsWith("http")) view.loadUrl(fallback) else toast(R.string.unsupported)
        }
    }
    private fun download(url: String, agent: String, disposition: String?, mime: String?) {
        if (!url.startsWith("http")) return toast(R.string.unsupported)
        if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 2); return
        }
        val name = URLUtil.guessFileName(url, disposition, mime)
        AlertDialog.Builder(this).setTitle(R.string.download).setMessage(name)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                try {
                    val request = DownloadManager.Request(Uri.parse(url)).setMimeType(mime)
                        .addRequestHeader("User-Agent", agent)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                    CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
                    getSystemService(DownloadManager::class.java).enqueue(request)
                } catch (e: Exception) { toast(R.string.unsupported) }
            }.show()
    }

    private fun toast(id: Int) { Toast.makeText(this, id, Toast.LENGTH_SHORT).show() }
    private fun open(intent: Intent) {
        val url = intent.dataString ?: return
        if (intent.action != Intent.ACTION_VIEW || !url.startsWith("http", true)) return
        if (tab.url.isEmpty()) load(url) else addTab(url)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); open(intent) }
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (code != 1) return
        upload?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data))
        upload = null
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (fullscreen != null) leaveFullscreen()
        else if (tab.url.isNotEmpty() && tab.web.canGoBack()) tab.web.goBack()
        else if (tab.url.isNotEmpty()) replace("")
        else finish()
    }
    private fun save() {
        prefs.edit().putString("tabs", tabs.joinToString("\n") { it.url }).putInt("current", current).apply()
    }
    override fun onPause() { save(); tabs.forEach { it.web.onPause() }; CookieManager.getInstance().flush(); super.onPause() }
    override fun onResume() { super.onResume(); tabs.forEach { it.web.onResume() } }
    override fun onDestroy() { content.removeAllViews(); tabs.forEach { it.web.destroy() }; super.onDestroy() }
}
