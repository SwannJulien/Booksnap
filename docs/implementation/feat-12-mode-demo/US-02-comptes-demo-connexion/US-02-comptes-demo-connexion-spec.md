# US-02 — Se connecter à la démo sans rien taper

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | draft |
| **Nature** | feature |
| **Dépend de** | [US-01](../US-01-jeu-de-donnees-vivant/US-01-jeu-de-donnees-vivant-spec.md) (le jeu crée les comptes de démo) |
| **Bloque** | [US-03](../US-03-comptes-demo-proteges/US-03-comptes-demo-proteges-spec.md), [US-04](../US-04-couverture-fichier-demo/US-04-couverture-fichier-demo-spec.md) (le mode démo) |
| **Portée** | back + front |
| **Casse l'existant ?** | Non. Sans `booksnap.demo.enabled=true`, l'écran de connexion et l'API ne changent pas. |

---

## Story

**En tant que** visiteur de la démo, un recruteur qui ne connaît pas BookSnap
**je veux** voir sur l'écran de connexion les comptes avec lesquels essayer
l'application, et m'y connecter d'un clic
**afin de** ne pas rester bloqué devant un formulaire de connexion dont je n'ai
pas les identifiants.

---

## Contexte

### L'écran de connexion

```js
// web/src/views/login-view/login-view.js:57
    return html`
      <section class="card login-card">
        <p class="logo">Booksnap</p>
        <h1 class="card-title">Sign in</h1>
        <p class="hint">Use the email address the library knows you by.</p>

        ${this._renderNotice()}

        <form class="login-form" @submit=${this._handleSubmit} ...>
          <label for="email">Email</label>
          ...
          <button-bks type="submit" label="${this.isSubmitting ? 'Signing in…' : 'Sign in'}" ...>
        </form>

        ${this._renderError()}
      </section>
    `;
```

Ses messages d'erreur (`login-view.js:25-29`) : « Email or password is
incorrect. », « Booksnap cannot be reached. Check your connection, then try
again. », « Something went wrong while signing in. Please try again. ».

### Ce que l'API ouvre sans session

```java
// server/src/main/java/net/booksnap/config/SecurityConfig.java
.requestMatchers("/api/v1/auth/csrf", "/api/v1/auth/login", "/api/v1/auth/logout").permitAll()
.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
...
.anyRequest().authenticated();
```

Rien ne dit aujourd'hui au front, avant la connexion, dans quel mode tourne
l'instance. `ApiAuthorizationMatrixTest` vérifie chaque ligne de cette matrice
contre la vraie chaîne de filtres.

### Les comptes de démo

Créés par le jeu de démo (US-01) : `admin@example.com` / `booksnap-admin`
(administrateur, « Demo Administrator ») et `librarian@example.com` /
`booksnap-librarian` (bibliothécaire, « Demo Librarian »). Voir les
[décisions de la feature](../README.md#décisions-qui-valent-pour-toute-la-feature).

---

## Décisions et non-objectifs

- **Un encadré « Demo accounts » sous le formulaire, avec les identifiants et un
  bouton par compte** — le recruteur n'a rien à taper, et qui veut noter les
  identifiants les voit. Rejeté : les identifiants seuls (à recopier), les
  boutons seuls (identifiants cachés).
- **Le bouton connecte directement**, par la même connexion que le formulaire :
  mêmes erreurs, même page d'arrivée.
- **Le mode démo est `booksnap.demo.enabled`, désactivé par défaut** ; les
  comptes affichés et leurs mots de passe viennent de la configuration du mode
  démo, pas d'une lecture de la base. Un compte créé par un visiteur n'est donc
  jamais affiché ni traité comme un compte de démo.
- **Hors mode démo, l'API ne révèle aucun identifiant** : elle dit seulement que
  le mode est désactivé.
- **L'encadré écrit « Administrator » en toutes lettres**, alors que la liste
  Users et ses options disent « Admin » (`web/src/features/user/account-options.js`) :
  c'est le premier écran d'un inconnu, le mot entier s'y lit mieux.

**Hors de cette story** : la protection des comptes de démo (US-03) ; un texte
qui présente la démo ou annonce la prochaine remise à zéro (J1).

---

## Scénarios

### Scénario : en mode démo, l'écran de connexion présente les deux comptes de démo

```gherkin
Given le mode démo est activé
When un visiteur sans session ouvre l'écran de connexion
Then sous le formulaire, un encadré titré « Demo accounts » est affiché
And il contient une ligne « Administrator » avec « admin@example.com », « booksnap-admin » et un bouton « Sign in as Administrator »
And une ligne « Librarian » avec « librarian@example.com », « booksnap-librarian » et un bouton « Sign in as Librarian »
```

### Scénario : le bouton d'un compte de démo connecte le visiteur à ce compte

```gherkin
Given le mode démo est activé
And le visiteur est sur l'écran de connexion, sans session
When il clique sur « Sign in as Librarian »
Then il arrive sur le tableau de bord
And l'application le présente comme « Demo Librarian », bibliothécaire
```

### Scénario : le bouton de l'administrateur de démo connecte en administrateur

```gherkin
Given le mode démo est activé
When le visiteur clique sur « Sign in as Administrator »
Then il arrive sur le tableau de bord
And l'entrée « Users », réservée aux administrateurs, est dans la navigation
```

### Scénario : un compte de démo absent de la base donne l'erreur de connexion habituelle

```gherkin
Given le mode démo est activé
And la base ne contient pas le compte librarian@example.com
When le visiteur clique sur « Sign in as Librarian »
Then l'écran de connexion affiche « Email or password is incorrect. »
And le visiteur reste sur l'écran de connexion
```

### Scénario : hors mode démo, l'écran de connexion n'affiche aucun compte

```gherkin
Given le mode démo n'est pas activé
When un visiteur sans session ouvre l'écran de connexion
Then aucun encadré « Demo accounts » n'est affiché
And ni « admin@example.com » ni « booksnap-admin » n'apparaissent
```

### Scénario : sans configuration, le mode démo est désactivé

```gherkin
Given le backend démarre sans valeur pour booksnap.demo.enabled
When un visiteur sans session demande à l'API si le mode démo est actif
Then l'API répond 200 que le mode démo est désactivé
And la réponse ne contient aucun email ni mot de passe
```

### Scénario : en mode démo, l'API donne les comptes de démo sans session

```gherkin
Given le mode démo est activé
When un visiteur sans session demande à l'API si le mode démo est actif
Then l'API répond 200 que le mode démo est activé
And la réponse donne, pour chaque compte de démo, son rôle, son email et son mot de passe
```

---

## Critères d'acceptation

- [ ] La lecture du mode démo est un `GET` sous `/api/v1/`, accessible sans session ; sa ligne est ajoutée à la matrice de `SecurityConfig` et vérifiée par `ApiAuthorizationMatrixTest`
- [ ] Elle a un fichier `.bru` dans `server/API/<Controller>/`
- [ ] `booksnap.demo.enabled` est déclarée dans `application.properties`, avec la valeur `false` par défaut et lisible depuis l'environnement ; les emails, mots de passe et rôles des comptes de démo y sont configurables, avec pour défaut ceux du jeu de démo
- [ ] La lecture du mode démo ne demande pas de jeton CSRF (c'est un `GET`) et n'ouvre pas de session
- [ ] Le front lit le mode démo à l'ouverture de l'écran de connexion ; si la lecture échoue, l'écran s'affiche sans l'encadré, comme hors mode démo
- [ ] Les tests de bout en bout de cette story tournent contre un backend en mode démo sans changer le comportement que voient les autres specs du harnais
- [ ] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend démarré depuis `server/` avec
`./mvnw spring-boot:run -Dspring-boot.run.arguments=--booksnap.demo.enabled=true` ;
`npm run dev` dans `web/`.

1. Ouvrir `http://localhost:5000` dans une fenêtre privée → l'écran de connexion
   affiche l'encadré « Demo accounts » avec les deux comptes, leurs emails et
   mots de passe.
2. Cliquer sur « Sign in as Librarian » → le tableau de bord s'ouvre, au nom de
   « Demo Librarian » ; pas d'entrée « Users ».
3. Se déconnecter, puis cliquer sur « Sign in as Administrator » → le tableau de
   bord s'ouvre, l'entrée « Users » est là.
4. Se déconnecter, puis saisir à la main `admin@example.com` / `booksnap-admin`
   dans le formulaire → la connexion fonctionne aussi.
5. Arrêter le backend, le relancer sans argument (`./mvnw spring-boot:run`),
   recharger l'écran de connexion → plus d'encadré.

**Nettoyage** : arrêter le backend lancé pour la vérification.

---

## Points de vigilance

- **Ne pas lire les comptes de démo dans la base** — un compte que le visiteur
  crée en administrateur serait alors affiché, ou protégé (US-03), selon la
  façon de les reconnaître. La configuration du mode démo les désigne.
- **Ne pas ouvrir la lecture par une règle plus large que l'endpoint** — la
  matrice de `SecurityConfig` nomme chaque méthode et chaque chemin pour qu'une
  ligne n'en masque pas une autre ; `anyRequest().authenticated()` doit rester la
  dernière.
- **L'écran de connexion lit `/auth/me` au démarrage** et un 401 y est attendu
  (`web/src/api/http.js`, `SELF_REPORTING_PATHS`) ; la lecture du mode démo, sans
  session, ne doit pas déclencher l'annonce « session expirée ».
- **Le harnais de bout en bout lance un seul backend, sans mode démo**, et
  d'autres specs se connectent avec les comptes de `e2e-accounts.sql` sur la base
  partagée `booksnap_e2e`. Activer le mode démo pour tous ne doit rien changer
  pour elles, et les comptes de démo n'existent pas dans `seed.sql`.
