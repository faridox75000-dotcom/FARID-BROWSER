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
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : Activity() {
    private data class Engine(val name: String, val template: String)
    private data class Favorite(val title: String, val url: String)

    private lateinit var addressBar: EditText
    private lateinit var engineSpinner: Spinner
    private lateinit var progress: ProgressBar
    private lateinit var pageTitle: TextView
    private lateinit var webContainer: FrameLayout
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
        val launchUrl = intent?.dataString?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: "https://www.google.com"
        addTab(launchUrl)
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
        assets.open("ad_hosts.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                .forEach { blockedHosts.add(it) }
        }
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val heading = TextView(this).apply {
            text = "FARID BROWSER"
            textSize = 18f
            setTextColor(Color.rgb(25, 45, 75))
            setPadding(14, 8, 14, 4)
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(heading)

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(6, 3, 6, 3)
        }
        engineSpinner = Spinner(this)
        val engineNames = engines.map { it.name }
        engineSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, engineNames)
        if (engines.isNotEmpty()) {
            engineSpinner.setSelection(prefs.getInt("engine_index", 0).coerceIn(0, engines.lastIndex))
        }
        searchRow.addView(engineSpinner, LinearLayout.LayoutParams(112, 46))

        addressBar = EditText(this).apply {
            hint = "Rechercher ou saisir une adresse"
            setSingleLine(true)
            textSize = 14f
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(8, 4, 8, 4)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    navigate(text.toString()); true
                } else false
            }
        }
        searchRow.addView(addressBar, LinearLayout.LayoutParams(0, 46, 1f))
        val go = smallButton("OK") { navigate(addressBar.text.toString()) }
        searchRow.addView(go, LinearLayout.LayoutParams(48, 46))
        root.addView(searchRow)

        val toolsRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(4, 2, 4, 1)
        }
        toolsRow1.addView(toolButton("Sites") { showSites() }, weightParams())
        toolsRow1.addView(toolButton("Favoris") { showFavorites() }, weightParams())
        toolsRow1.addView(toolButton("Ajouter favori") { saveFavorite() }, weightParams())
        root.addView(toolsRow1)

        val toolsRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(4, 1, 4, 3)
        }
        toolsRow2.addView(toolButton("Recherche multi-sites") { showGlobalSearchDialog() }, weightParams())
        toolsRow2.addView(toolButton("Nouvel onglet") { addTab("https://www.google.com") }, weightParams())
        toolsRow2.addView(toolButton("Paramètres") { showSettings() }, weightParams())
        root.addView(toolsRow2)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 3))
        pageTitle = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.DKGRAY)
            setPadding(10, 2, 10, 2)
            maxLines = 1
        }
        root.addView(pageTitle)

        webContainer = FrameLayout(this)
        root.addView(webContainer, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(3, 2, 3, 2)
        }
        nav.addView(smallButton("Retour") { currentWeb()?.let { if (it.canGoBack()) it.goBack() } }, weightParams())
        nav.addView(smallButton("Suivant") { currentWeb()?.let { if (it.canGoForward()) it.goForward() } }, weightParams())
        nav.addView(smallButton("Accueil") { navigate("https://www.google.com") }, weightParams())
        nav.addView(smallButton("Actualiser") { currentWeb()?.reload() }, weightParams())
        tabsButton = smallButton("Onglets 0") { showTabs() }
        nav.addView(tabsButton, weightParams())
        root.addView(nav)
        setContentView(root)
    }

    private fun weightParams() = LinearLayout.LayoutParams(0, 48, 1f)

    private fun toolButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        minHeight = 48
        minimumHeight = 48
        setPadding(4, 4, 4, 4)
        setOnClickListener { action() }
    }

    private fun smallButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 11f
        isAllCaps = false
        minHeight = 48
        minimumHeight = 48
        setPadding(2, 3, 2, 3)
        setOnClickListener { action() }
    }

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
            .setNeutralButton("Effacer les favoris") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Effacer tous les favoris ?")
                    .setMessage("Cette action ne peut pas être annulée.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Effacer") { _, _ ->
                        prefs.edit().remove("favorites").apply()
                        Toast.makeText(this, "Favoris effacés", Toast.LENGTH_SHORT).show()
                    }
                    .show()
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
            setSupportMultipleWindows(false)
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
        }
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
                    webViews.size -> addTab("https://www.google.com")
                    webViews.size + 1 -> closeCurrentTab()
                    else -> switchTab(which)
                }
            }.show()
    }

    private fun closeCurrentTab() {
        if (webViews.size <= 1) {
            currentWeb()?.loadUrl("https://www.google.com")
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
        if (::tabsButton.isInitialized) tabsButton.text = "Onglets ${webViews.size}"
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
        currentWeb()?.loadUrl(target)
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

    private fun showSites() {
        val entries = sites.toMutableList()
        entries.add("Shahed pro — lien non fourni")
        entries.add("شاهد برو — lien non fourni")
        AlertDialog.Builder(this).setTitle("Mes sites (${sites.size + 2})")
            .setItems(entries.toTypedArray()) { _, which ->
                if (which < sites.size) navigate(sites[which])
                else Toast.makeText(this, "Aucune adresse enregistrée pour ce service", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Fermer", null).show()
    }

    private fun readFavorites(): MutableList<Favorite> {
        val raw = prefs.getStringSet("favorites", emptySet()) ?: emptySet()
        return raw.mapNotNull {
            val split = it.split("\t", limit = 2)
            if (split.size == 2) Favorite(split[0], split[1]) else null
        }.sortedBy { it.title.lowercase() }.toMutableList()
    }

    private fun saveFavorite() {
        val url = currentWeb()?.url ?: return
        val title = currentWeb()?.title?.takeIf { it.isNotBlank() } ?: url
        val favorites = readFavorites()
        if (favorites.any { it.url == url }) {
            Toast.makeText(this, "Déjà dans les favoris", Toast.LENGTH_SHORT).show()
            return
        }
        favorites.add(Favorite(title, url))
        prefs.edit().putStringSet("favorites", favorites.map { it.title + "\t" + it.url }.toSet()).apply()
        Toast.makeText(this, "Favori enregistré", Toast.LENGTH_SHORT).show()
    }

    private fun showFavorites() {
        val favorites = readFavorites()
        if (favorites.isEmpty()) {
            Toast.makeText(this, "Aucun favori enregistré", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Favoris")
            .setItems(favorites.map { it.title }.toTypedArray()) { _, which -> navigate(favorites[which].url) }
            .setNegativeButton("Fermer", null).show()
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
        if (web?.canGoBack() == true) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        webViews.forEach { it.stopLoading(); it.destroy() }
        webViews.clear()
        super.onDestroy()
    }
}
