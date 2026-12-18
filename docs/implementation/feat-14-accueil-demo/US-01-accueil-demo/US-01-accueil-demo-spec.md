# US-01 — En mode démo, l'écran de connexion accueille le visiteur

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Accueil du mode démo |
| **Status** | approved — 2026-12-18 |
| **Kind** | feature |
| **Depends on** | — |
| **Blocks** | — |
| **Scope** | front |
| **Breaks existing behavior?** | Oui — en mode démo, le formulaire email / mot de passe disparaît de l'écran de connexion. Hors mode démo, rien ne change. |

---

## Story

**As a** visiteur de la démo publique, qui ne connaît pas Booksnap
**I want** que le premier écran me dise ce qu'est la démo, ce que je peux y faire, et me fasse choisir un compte
**so that** j'entre dans l'application en sachant quoi essayer, sans tomber sur un formulaire de connexion que je ne peux pas remplir

## Context

L'écran de connexion (`web/src/views/login-view/login-view.js`) affiche, en mode démo,
deux cartes : la carte démo, puis la carte « Sign in » avec le formulaire, toujours
rendue.

```js
// web/src/views/login-view/login-view.js — render()
<div class="cards">
  ${this._renderDemoAccounts()}
  <section class="card login-card" aria-labelledby="sign-in-title">
    <p class="logo">Booksnap</p>
    <h1 id="sign-in-title" class="card-title">Sign in</h1>
    ...
```

```js
// _renderDemoAccounts()
<h2 id="demo-card-title" class="card-title">You're in demo mode</h2>
<p class="hint">Choose the account to sign in with.</p>
...
<button-bks type="button" label="Sign in as ${label}" ...>
```

Le mode démo est lu à l'ouverture de l'écran (`getDemoMode()`, `GET /api/v1/demo-mode`,
sans session). Tant que la réponse n'est pas arrivée, et si elle échoue, l'écran est celui
hors démo : le formulaire seul.

La notice d'expiration de session (`SESSION_EXPIRED_MESSAGE`, « Your session has expired.
Sign in again to carry on where you left off. ») et les erreurs de connexion
(`error-message-bks`, `role="alert"`) sont rendues **dans la carte « Sign in »**. En mode
démo, la remise à zéro régulière (`deploy/reset-demo.sh`, depuis le crontab de l'instance)
redémarre le backend : un visiteur connecté perd sa session et revient sur cet écran avec
la notice.

Ce que le mode démo verrouille déjà, et que l'accueil annonce : les couvertures
(« Covers cannot be changed in demo mode. », `cover-upload-bks`) et les comptes démo
(« Demo accounts cannot be changed. », `DemoAccountGuard`). Seul l'administrateur voit
« Users » (route `/users`, `adminOnly: true` dans `web/src/booksnap-app.js`).

Tests en place (`web/test/e2e/demo-sign-in.spec.js`) :

| Test | Après cette histoire |
|---|---|
| `feat-12: in demo mode, the sign-in screen shows both demo accounts in a card of its own` | contredit (il exige la carte « Sign in » à gauche de la carte démo) — remplacé par le premier scénario |
| `feat-12: on a narrow screen, the demo accounts card sits above the sign-in card` | contredit — remplacé par le deuxième scénario |
| `feat-12: a demo account's button signs the visitor in to that account` | inchangé, doit continuer de passer |
| `feat-12: the demo administrator's button signs in as an administrator` | inchangé |
| `feat-12: a demo account missing from the database gives the usual sign-in error` | inchangé : l'erreur doit s'afficher sur l'écran d'accueil |
| `the sign-in screen shows no demo account when the demo mode cannot be read` | inchangé : le formulaire reste le repli |
| `feat-12: outside demo mode, the sign-in screen shows no account` | inchangé |

Prototype validé : variante C de https://claude.ai/artifact/RFEBwMgfWfueDbNsYEbFfQ
(texte d'accueil à gauche, choix du compte à droite ; empilés sur écran étroit).

---

## Decisions and non-goals

- **En mode démo, pas de formulaire email / mot de passe** — le visiteur n'a pas d'autre
  compte que les comptes démo ; un compte qu'il crée (comme administrateur) n'est pas
  joignable depuis cet écran. Rejeté : garder le formulaire sous l'accueil.
- **Variante C (page scindée) plutôt qu'une carte** — cet écran est la vitrine du projet ;
  il n'existe qu'en mode démo, la cohérence avec les cartes du reste de l'application y
  compte peu. Rejetées : A (une carte et une liste) et B (une carte, deux encadrés de rôle).
- **Pas de chiffres dans le texte** (nombre de livres, d'élèves) — ils seraient faux dès
  que le jeu de données démo change, sans qu'aucun test ne le voie. Les lire au serveur
  sortirait du périmètre (backend).
- **« reset regularly », pas « every hour »** — la fréquence est réglée dans le crontab de
  l'instance, hors de l'application.
- **Les boutons gardent leur nom accessible « Sign in as Administrator » / « Sign in as
  Librarian »**, même si le texte visible est « Sign in → » : c'est ce qu'un lecteur
  d'écran annonce, et ce que les tests existants cliquent.
- **Assumed, not confirmed** : tant que la réponse de `GET /api/v1/demo-mode` n'est pas
  arrivée, l'écran n'affiche pas encore le formulaire — sinon, en mode démo, le formulaire
  apparaîtrait puis disparaîtrait. Si la réponse échoue, le formulaire s'affiche (repli
  actuel, inchangé).

- **2026-12-18, après le test manuel** : plus de « Welcome » dans le titre, et aucun tiret
  cadratin dans les textes de l'écran, à la demande de l'utilisateur.

**Out of scope for this story** : l'écran de connexion hors mode démo ; un lien « connexion
classique » en mode démo ; tout texte de l'application après la connexion.

---

## Scenarios

### Scenario: in demo mode, the sign-in screen welcomes the visitor and offers only the demo accounts

```gherkin
Given l'instance tourne en mode démo
When un visiteur ouvre /login sur un écran large (1280 × 800)
Then il voit le titre « You're in demo mode »
And le texte « A school library, ready to use: a catalog already on the shelves, students already borrowing, some of them late. Add a book, lend it, take it back, place a hold. The demo does almost everything Booksnap does. »
And les pastilles « Preschool & Primary libraries », « A year of loans », « Overdue loans to chase », « Holds waiting »
And la ligne « The demo is reset regularly. Book covers and the demo accounts cannot be changed. »
And, sous le titre « Sign in as », le choix « Administrator » décrit par « Everything, including students and staff » et le choix « Librarian » décrit par « Catalog, loans, returns and holds »
And chaque choix est un bouton nommé « Sign in as Administrator » / « Sign in as Librarian », qui affiche « Sign in → »
And le choix du compte est à droite du texte d'accueil
And aucun champ email ni mot de passe, ni bouton « Sign in », n'est affiché
And ni les emails ni les mots de passe des comptes démo ne sont affichés
```

### Scenario: on a narrow screen, the demo welcome sits above the account choice

```gherkin
Given l'instance tourne en mode démo
When un visiteur ouvre /login sur un écran étroit (375 × 800)
Then le titre « You're in demo mode » est visible sans défiler
And le choix du compte (« Sign in as ») est entièrement sous le texte d'accueil
And la page ne défile pas horizontalement
```

### Scenario: in demo mode, an expired session is announced on the welcome screen

```gherkin
Given l'instance tourne en mode démo
And un visiteur connecté avec le compte démo Librarian, dont la session a expiré
When il agit dans l'application et se retrouve sur /login
Then l'écran d'accueil démo affiche « Your session has expired. Sign in again to carry on where you left off. »
And les deux boutons « Sign in as … » sont proposés
```

### Scenario: outside demo mode, the sign-in screen shows the form and no demo welcome

```gherkin
Given l'instance ne tourne pas en mode démo
When un visiteur ouvre /login, et la réponse du mode démo est arrivée
Then il voit le formulaire « Sign in » avec les champs Email et Password
And le titre « You're in demo mode » n'est pas affiché
And aucun bouton « Sign in as … » n'est affiché
```

---

## Acceptance criteria

- [x] Les tests des scénarios vivent dans `web/test/e2e/demo-sign-in.spec.js`
- [x] Les deux tests feat-12 que cette histoire contredit (carte « Sign in » à côté de la
      carte démo, ordre des cartes sur écran étroit) sont retirés ; les autres tests du
      fichier passent sans modification
- [x] Les specs e2e qui se connectent sur l'instance démo par « Sign in as … »
      (`demo-account-protection.spec.js`, `covers.spec.js`) passent
- [x] Le texte d'accueil et ses styles vivent dans `login-view` et son
      `login-view-styles.js` ; aucun appel API nouveau
- [x] Every scenario has an automated test named `feat-14: <scenario title>`
- [x] The whole test suite passes (`./mvnw -q test` from `server/`)
- [x] If the test map names end-to-end tests: their files pass
      (`npm run test:e2e -- <files>` in `web/`) — the whole end-to-end suite
      runs at `/pr`
- [x] If `web/` changed: `npm run lint` in `web/` reports no new error
- [x] Comments in code are in English and kept to what the code cannot say
      (`.claude/CLAUDE.md`, "Comments are the exception")

---

## End-to-end verification

**Setup** : `docker compose up -d db` ; `server/scripts/reset-dev-db.sh --yes` ; backend
en mode démo depuis `server/` : `./mvnw spring-boot:run -Dspring-boot.run.arguments=--booksnap.demo.enabled=true` ;
`npm run dev` dans `web/`.

1. Ouvrir http://localhost:5000/login sur un écran large → l'accueil à gauche, « Sign in as »
   et les deux choix à droite ; aucun formulaire. Juger : est-ce vendeur, le texte se lit-il
   bien ?
2. Réduire la fenêtre à une largeur de téléphone → l'accueil, puis le choix du compte
   dessous ; rien ne déborde.
3. Cliquer « Librarian » → « Library overview », nommé Demo Librarian.
4. Se déconnecter, revenir sur /login, cliquer « Administrator » → « Library overview » avec
   le lien « Users ».
5. Redémarrer le backend (Ctrl+C, relancer), puis cliquer un lien de l'application → retour
   sur l'accueil démo avec « Your session has expired. Sign in again to carry on where you
   left off. »
6. Arrêter le backend, le relancer sans `--booksnap.demo.enabled=true`, recharger /login →
   le formulaire « Sign in » habituel, sans accueil démo.

**Cleanup** : arrêter le backend et Vite.

---

## Watch out for

- **Ne pas cacher le formulaire en CSS seulement** — les tests vérifient qu'aucun champ
  email n'est affiché, et un formulaire masqué resterait joignable au clavier et au lecteur
  d'écran.
- **Ne pas retirer la notice et l'erreur avec la carte « Sign in »** — elles y vivent
  aujourd'hui ; en mode démo, elles doivent s'afficher sur l'écran d'accueil
  (`feat-12: a demo account missing from the database gives the usual sign-in error` le vérifie).
- **Le texte visible « Sign in → » ne doit pas devenir le nom du bouton** — deux boutons
  du même nom, et les tests existants ne les trouvent plus.
- **`sharedStyles` en dernier** dans `static styles` empêche de surcharger `input`/`select`
  avec une règle simple (`.claude/CLAUDE.md`, frontend) ; `login-view` le met en premier :
  garder cet ordre.
- **Ne pas écrire les chiffres du jeu de données dans le texte** — voir Decisions.
