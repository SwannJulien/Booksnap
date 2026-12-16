# US-02 — Se connecter à la démo sans rien taper

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | approved 16/12/2026 |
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

- **Une carte à part, titrée « You're in demo mode », à côté de la carte de
  connexion** : à sa droite sur un écran large ; en haut de l'écran, au-dessus
  d'elle et séparée d'elle, sur un écran étroit (sous 56.25rem, le seuil mobile
  de l'application). Elle dit « Choose the account to sign in with. » et donne,
  pour chaque compte, son rôle et un bouton « Sign in as … » ; ni l'email ni le
  mot de passe n'y sont affichés. Le recruteur n'a rien à taper. Rejeté : les
  identifiants seuls (à recopier) ; les identifiants affichés à côté des boutons
  (choix de l'utilisateur à la vérification de bout en bout : les boutons
  suffisent) ; un encadré sous le formulaire, dans la même carte (voir
  l'amendement du 16/12/2026).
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

- **Amendement du 16/12/2026, après la vérification de bout en bout** : les
  comptes de démo passent de l'encadré « Demo accounts » sous le formulaire à une
  seconde carte, « You're in demo mode », à droite de la carte de connexion sur
  desktop et au-dessus d'elle sur mobile ; elle ne montre plus que les boutons,
  sans email ni mot de passe. Dans les mots de l'utilisateur : « Je l'imagine à
  droite du login que l'on a déjà, dans un autre encadré, une autre carte, dans
  lequel il y aurait un titre qui dirait vous êtes en mode démo et choisissez
  avec quel compte vous voulez vous connecter. Et dessous on aurait le librarian
  ou admin. En version mobile, cette carte apparaîtrait au-dessus […] tout en
  haut, et séparée de la deuxième carte […] Qu'il y ait une séparation visuelle
  […] que ça soit comme deux cartes. » Les boutons seuls, sans identifiants :
  sa réponse à la question posée après cette demande. L'API donne toujours les
  mots de passe : le bouton se connecte avec eux.

**Hors de cette story** : la protection des comptes de démo (US-03) ; un texte
qui présente la démo ou annonce la prochaine remise à zéro (J1).

---

## Scénarios

### Scénario : en mode démo, l'écran de connexion présente les deux comptes de démo dans une carte à part

```gherkin
Given le mode démo est activé
When un visiteur sans session ouvre l'écran de connexion sur un écran large
Then une carte titrée « You're in demo mode », distincte de la carte de connexion, est affichée à sa droite
And elle dit « Choose the account to sign in with. »
And elle contient une ligne « Administrator » avec un bouton « Sign in as Administrator »
And une ligne « Librarian » avec un bouton « Sign in as Librarian »
And ni les emails ni les mots de passe des comptes de démo n'y sont affichés
```

### Scénario : sur un écran étroit, la carte des comptes de démo est au-dessus de la carte de connexion

```gherkin
Given le mode démo est activé
When un visiteur sans session ouvre l'écran de connexion sur un écran étroit
Then la carte « You're in demo mode » est affichée en haut, au-dessus de la carte de connexion et séparée d'elle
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
Then aucune carte « You're in demo mode » n'est affichée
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

- [x] La lecture du mode démo est un `GET` sous `/api/v1/`, accessible sans session ; sa ligne est ajoutée à la matrice de `SecurityConfig` et vérifiée par `ApiAuthorizationMatrixTest`
- [x] Elle a un fichier `.bru` dans `server/API/<Controller>/`
- [x] `booksnap.demo.enabled` est déclarée dans `application.properties`, avec la valeur `false` par défaut et lisible depuis l'environnement ; les emails, mots de passe et rôles des comptes de démo y sont configurables, avec pour défaut ceux du jeu de démo
- [x] La lecture du mode démo ne demande pas de jeton CSRF (c'est un `GET`) et n'ouvre pas de session
- [x] Le front lit le mode démo à l'ouverture de l'écran de connexion ; si la lecture échoue, l'écran s'affiche sans l'encadré, comme hors mode démo
- [x] Les tests de bout en bout de cette story tournent contre un backend en mode démo sans changer le comportement que voient les autres specs du harnais
- [x] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend démarré depuis `server/` avec
`./mvnw spring-boot:run -Dspring-boot.run.arguments=--booksnap.demo.enabled=true` ;
`npm run dev` dans `web/`.

1. Ouvrir `http://localhost:5000` dans une fenêtre privée → l'écran de connexion
   affiche, à droite de la carte « Sign in », une seconde carte « You're in demo
   mode » avec « Choose the account to sign in with. » et un bouton par compte,
   « Sign in as Administrator » et « Sign in as Librarian », sans email ni mot de
   passe.
2. Rétrécir la fenêtre sous 900 px de large (ou le mode mobile des outils de
   développement) → la carte « You're in demo mode » passe en haut, au-dessus de
   la carte « Sign in », séparée d'elle.
3. Cliquer sur « Sign in as Librarian » → le tableau de bord s'ouvre, au nom de
   « Demo Librarian » ; pas d'entrée « Users ».
4. Se déconnecter, puis cliquer sur « Sign in as Administrator » → le tableau de
   bord s'ouvre, l'entrée « Users » est là.
5. Se déconnecter, puis saisir à la main `admin@example.com` / `booksnap-admin`
   dans le formulaire → la connexion fonctionne aussi.
6. Arrêter le backend, le relancer sans argument (`./mvnw spring-boot:run`),
   recharger l'écran de connexion → plus de carte « You're in demo mode ».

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
