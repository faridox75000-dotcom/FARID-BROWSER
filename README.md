# FARID BROWSER

Première base native Android du navigateur personnel FARID BROWSER.

## État actuel

Cette première version contient :
- une application Android native écrite en Kotlin ;
- un affichage web basé sur Android WebView ;
- une barre pour saisir une adresse ou effectuer une recherche Google ;
- les commandes Précédent, Suivant, Accueil et Actualiser ;
- une configuration WebView avec navigation HTTPS privilégiée, accès aux fichiers locaux désactivé et protection Safe Browsing activée ;
- une compilation APK Debug automatisée avec GitHub Actions.

## Compilation

Le workflow GitHub Actions se lance à chaque modification de la branche `main`, ou manuellement depuis l'onglet Actions.

Le fichier APK Debug est publié comme artefact sous le nom `FARID-BROWSER-debug`.

## À développer ensuite

Les favoris persistants, les onglets multiples, les moteurs de recherche configurables, la liste des sites personnels, le blocage des publicités et la gestion des téléchargements ne sont pas encore implémentés.

Cette version initiale est une fondation technique et non un navigateur complet.
