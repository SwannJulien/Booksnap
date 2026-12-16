# US-02 — Revue

[← Spec](US-02-comptes-demo-connexion-spec.md) · [← Plan](US-02-comptes-demo-connexion-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 1 — 2026-12-16 |
| **Diff revu** | arbre de travail contre `6bf3258` (non commité, fichiers non suivis compris) |
| **Empreinte** | `8d48450573b49f294700f452617e0a057273d8c3` |
| **Fichiers hors de la story** | aucun — chaque fichier modifié ou ajouté relève d'une étape du plan (1 à 8) ou de la carte des tests ; `NOTES.md` et le statut de la spec (`draft` → `approved`) viennent des étapes spec/plan/build |
| **Verdict** | prêt pour la vérification — 0 bloquant |

> La revue écrit les constats ; build remplit **Statut** quand il y répond, et
> le tour suivant les vérifie. Build ne modifie rien d'autre dans ce document.

---

## Critères décochés

Aucun. Chaque critère coché tient :

- **GET sous `/api/v1/`, sans session, ligne dans `SecurityConfig`, vérifiée par `ApiAuthorizationMatrixTest`** — `SecurityConfig.java:146` (`HttpMethod.GET, "/api/v1/demo-mode"`, groupe « No session required », avant `anyRequest()`) ; `ApiAuthorizationMatrixTest.leavesTheSignInPathOpen` étendu, vert.
- **Fichier `.bru`** — `server/API/DemoModeController/folder.bru` (`seq: 13`, unique) et `get-demo-mode.bru`, sur le modèle de `AuthController/me.bru`.
- **`booksnap.demo.enabled` à `false` par défaut, lisible de l'environnement ; comptes configurables** — `application.properties` : `${BOOKSNAP_DEMO_ENABLED:false}` et `booksnap.demo.accounts[0..1].role|email|password` ; `DemoModeControllerTest.demoModeIsDisabledByDefault` (contexte par défaut) et `DemoModeEnabledControllerTest` (défauts du jeu de démo) verts.
- **Pas de jeton CSRF, pas de session** — `DemoModeControllerTest.opensNoSessionAndNeedsNoCsrfToken` : requête sans `csrf()`, 200, pas de cookie `JSESSIONID`, `getSession(false)` nul ; vert.
- **Le front lit le mode à l'ouverture ; échec → pas d'encadré** — `login-view.js` `connectedCallback` → `_loadDemoAccounts` (échec → `[]`) ; test e2e « the sign-in screen shows no demo account when the demo mode cannot be read » (requête interrompue par `page.route`), vert.
- **E2E contre un backend en mode démo sans changer les autres specs** — `demo-sign-in.spec.js` tourne sur `:5181`/`:8181` (mode démo, `booksnap_e2e_demo`) ; `dashboard.spec.js`, lancé dans le même run sur `:5180`, passe entier (43/43).
- **Critères permanents** — 7 scénarios, 7 tests `feat-12: …` (5 e2e, 2 back) ; suite back verte ; lint sans erreur ; aucune migration ; les deux backends du harnais démarrent avec `ddl-auto=validate` ; commentaires en anglais, limités à ce que le code ne dit pas.

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 0 erreur, 9 avertissements `no-console` préexistants ; Prettier : tout formaté |
| back (unitaire + intégration) | `./mvnw -q test` depuis `server/` | 379 / 379, 0 échec, 0 erreur, 0 ignoré |
| end-to-end | `npm run test:e2e -- test/e2e/demo-sign-in.spec.js test/e2e/dashboard.spec.js` dans `web/` | 49 / 49 (6 de `demo-sign-in`, 43 de `dashboard`, ajouté pour le critère 6 comme le prévoit l'étape 9 du plan) |

---

## Constats

### Bloquants

Aucun.

### À corriger

| # | Où | Constat | Jugé contre | Statut |
|---|---|---|---|---|
| S1 | `web/test/e2e/demo-sign-in.spec.js:18-34` | Le test du premier scénario n'affirme pas deux morceaux de son `Then`. (a) **« sous le formulaire »** : seule la visibilité de la région est vérifiée ; l'encadré rendu au-dessus du formulaire laisserait le test vert. (b) **la ligne « Administrator » / « Librarian »** : `filter({ hasText })` est satisfait par le libellé du bouton (les filtres de texte de Playwright traversent le shadow DOM, cf. le commentaire de `button-bks.js:52-53`) et, pour « Librarian », par l'email `librarian@example.com` (correspondance insensible à la casse) ; supprimer le `<span class="demo-role">` laisserait le test vert. Non classé bloquant : le code rend bien les deux (`login-view.js:135`, `:153`), et le libellé du bouton porte le même mot — mais un `Then` non vérifié reste un trou. Renforcer : comparer les positions verticales du formulaire et de la région, et viser le libellé par un texte exact. | scénario « en mode démo, l'écran de connexion présente les deux comptes de démo » | fixed |

### Notes

- **N1** — Le README de la feature dit « Les tests de bout en bout gardent `seed.sql` et leurs comptes » ; les specs du mode démo tournent désormais sur le jeu de démo (`booksnap_e2e_demo`). Écart voulu et annoncé par le plan (choix de conception 1, étape 8 : « ne pas toucher le README »), mais le document ne décrit plus tout le harnais.
- **N2** — La vérification de bout en bout démarre le backend démo sur `:8080`, que tient l'instance de l'IDE (pid 8655 au moment de la revue). Pour la faire telle qu'écrite, relancer l'instance de l'IDE avec `--booksnap.demo.enabled=true` ; sinon, un backend sur un autre port doit être lancé avec `--booksnap.cors.allowed-origins=` (voir l'entrée « CORS » de `NOTES.md`).
- **N3** — Cinq specs existantes cliquent « Sign in » en ligne sans `exact` (`change-role.spec.js:107`, `create-account.spec.js:137`, `deactivate-account.spec.js:148`, `delete-account.spec.js:182`, `edit-account.spec.js:94`). Sans effet sur `:5180` ; un piège pour qui copie ces aides sur `:5181` (US-03). Consigné dans `NOTES.md`.
- **N4** — Aucun écart au plan relevé : les étapes 1 à 9 sont faites telles qu'écrites, y compris les deux tests de critères de l'étape 7 et la documentation de l'étape 8.

### Problèmes de spec

Aucun.

---

## Tour précédent

Premier tour.
