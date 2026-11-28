# FARID BROWSER

Application Android native en Kotlin, basée sur Android WebView.

## Fonctions intégrées dans le code actuel

- Interface utilisateur en français.
- Liste des 135 adresses de sites enregistrées, plus les deux entrées Shahed pro / شاهد برو signalées sans adresse connue.
- Six moteurs de recherche : Google, Brave, Bing, DuckDuckGo, Yahoo et Qwant.
- Sélection du moteur utilisé pour les recherches textuelles.
- Plusieurs onglets WebView avec ajout, sélection et fermeture.
- Favoris enregistrés localement sur l'appareil.
- Téléchargements de liens pris en charge par Android DownloadManager, avec limites selon le type de contenu et les permissions de stockage.
- Navigation précédente/suivante, accueil et actualisation.
- Safe Browsing activé et accès aux fichiers locaux désactivé dans WebView.

## Limites connues

- La recherche multi-sites est proposée par groupes de domaines via l'opérateur `site:` du moteur choisi ; elle ne garantit que les pages indexées par ce moteur.
- Le filtrage publicitaire reste fondé sur une liste locale de domaines et ne remplace pas un bloqueur de contenu complet.
- Les flux vidéo HLS, les contenus protégés par DRM et certains sites qui bloquent WebView ne sont pas garantis.
- Les raccourcis d'écran d'accueil ne sont pas prioritaires et ont été retirés de l'interface.
- Le comportement doit encore être vérifié sur un appareil Android réel, notamment sur Honor.

## Compilation

Le workflow GitHub Actions construit l'APK Debug à chaque push sur `main`. L'artefact est publié sous le nom `FARID-BROWSER-debug`.

Une compilation réussie confirme que le code compile ; elle ne remplace pas les essais fonctionnels sur téléphone.


## Lightweight ad blocking

The browser blocks requests to a curated local list of advertising hosts and refuses WebView popup windows. This is basic host-based filtering, not a full browser-grade content blocker; first-party ads, redirects, trackers, and site-specific scripts may remain, and occasional site resources may be affected.


## Pinned home-screen shortcuts

On Android 8.0 and later, the browser can request that the current HTTP(S) page be pinned to the launcher from the **Raccourci** button. The launcher must support pinned shortcuts and the user must approve the request. This does not guarantee support on every launcher. Older Android versions are not supported by this feature.

Multi-site search is available in groups of eight saved domains using the selected search engine's `site:` operator. This avoids an excessively long single query, but only returns pages indexed by that search engine; it does not query each site's internal search endpoint.
