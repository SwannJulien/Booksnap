# US-01 — Implementation plan

[← Spec](US-01-accueil-demo-spec.md) · [← Feature](../README.md)

> Disposable. The spec is the durable document; this plan is a route through the
> code as it stood on 2026-12-18 and may be deleted once the story ships.

## State of play

Tout se passe dans `web/src/views/login-view/` (`login-view.js`, `login-view-styles.js`).
La vue lit le mode démo dans `connectedCallback` → `_loadDemoAccounts()` et ne garde que
`_demoAccounts` (`[]` hors démo, en cours de lecture ou en cas d'échec) : elle ne distingue
pas « pas encore répondu » de « pas en démo ». `render()` rend toujours la carte « Sign in »,
et la carte démo en plus quand `_demoAccounts` n'est pas vide. La notice d'expiration
(`_renderNotice()`) et l'erreur (`_renderError()`) sont rendues dans la carte « Sign in ».
`_signIn(email, password)` sert déjà aux boutons démo : rien à changer côté connexion.

Le shell (`booksnap-app.js`) masque la navigation sur `/login` (`hide-navigation`) : la
vue occupe toute la largeur de `<main>`, qui garde `padding-top: 20px`.

---

## Design choices

None.

---

## Test map

Toutes les lignes sont end-to-end, dans le fichier existant `web/test/e2e/demo-sign-in.spec.js`.
Les trois premières dans son `test.describe('demo mode', …)`, qui tourne déjà sur l'instance
démo (`test.use({ baseURL: \`http://127.0.0.1:${DEMO_FRONTEND_PORT}\` })`, base
`booksnap_e2e_demo` chargée avec le jeu de données démo) ; la quatrième hors de ce bloc,
sur l'instance normale, comme le test `feat-12: outside demo mode, the sign-in screen shows no account`.

L'écran d'accueil démo est une région (`<section>`) nommée par son titre `<h1>`
« Welcome — you're in demo mode » : `page.getByRole('region', { name: "Welcome — you're in demo mode", exact: true })`.
Le choix du compte est une région nommée par son titre « Sign in as » :
`page.getByRole('region', { name: 'Sign in as', exact: true })`. Les deux boutons sont
`getByRole('button', { name: 'Sign in as Administrator' })` / `'Sign in as Librarian'`.

| Scenario | Level | Test file | Drives | Setup |
|---|---|---|---|---|
| in demo mode, the sign-in screen welcomes the visitor and offers only the demo accounts | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | `page.goto('/login')`, viewport 1280 × 800 ; la région d'accueil, la région « Sign in as », les deux boutons, `#email`, `#password`, `getByRole('button', { name: 'Sign in', exact: true })` ; positions comparées par `boundingBox()` | instance démo ; aucune |
| on a narrow screen, the demo welcome sits above the account choice | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | `page.goto('/login')`, viewport 375 × 800 ; le titre de la région d'accueil (`toBeInViewport()`), le texte d'accueil et la région « Sign in as » (`boundingBox()`), `document.documentElement.scrollWidth` vs `clientWidth` | instance démo ; aucune |
| in demo mode, an expired session is announced on the welcome screen | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | se connecter par `getByRole('button', { name: 'Sign in as Librarian' })`, attendre `/`, puis `page.context().clearCookies()` et cliquer un lien de la navigation (p. ex. `getByRole('link', { name: 'Catalog', exact: true })`) ; l'application revient sur `/login` | instance démo ; même schéma que `expectSessionClosed` dans `deactivate-account.spec.js` |
| outside demo mode, the sign-in screen shows the form and no demo welcome | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | `page.goto('/login')` en attendant la réponse de `/api/v1/demo-mode` (`page.waitForResponse`, comme le test feat-12 voisin) ; `#email`, `#password`, la région « Sign in », la région d'accueil, les boutons `/^Sign in as /` | instance normale (hors du `describe('demo mode')`) ; aucune |

### Existing tests this story changes

| Test | Asserts today | Superseded by |
|---|---|---|
| `web/test/e2e/demo-sign-in.spec.js` — `feat-12: in demo mode, the sign-in screen shows both demo accounts in a card of its own` | la carte « Sign in » et la carte « You're in demo mode » sont toutes deux visibles, la carte démo à droite | in demo mode, the sign-in screen welcomes the visitor and offers only the demo accounts — **retirer** |
| `web/test/e2e/demo-sign-in.spec.js` — `feat-12: on a narrow screen, the demo accounts card sits above the sign-in card` | sur écran étroit, la carte démo est au-dessus de la carte « Sign in » | on a narrow screen, the demo welcome sits above the account choice — **retirer** |

Les autres tests du fichier restent tels quels. Le helper `demoCard` (région « You're in
demo mode ») n'est plus utilisé que par des assertions `toHaveCount(0)` : le laisser, ou le
retirer s'il ne sert plus — sans toucher aux assertions des autres tests.

### Not automated

None. Le jugement « est-ce vendeur » relève de la vérification manuelle du spec.

---

## Steps

### 1. Distinguer « mode démo pas encore connu » de « pas en démo »

`web/src/views/login-view/login-view.js` : remplacer l'état `_demoAccounts` seul par un
état à trois valeurs, comme `cover-upload-bks` le fait déjà (`_demoMode: null` tant que le
serveur n'a pas répondu). `_loadDemoAccounts()` pose `false` en cas d'échec ou de
`enabled: false`, et garde les comptes quand `enabled` est vrai.

`render()` : `null` → rien (pas de formulaire qui clignote) ; démo → `_renderDemoWelcome()` ;
sinon → la carte « Sign in » actuelle, sans changement.

Piège : `isSubmitting`, `errorMessage` et `noticeMessage` restent communs aux deux rendus ;
`_clearPassword()` cherche `#password`, absent en démo — il le gère déjà (`if (passwordInput)`).

### 2. Rendre l'accueil démo

Dans `login-view.js`, remplacer `_renderDemoAccounts()` par `_renderDemoWelcome()` : une
grille à deux colonnes, accueil à gauche (`<section aria-labelledby>` avec le `<h1>` « Welcome —
you're in demo mode », le logo « Booksnap », le texte, la liste des pastilles, la ligne sur la
remise à zéro), choix du compte à droite (`<section aria-labelledby>` avec le titre « Sign in
as »). La notice (`_renderNotice()`) au-dessus du choix du compte ; l'erreur (`_renderError()`)
sous les boutons. Textes mot pour mot depuis le spec, en constantes ou dans le template ;
les descriptions de rôle dans une table à côté de `DEMO_ROLE_LABELS`.

Chaque choix est un `<button type="button">` natif, pas `button-bks` (son contenu est un
`label` texte seul) :

```js
<button type="button" aria-label="Sign in as ${label}"
        aria-describedby="demo-role-${account.role}" ?disabled=${this.isSubmitting}
        @click=${() => this._signIn(account.email, account.password)}>
  <strong>${label}</strong>
  <span id="demo-role-${account.role}">${description}</span>
  <span aria-hidden="true">Sign in →</span>
</button>
```

`aria-label` fixe le nom accessible (les tests existants cliquent `Sign in as Librarian`) ;
la description reste annoncée par `aria-describedby`. Le titre de la page reste un seul `<h1>`.

### 3. Styles

`web/src/views/login-view/login-view-styles.js` : garder `sharedStyles` en premier. Retirer les
règles `.cards` et `.demo-card*` devenues inutiles ; ajouter celles de l'accueil d'après le
prototype C : grille `minmax(0, 1.25fr) minmax(0, 1fr)`, panneau de droite sur
`--clr-nav-dark`, pastilles sur `--clr-accent-badge` / `--clr-accent`, boutons de choix sur
`--clr-card-gray` avec bordure `--clr-border` virant à `--clr-accent` au survol et focus
visible. Sous `56.25rem` (le point de rupture existant), une seule colonne, accueil d'abord.
Garder `:host` tel quel pour le formulaire hors démo ; l'accueil démo, plus large, n'a pas
de `max-width` de carte (borné vers `72rem`).

Piège : `:host` a `padding: 2rem 1rem` et `min-height: 80vh` ; sur 375 px, aucune largeur fixe
ni `white-space: nowrap` sur les pastilles, sinon défilement horizontal.

### 4. Vérifier

`npm run lint` et `npm run format` dans `web/` ; les fichiers e2e de la test map.

---

## Acceptance criteria trace

| Spec criterion | Step |
|---|---|
| Tests des scénarios dans `demo-sign-in.spec.js` | test map |
| Deux tests feat-12 retirés, les autres passent | test map ; 1, 2 |
| `demo-account-protection.spec.js`, `covers.spec.js` passent | 2 (nom accessible des boutons) ; 4 |
| Texte et styles dans `login-view`, aucun appel API nouveau | 2, 3 |
| Every scenario has a `feat-14:` test | test map |
| Whole back suite passes | 4 (aucun changement backend ; la suite tourne quand même) |
| E2E files of the test map pass | 4 |
| Lint | 4 |
| Comments in English, minimal | 1–3 |

---

## Where this is likely to break

- **Le test `feat-12: a demo account missing from the database gives the usual sign-in error`**
  si `_renderError()` n'est plus rendu en démo : il cherche `login-view` `getByRole('alert')`.
- **Les specs démo d'autres fichiers** si le nom accessible des boutons change : leur
  `signInAs` clique `Sign in as ${label}`.
- **Le test « demo mode cannot be read »** (`page.route` qui abandonne `/api/v1/demo-mode`) si
  l'état `null` n'est pas basculé à `false` dans le `catch` : l'écran resterait vide.
- **Écran étroit** : défilement horizontal causé par une ligne de pastilles ou le texte « Sign in → ».

---

## Problems found in the spec

None.
