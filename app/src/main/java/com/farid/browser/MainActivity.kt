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
        val navy = Color.rgb(22, 48, 82)
        val blue = Color.rgb(35, 105, 190)
        val pale = Color.rgb(240, 245, 251)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pale)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(navy)
            setPadding(16, 12, 16, 14)
        }
        header.addView(TextView(this).apply {
            text = "FARID BROWSER"
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            letterSpacing = 0.06f
        })
        header.addView(TextView(this).apply {
            text = "Navigation et recherche intelligente"
            textSize = 12f
            setTextColor(Color.rgb(205, 220, 240))
        })
        root.addView(header)

        val searchOuter = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10, 8, 10, 8)
            setBackgroundColor(pale)
        }
        val searchCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(7, 5, 7, 5)
            background = rounded(Color.WHITE, 15, Color.rgb(220, 228, 239))
        }
        engineSpinner = Spinner(this)
        engineSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, engines.map { it.name })
        if (engines.isNotEmpty()) engineSpinner.setSelection(prefs.getInt("engine_index", 0).coerceIn(0, engines.lastIndex))
        searchCard.addView(engineSpinner, LinearLayout.LayoutParams(104, 48))
        addressBar = EditText(this).apply {
            hint = "Rechercher ou saisir une adresse"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.rgb(34, 48, 66))
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(8, 4, 8, 4)
            background = null
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    navigate(text.toString()); true
                } else false
            }
        }
        searchCard.addView(addressBar, LinearLayout.LayoutParams(0, 48, 1f))
        searchCard.addView(styledButton("Aller", blue, Color.WHITE) { navigate(addressBar.text.toString()) },
            LinearLayout.LayoutParams(64, 44))
        searchOuter.addView(searchCard)
        root.addView(searchOuter)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 5, 8, 7)
            background = rounded(Color.WHITE, 16, Color.rgb(226, 233, 242))
        }
        val first = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        first.addView(actionTile("Mes sites", "Sites enregistrés", Color.rgb(41, 112, 190)) { showSites() }, tileParams())
        first.addView(actionTile("Favoris", "Pages sauvegardées", Color.rgb(18, 145, 120)) { showFavorites() }, tileParams())
        first.addView(actionTile("Ajouter", "Sauvegarder la page", Color.rgb(126, 88, 180)) { saveFavorite() }, tileParams())
        panel.addView(first)
        val second = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        second.addView(actionTile("Recherche globale", "Chercher dans vos sites", Color.rgb(218, 126, 38)) { showGlobalSearchDialog() }, tileParams())
        second.addView(actionTile("Nouvel onglet", "Ouvrir une page", Color.rgb(48, 132, 160)) { addTab("https://www.google.com") }, tileParams())
        second.addView(actionTile("Paramètres", "Réglages du navigateur", Color.rgb(83, 99, 120)) { showSettings() }, tileParams())
        panel.addView(second)
        root.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { setMargins(10, 0, 10, 8) })

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(blue)
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 3))
        pageTitle = TextView(this).apply {
            text = "Prêt"
            textSize = 11f
            setTextColor(Color.rgb(90, 105, 125))
            setPadding(12, 5, 12, 5)
            maxLines = 1
            setBackgroundColor(pale)
        }
        root.addView(pageTitle)
        webContainer = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        root.addView(webContainer, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(5, 6, 5, 6)
            setBackgroundColor(navy)
        }
        nav.addView(bottomButton("‹", "Retour") { currentWeb()?.let { if (it.canGoBack()) it.goBack() } }, weightParams())
        nav.addView(bottomButton("›", "Suivant") { currentWeb()?.let { if (it.canGoForward()) it.goForward() } }, weightParams())
        nav.addView(bottomButton("⌂", "Accueil") { navigate("https://www.google.com") }, weightParams())
        nav.addView(bottomButton("↻", "Actualiser") { currentWeb()?.reload() }, weightParams())
        tabsButton = bottomButton("▢", "Onglets 0") { showTabs() }
        nav.addView(tabsButton, weightParams())
        root.addView(nav)
        setContentView(root)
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
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(1, 2, 1, 2)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            addView(TextView(this@MainActivity).apply {
                text = symbol
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            })
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(220, 231, 245))
                maxLines = 1
            })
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
