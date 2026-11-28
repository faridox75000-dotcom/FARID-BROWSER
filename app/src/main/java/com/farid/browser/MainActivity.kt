package com.farid.browser

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : Activity() {
    private data class Engine(val name: String, val template: String)

    private lateinit var addressBar: EditText
    private lateinit var engineSpinner: Spinner
    private lateinit var progress: ProgressBar
    private lateinit var pageTitle: TextView
    private lateinit var webContainer: FrameLayout
    private lateinit var homePanel: LinearLayout
    private lateinit var siteListContainer: LinearLayout
    private lateinit var tabsButton: Button
    private val webViews = mutableListOf<WebView>()
    private var activeTab = 0
    private val engines = mutableListOf<Engine>()
    private val sites = mutableListOf<String>()
    private val blockedHosts = mutableSetOf<String>()
    private val prefs by lazy { getSharedPreferences("farid_browser", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadDataFiles()
        buildInterface()
        val launchUrl = intent?.dataString?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        addTab(launchUrl)
        showHomePage()
    }

    private fun loadDataFiles() {
        assets.open("engines.tsv").bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val parts = line.split("\t")
                if (parts.size >= 2) engines.add(Engine(parts[0], parts[1]))
            }
        }
        assets.open("sites.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.forEach { sites.add(it) }
        }
        (prefs.getStringSet("custom_sites", emptySet()) ?: emptySet()).forEach { if (it !in sites) sites.add(it) }
        assets.open("ad_hosts.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                .forEach { blockedHosts.add(it) }
        }
    }

    private fun buildInterface() {
        val navy = Color.rgb(20, 43, 72)
        val blue = Color.rgb(32, 105, 184)
        val pale = Color.rgb(243, 247, 252)
        window.statusBarColor = navy
        window.navigationBarColor = navy

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pale)
            fitsSystemWindows = true
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 14, 18, 14)
            setBackgroundColor(navy)
        }
        header.addView(TextView(this).apply {
            text = "FARID BROWSER"
            textSize = 23f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            letterSpacing = 0.04f
        })
        header.addView(TextView(this).apply {
            text = "Votre navigateur, vos sites, votre recherche"
            textSize = 12f
            setTextColor(Color.rgb(210, 224, 241))
        })
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        val searchArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 10)
            setBackgroundColor(pale)
        }
        val engineLabel = TextView(this).apply {
            text = "MOTEUR DE RECHERCHE"
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(75, 91, 111))
        }
        searchArea.addView(engineLabel)
        engineSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, engines.map { it.name })
            if (engines.isNotEmpty()) setSelection(prefs.getInt("engine_index", 0).coerceIn(0, engines.lastIndex))
        }
        searchArea.addView(engineSpinner, LinearLayout.LayoutParams(-1, 48))
        val searchCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 4, 8, 4)
            background = rounded(Color.WHITE, 16, Color.rgb(211, 222, 235))
        }
        addressBar = EditText(this).apply {
            hint = "Rechercher ou saisir une adresse"
            setSingleLine(true)
            textSize = 16f
            setTextColor(Color.rgb(30, 45, 63))
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(8, 8, 8, 8)
            background = null
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    performMainSearch()
                    true
                } else false
            }
        }
        searchCard.addView(addressBar, LinearLayout.LayoutParams(0, 54, 1f))
        searchCard.addView(styledButton("Rechercher", blue, Color.WHITE) { performMainSearch() },
            LinearLayout.LayoutParams(112, 48))
        searchArea.addView(searchCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 7 })
        val siteSearchButton = styledButton("Rechercher dans mes sites", Color.rgb(17, 133, 112), Color.WHITE) {
            showGlobalSearchDialog()
        }
        searchArea.addView(siteSearchButton, LinearLayout.LayoutParams(-1, 48).apply { topMargin = 8 })
        root.addView(searchArea, LinearLayout.LayoutParams(-1, -2))

        homePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 4, 14, 12)
            setBackgroundColor(pale)
        }
        val sitesHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(2, 8, 2, 8)
        }
        sitesHeader.addView(TextView(this).apply {
            text = "MES SITES"
            textSize = 17f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(navy)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        sitesHeader.addView(styledButton("+ Ajouter un site", blue, Color.WHITE) { showAddSiteDialog() },
            LinearLayout.LayoutParams(-2, 44))
        homePanel.addView(sitesHeader)
        val countLabel = TextView(this).apply {
            text = "Tous vos sites au même endroit"
            textSize = 12f
            setTextColor(Color.rgb(100, 113, 130))
            setPadding(2, 0, 2, 8)
        }
        homePanel.addView(countLabel)
        val listScroll = ScrollView(this).apply {
            isFillViewport = false
            clipToPadding = false
        }
        siteListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 14, Color.rgb(224, 232, 241))
            setPadding(8, 6, 8, 6)
        }
        listScroll.addView(siteListContainer)
        homePanel.addView(listScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        renderSiteList()
        root.addView(homePanel, LinearLayout.LayoutParams(-1, 0, 1f))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(blue)
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 3))
        pageTitle = TextView(this).apply {
            text = "Prêt"
            textSize = 12f
            setTextColor(Color.rgb(83, 101, 122))
            setPadding(12, 6, 12, 6)
            maxLines = 1
            setBackgroundColor(pale)
        }
        root.addView(pageTitle)
        webContainer = FrameLayout(this).apply { setBackgroundColor(Color.WHITE); visibility = View.GONE }
        root.addView(webContainer, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(4, 5, 4, 5)
            setBackgroundColor(navy)
        }
        nav.addView(bottomButton("‹", "Retour") { currentWeb()?.let { if (it.canGoBack()) it.goBack() else showHomePage() } }, weightParams())
        nav.addView(bottomButton("›", "Suivant") { currentWeb()?.let { if (it.canGoForward()) it.goForward() } }, weightParams())
        nav.addView(bottomButton("⌂", "Accueil") { showHomePage() }, weightParams())
        nav.addView(bottomButton("↻", "Actualiser") { currentWeb()?.reload() }, weightParams())
        tabsButton = bottomButton("▢", "Onglets 0") { showTabs() }
        nav.addView(tabsButton, weightParams())
        root.addView(nav, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun showHomePage() {
        homePanel.visibility = View.VISIBLE
        webContainer.visibility = View.GONE
        pageTitle.visibility = View.GONE
        progress.visibility = View.GONE
        addressBar.setText("")
        addressBar.hint = "Rechercher ou saisir une adresse"
    }

    private fun showBrowser() {
        homePanel.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        pageTitle.visibility = View.VISIBLE
        currentWeb()?.let { web ->
            webContainer.removeAllViews()
            webContainer.addView(web, FrameLayout.LayoutParams(-1, -1))
        }
    }

    private fun performMainSearch() {
        val value = addressBar.text.toString().trim()
        if (value.isEmpty()) return
        val target = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.matches(Regex("^[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/.*)?$")) -> "https://$value"
            else -> {
                val engine = engines.getOrNull(engineSpinner.selectedItemPosition) ?: engines.first()
                engine.template.replace("{q}", URLEncoder.encode(value, "UTF-8"))
            }
        }
        hideKeyboard()
        if (currentWeb() == null) addTab(target) else {
            showBrowser()
            currentWeb()?.loadUrl(target)
        }
    }

    private fun renderSiteList() {
        if (!::siteListContainer.isInitialized) return
        siteListContainer.removeAllViews()
        val allSites = sites.distinct()
        allSites.forEachIndexed { index, site ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(10, 8, 10, 8)
                minimumHeight = 54
                isClickable = true
                isFocusable = true
                background = android.util.TypedValue().let {
                    val out = android.util.TypedValue()
                    theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)
                    getDrawable(out.resourceId)
                }
                setOnClickListener { navigate(site) }
            }
            row.addView(TextView(this).apply {
                text = (index + 1).toString()
                textSize = 12f
                setTextColor(Color.rgb(105, 120, 139))
                gravity = Gravity.CENTER
                background = rounded(Color.rgb(235, 242, 249), 18)
            }, LinearLayout.LayoutParams(30, 30))
            row.addView(TextView(this).apply {
                text = site.removePrefix("https://").removePrefix("http://").trimEnd('/')
                textSize = 15f
                setTextColor(Color.rgb(35, 53, 75))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(12, 0, 4, 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = "›"
                textSize = 23f
                setTextColor(Color.rgb(105, 125, 148))
            })
            siteListContainer.addView(row)
            if (index < allSites.lastIndex) siteListContainer.addView(View(this).apply {
                setBackgroundColor(Color.rgb(235, 239, 245))
            }, LinearLayout.LayoutParams(-1, 1))
        }
    }

    private fun showAddSiteDialog() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 8, 22, 4)
        }
        val urlInput = EditText(this).apply {
            hint = "Adresse du site (ex. https://example.com)"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        content.addView(urlInput)
        AlertDialog.Builder(this).setTitle("Ajouter un site")
            .setView(content)
            .setPositiveButton("Ajouter") { _, _ ->
                var url = urlInput.text.toString().trim()
                if (url.isNotEmpty()) {
                    if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
                    val host = Uri.parse(url).host
                    if (host.isNullOrBlank()) {
                        Toast.makeText(this, "Adresse invalide", Toast.LENGTH_SHORT).show()
                    } else {
                        if (sites.none { it.equals(url, true) }) {
                            sites.add(url)
                            prefs.edit().putStringSet("custom_sites", (prefs.getStringSet("custom_sites", emptySet()) ?: emptySet()) + url).apply()
                            renderSiteList()
                            Toast.makeText(this, "Site ajouté", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun rounded(fill: Int, radiusDp: Int, stroke: Int = fill) =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = radiusDp * resources.displayMetrics.density
            setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), stroke)
        }

    private fun tileParams() = LinearLayout.LayoutParams(0, 64, 1f).apply { setMargins(3, 4, 3, 4) }

    private fun actionTile(label: String, subtitle: String, color: Int, action: () -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(2, 4, 2, 4)
            background = rounded(Color.WHITE, 12, Color.rgb(233, 238, 245))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 12f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(color)
                maxLines = 1
            })
            addView(TextView(this@MainActivity).apply {
                text = subtitle
                textSize = 8f
                gravity = Gravity.CENTER
                setTextColor(Color.DKGRAY)
                maxLines = 1
            })
        }

    private fun styledButton(label: String, color: Int, textColor: Int, action: () -> Unit) =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(textColor)
            background = rounded(color, 12)
            minHeight = 44
            minimumHeight = 44
            setPadding(4, 2, 4, 2)
            setOnClickListener { action() }
        }

    private fun bottomButton(symbol: String, label: String, action: () -> Unit) =
        Button(this).apply {
            text = "$symbol\n$label"
            textSize = 10f
            isAllCaps = false
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(30, 62, 99), 10)
            minHeight = 52
            minimumHeight = 52
            setPadding(0, 0, 0, 0)
            setOnClickListener { action() }
        }

    private fun weightParams() = LinearLayout.LayoutParams(0, 52, 1f)
    private fun smallButton(label: String, action: () -> Unit) =
        styledButton(label, Color.rgb(35, 105, 190), Color.WHITE, action)
    private fun toolButton(label: String, action: () -> Unit) =
        styledButton(label, Color.rgb(35, 105, 190), Color.WHITE, action)

    private fun showSettings() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 4)
        }
        content.addView(TextView(this).apply {
            text = "Moteur de recherche par défaut"
            textSize = 14f
            setTextColor(Color.DKGRAY)
        })
        val selector = Spinner(this)
        selector.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            engines.map { it.name }
        )
        selector.setSelection(engineSpinner.selectedItemPosition.coerceAtLeast(0))
        content.addView(selector, LinearLayout.LayoutParams(-1, 52))
        content.addView(TextView(this).apply {
            text = "Protection actuelle : blocage de domaines publicitaires et refus des fenêtres pop-up. Certains bandeaux ou publicités intégrés aux sites peuvent encore apparaître."
            textSize = 13f
            setTextColor(Color.DKGRAY)
            setPadding(0, 12, 0, 12)
        })
        AlertDialog.Builder(this)
            .setTitle("Paramètres de FARID BROWSER")
            .setView(content)
            .setPositiveButton("Enregistrer") { _, _ ->
                engineSpinner.setSelection(selector.selectedItemPosition)
                prefs.edit().putInt("engine_index", selector.selectedItemPosition).apply()
                Toast.makeText(this, "Paramètres enregistrés", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun currentWeb(): WebView? = webViews.getOrNull(activeTab)

    private fun addTab(initialUrl: String?) {
        val web = WebView(this)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
        }
        // Refuse third-party cookies to reduce cross-site tracking and some ad delivery.
        // This can affect embedded sign-in flows and third-party media players.
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val host = request.url.host?.lowercase() ?: return null
                val blocked = blockedHosts.any { host == it || host.endsWith(".$it") }
                return if (blocked) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val host = request.url.host?.lowercase() ?: return false
                return blockedHosts.any { host == it || host.endsWith(".$it") }
            }
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (view === currentWeb()) {
                    addressBar.setText(url)
                    pageTitle.text = "Chargement…"
                }
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (view === currentWeb()) {
                    addressBar.setText(url)
                    pageTitle.text = view.title ?: url
                    progress.visibility = View.GONE
                }
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            // Refuse les fenêtres publicitaires et les pop-ups ouverts par window.open / target=_blank.
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean = false

            override fun onProgressChanged(view: WebView, value: Int) {
                if (view === currentWeb()) {
                    progress.progress = value
                    progress.visibility = if (value in 1..99) View.VISIBLE else View.GONE
                }
            }
        }
        web.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        })
        webViews.add(web)
        activeTab = webViews.lastIndex
        webContainer.addView(web, FrameLayout.LayoutParams(-1, -1))
        if (initialUrl != null) showBrowser()
        updateTabsLabel()
        initialUrl?.let { web.loadUrl(it) }
    }

    private fun switchTab(index: Int) {
        if (index !in webViews.indices) return
        activeTab = index
        webContainer.removeAllViews()
        webContainer.addView(webViews[index], FrameLayout.LayoutParams(-1, -1))
        addressBar.setText(webViews[index].url ?: "")
        pageTitle.text = webViews[index].title ?: ""
        updateTabsLabel()
    }

    private fun showTabs() {
        if (webViews.isEmpty()) return
        val labels = webViews.mapIndexed { i, web -> "${i + 1}. ${web.title ?: web.url ?: "Nouvel onglet"}" }.toMutableList()
        labels.add("＋ Nouvel onglet")
        labels.add("Fermer l’onglet actuel")
        AlertDialog.Builder(this).setTitle("Onglets ouverts")
            .setItems(labels.toTypedArray()) { _, which ->
                when (which) {
                    webViews.size -> { addTab(null); showHomePage() }
                    webViews.size + 1 -> closeCurrentTab()
                    else -> switchTab(which)
                }
            }.show()
    }

    private fun closeCurrentTab() {
        if (webViews.size <= 1) {
            currentWeb()?.loadUrl("about:blank")
            return
        }
        val removed = webViews.removeAt(activeTab)
        webContainer.removeView(removed)
        removed.stopLoading()
        removed.destroy()
        activeTab = (activeTab - 1).coerceAtLeast(0)
        switchTab(activeTab)
    }

    private fun updateTabsLabel() {
        if (::tabsButton.isInitialized) tabsButton.text = "▢\nOnglets ${webViews.size}"
    }

    private fun navigate(input: String) {
        val value = input.trim()
        if (value.isEmpty()) return
        val target = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.contains(" ") || !value.contains(".") -> {
                val engine = engines.getOrNull(engineSpinner.selectedItemPosition) ?: engines.first()
                engine.template.replace("{q}", URLEncoder.encode(value, "UTF-8"))
            }
            else -> "https://$value"
        }
        hideKeyboard()
        if (currentWeb() == null) addTab(target) else { showBrowser(); currentWeb()?.loadUrl(target) }
    }

    private fun hideKeyboard() {
        val keyboard = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        keyboard.hideSoftInputFromWindow(addressBar.windowToken, 0)
    }

    private fun showGlobalSearchDialog() {
        val input = EditText(this).apply {
            hint = "Titre, film, acteur ou mots-clés"
            setSingleLine(true)
            setPadding(24, 16, 24, 16)
        }
        AlertDialog.Builder(this)
            .setTitle("Recherche dans mes sites")
            .setMessage("La recherche globale interroge les pages indexées par le moteur de recherche.")
            .setView(input)
            .setPositiveButton("Continuer") { _, _ ->
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) showGlobalSearchGroups(query)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showGlobalSearchGroups(query: String) {
        // Les moteurs limitent la longueur et le nombre d'opérateurs d'une requête.
        // Des groupes réduits évitent une requête unique trop longue et peu fiable.
        val queryWords = query.trim().split(Regex("\\s+")).size
        val batchSize = ((31 - queryWords) / 2).coerceIn(1, 12)
        val groups = sites.chunked(batchSize)
        val labels = groups.mapIndexed { index, group ->
            "Groupe ${index + 1} — sites ${index * batchSize + 1} à ${index * batchSize + group.size}"
        }
        AlertDialog.Builder(this)
            .setTitle("Recherche multi-sites — ${sites.size} sites")
            .setMessage("Choisissez un groupe. Les résultats dépendent des pages indexées par le moteur.")
            .setItems(labels.toTypedArray()) { _, which ->
                searchSitesGroup(query, groups[which])
            }
            .setNeutralButton("Un seul site") { _, _ -> showSingleSiteSearch(query) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showSingleSiteSearch(query: String) {
        AlertDialog.Builder(this)
            .setTitle("Choisir un site")
            .setItems(sites.toTypedArray()) { _, which ->
                searchSitesGroup(query, listOf(sites[which]))
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun searchSitesGroup(query: String, domains: List<String>) {
        val siteFilter = domains.joinToString(" OR ") { "site:$it" }
        val fullQuery = "($siteFilter) $query"
        val engine = engines.getOrNull(engineSpinner.selectedItemPosition) ?: engines.first()
        val target = engine.template.replace("{q}", URLEncoder.encode(fullQuery, "UTF-8"))
        addTab(target)
    }

    private fun startDownload(url: String, userAgent: String, disposition: String, mimeType: String?) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mimeType)
            request.addRequestHeader("User-Agent", userAgent)
            CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
            request.setTitle(URLDecoder.decode(Uri.parse(url).lastPathSegment ?: "Téléchargement", "UTF-8"))
            request.setDescription("Téléchargement avec FARID BROWSER")
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, Uri.parse(url).lastPathSegment ?: "download")
            } else if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, Uri.parse(url).lastPathSegment ?: "download")
            } else {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 44)
                Toast.makeText(this, "Autorisez le stockage puis relancez le téléchargement", Toast.LENGTH_LONG).show()
                return
            }
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            Toast.makeText(this, "Téléchargement démarré", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Téléchargement impossible pour ce lien", Toast.LENGTH_LONG).show()
        }
    }

    override fun onBackPressed() {
        val web = currentWeb()
        if (webContainer.visibility == View.VISIBLE && web?.canGoBack() == true) web.goBack() else if (webContainer.visibility == View.VISIBLE) showHomePage() else super.onBackPressed()
    }

    override fun onDestroy() {
        webViews.forEach { it.stopLoading(); it.destroy() }
        webViews.clear()
        super.onDestroy()
    }
}
