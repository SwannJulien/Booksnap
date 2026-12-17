# US-07 — Les textes d'un compte, d'un mot de passe et d'une recherche ne dépassent pas leur limite

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | approved 17/12/2026 |
| **Nature** | feature |
| **Dépend de** | — |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Oui, à la marge : une maison de plus de 255 caractères, un email de plus de 254, un nouveau mot de passe de plus de 64 caractères et une recherche de plus de 255 caractères, acceptés aujourd'hui, sont refusés. Un mot de passe existant de 65 à 72 octets permet toujours de se connecter. Le refus vaut dans tous les modes. |

---

## Story

**En tant qu'** administrateur, bibliothécaire, ou visiteur de la démo
**je veux** qu'une maison, un email, un mot de passe ou une recherche trop long
soit refusé avec un message qui dit pourquoi
**afin de** ne pas tomber sur une erreur inexpliquée, et que personne ne puisse
envoyer au serveur un texte sans limite — ni depuis un formulaire, ni en
appelant l'API directement.

---

## Contexte

### Ce que l'API accepte aujourd'hui

| Entrée | Où | Stockage | Validation de l'API | Trop long aujourd'hui |
|---|---|---|---|---|
| Maison d'un élève | `CreateUserRequest`, `UpdateUserRequest` (`house`) | `users.house text` | aucune | accepté, sans limite |
| Email, email du parent | mêmes requêtes (`email`, `parentEmail`) | domaine `email` (`citext` + format), sans limite | `@Email` + `EMAIL_DOMAIN_PATTERN` | accepté jusqu'à ~320 caractères |
| Nouveau mot de passe | `ChangePasswordRequest.newPassword` | haché par bcrypt | `PasswordPolicy` : 12 caractères au moins, aucun maximum | **erreur au-delà de 72 octets** |
| Mot de passe actuel | `ChangePasswordRequest.currentPassword` | comparé au hash | aucune | **erreur au-delà de 72 octets** |
| Connexion | `LoginRequest` (`email`, `password`) | comparé au hash | aucune | **erreur au-delà de 72 octets** |
| Recherche `q` | `GET /api/v1/books/search`, `/borrowings`, `/holds`, `/users`, `/users/search`, `/genres/search` | non stockée | aucune | accepté ; seule la taille d'URL du serveur (~8 Ko) borne |
| Filtre `genres` | `GET /api/v1/books/search` | non stocké | aucune | idem |
| Projection `fields` | `GET /api/v1/books/{id}`, `/copies/{id}` | non stockée | aucune | idem |

Le hachage est `BCryptPasswordEncoder` (`SecurityConfig.passwordEncoder`,
Spring Security 6.4.4). Vérifié par un essai direct : `encode` comme `matches`
jettent `IllegalArgumentException: password cannot be more than 72 bytes` dès
73 octets — 37 lettres accentuées (`é`) en font 74. Cette exception n'est pas une
`AuthenticationException` : `GlobalExceptionHandler.handleAuthenticationException`
ne la traite pas.

```java
// server/src/main/java/net/booksnap/domain/auth/service/PasswordPolicy.java
    public static final int MINIMUM_LENGTH = 12;
    ...
        if (password == null || password.length() < MINIMUM_LENGTH) {
            return Optional.of("Password must be at least " + MINIMUM_LENGTH + " characters long");
        }
```

```java
// server/src/main/java/net/booksnap/domain/user/api/dto/CreateUserRequest.java
        @NotBlank(message = REQUIRED) @Size(max = 255, message = NAME_TOO_LONG) String firstName,
        @NotBlank(message = REQUIRED) @Size(max = 255, message = NAME_TOO_LONG) String lastName,
        @NotBlank(message = REQUIRED)
        @Email(message = INVALID_EMAIL)
        @Pattern(regexp = EMAIL_DOMAIN_PATTERN, message = INVALID_EMAIL) String email,
        KeyStage keyStage,
        String house,
```

```java
// server/src/main/java/net/booksnap/exception/GlobalExceptionHandler.java
    @ExceptionHandler(AuthenticationException.class)
    ...
                HttpStatus.UNAUTHORIZED.value(),
                "Invalid email or password",
```

Un mot de passe actuel faux répond déjà `Current password is incorrect`
(`InvalidCurrentPasswordException`).

### Ce que les formulaires montrent

- `account-modal-bks` (création et modification d'un compte) : `email`,
  `parentEmail` et `house` sans `maxlength` ; le champ texte accepte déjà un
  `maxLength` (`_textField(name, label, idSuffix, type, maxLength)`).
- `account-view` : `#currentPassword`, `#newPassword`, `#confirmPassword` sans
  `maxlength`.
- `login-view` : `#email`, `#password` sans `maxlength`.
- Les champs de recherche, sans `maxlength` : `search-bar-bks` (`search`,
  `genre`), `users-view` (`search`), `borrowing-view` (`search`),
  `loan-modal-bks` et `hold-modal-bks` (`student-search`).

---

## Décisions et non-objectifs

- **Aucun texte reçu ne dépasse sa limite** — décision de l'utilisateur : il faut
  fermer ce que l'API reçoit, pas seulement éviter les 500. Les textes d'un livre
  et d'une copie sont l'objet
  d'[US-05](../US-05-longueur-champs-livre/US-05-longueur-champs-livre-spec.md) ;
  les deux stories sont nées d'une seule, séparée parce qu'elle devenait trop
  grande.
- **Maison : 255 caractères**, comme le prénom et le nom.
- **Email et email du parent : 254 caractères**, la limite de la RFC 5321 —
  choisie par l'utilisateur plutôt que 255 : une adresse plus longue ne peut
  recevoir aucun courrier.
- **Nouveau mot de passe : 64 caractères, et 72 octets** — choisi par
  l'utilisateur. 72 octets est la limite de bcrypt ; 64 caractères est la règle
  qu'un utilisateur comprend. Le message des octets ne se voit que pour un mot de
  passe de 64 caractères au plus chargé de lettres accentuées. Rejeté : une
  limite en octets seule (incompréhensible), et 255 caractères avec un autre
  hachage (les mots de passe existants ne fonctionneraient plus sans migration
  de leur hash).
- **La règle des mots de passe reste dans `PasswordPolicy`**, seul endroit où un
  mot de passe est jugé acceptable : le maximum vaut pour tous ses appelants,
  le compte administrateur créé au démarrage compris.
- **À la connexion et pour le mot de passe actuel, le seuil est 72 octets, pas
  64 caractères** — sinon un compte existant dont le mot de passe compte 65 à 72
  caractères ne pourrait plus se connecter, et les hash ne disent pas combien il
  y en a. Au-delà, la réponse habituelle d'un mauvais identifiant : 401
  « Invalid email or password » à la connexion, « Current password is
  incorrect » au changement. Un formulaire de connexion ne révèle pas la règle,
  et un mot de passe de plus de 72 octets ne peut pas être le bon. Un email de
  plus de 254 caractères à la connexion répond de même 401.
- **Une recherche de plus de 255 caractères est refusée par un 400**, plutôt que
  coupée ou laissée passer — choisi par l'utilisateur : un titre, un nom ou un
  genre ne dépasse pas 255 caractères, une recherche plus longue ne trouverait
  rien, et l'API ne doit pas accepter autre chose que ce qu'on lui envoie.
- **`fields` et chaque valeur du filtre `genres` : 255 caractères**, refusés de
  même.
- **Un message par entrée** : « House must be at most 255 characters. »,
  « Email must be at most 254 characters. », « Parent email must be at most 254
  characters. », « Password must be at most 64 characters long », « Password
  must be at most 72 bytes long; accented letters count as two », « Search must
  be at most 255 characters. », « Genre filters must be at most 255
  characters. », « Fields must be at most 255 characters. » Les messages du mot
  de passe suivent ceux de `PasswordPolicy` (sans point final), les autres ceux
  d'`AccountFieldRules`.
- **La longueur se compte sur la valeur reçue**, avant tout `trim()` — pour
  toutes les entrées de cette story, la maison et les emails d'un compte compris,
  comme les textes d'un livre en US-05. Décision de l'utilisateur, maintenue au
  plan : `CreateUserRequest` et `UpdateUserRequest` nettoient `email`, `house` et
  `parentEmail` dans leur constructeur, donc avant leur validation, et la limite
  doit pourtant juger ce qui a été envoyé. Une valeur de 254 caractères entourée
  d'espaces est refusée, ce qui ne gêne personne. Rejeté : compter après le
  `trim()`, comme le prénom et le nom aujourd'hui — ces deux-là ne changent pas
  dans cette story.
- **Les formulaires empêchent de dépasser** par `maxlength` : 255 sur la maison
  et les champs de recherche, 254 sur les emails (compte et connexion), 64 sur le
  nouveau mot de passe et sa confirmation, 72 sur le mot de passe de connexion et
  le mot de passe actuel — un mot de passe existant fait au plus 72 octets, donc
  au plus 72 caractères.

**Hors de cette story** : les textes d'un livre, d'une copie et d'une couverture
(US-05) ; le prénom, le nom et le nom d'une bibliothèque, déjà limités à 255 ;
les segments de chemin (`/covers/{isbn}`, `/isbn-lookup/{isbn}`, codes Dewey),
identifiants cherchés et jamais stockés, qu'une valeur trop longue mène à un
404 ; le mot de passe de l'administrateur créé au démarrage, lu dans la
configuration et non saisi par un utilisateur — il suit `PasswordPolicy` sans
scénario propre ; le changement de hachage des mots de passe.

---

## Scénarios

### Scénario : une maison de plus de 255 caractères est refusée avec son message

```gherkin
Given un administrateur connecté
When il crée ou modifie un compte élève par l'API avec une maison de 256 caractères
Then l'API répond 400 avec le message « House must be at most 255 characters. »
And aucun compte n'est créé ni modifié
```

### Scénario : un email de plus de 254 caractères est refusé avec son message

```gherkin
Given un administrateur connecté
When il crée ou modifie un compte par l'API avec un email valide de 255 caractères
Then l'API répond 400 avec le message « Email must be at most 254 characters. »
And aucun compte n'est créé ni modifié
```

### Scénario : un email de 254 caractères est accepté

```gherkin
Given un administrateur connecté
When il crée un compte par l'API avec un email valide de 254 caractères
Then l'API répond 201 et le compte porte cet email entier
```

### Scénario : la longueur d'un email de compte se compte avant que ses espaces soient retirés

```gherkin
Given un administrateur connecté
When il crée un compte par l'API avec un email valide de 254 caractères précédé d'une espace
Then l'API répond 400 avec le message « Email must be at most 254 characters. »
And aucun compte n'est créé
```

### Scénario : un email de parent de plus de 254 caractères est refusé avec son message

```gherkin
Given un administrateur connecté
When il crée ou modifie un compte élève par l'API avec un email de parent valide de 255 caractères
Then l'API répond 400 avec le message « Parent email must be at most 254 characters. »
```

### Scénario : un nouveau mot de passe de plus de 64 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il change son mot de passe par l'API pour un mot de passe de 65 caractères
Then l'API répond 400 avec le message « Password must be at most 64 characters long »
And son ancien mot de passe permet toujours de se connecter
```

### Scénario : un nouveau mot de passe de 64 caractères est accepté

```gherkin
Given un bibliothécaire connecté
When il change son mot de passe par l'API pour un mot de passe de 64 caractères
Then le changement réussit
And ce mot de passe permet de se connecter
```

### Scénario : un nouveau mot de passe de plus de 72 octets est refusé même sous 64 caractères

```gherkin
Given un bibliothécaire connecté
When il change son mot de passe par l'API pour un mot de passe de 40 lettres « é » (80 octets)
Then l'API répond 400 avec le message « Password must be at most 72 bytes long; accented letters count as two »
```

### Scénario : un mot de passe actuel de plus de 72 octets est un mot de passe actuel incorrect

```gherkin
Given un bibliothécaire connecté
When il change son mot de passe par l'API en donnant un mot de passe actuel de 73 caractères
Then l'API répond avec le message « Current password is incorrect »
And son mot de passe n'a pas changé
```

### Scénario : une connexion avec un mot de passe de plus de 72 octets est un identifiant incorrect

```gherkin
Given un compte existant
When on se connecte par l'API avec son email et un mot de passe de 73 caractères
Then l'API répond 401 avec le message « Invalid email or password »
```

### Scénario : une connexion avec un email de plus de 254 caractères est un identifiant incorrect

```gherkin
Given aucun compte connecté
When on se connecte par l'API avec un email de 255 caractères
Then l'API répond 401 avec le message « Invalid email or password »
```

### Scénario : un mot de passe existant de 65 à 72 caractères permet toujours de se connecter

```gherkin
Given un compte dont le mot de passe compte 70 caractères, enregistré avant cette story
When on se connecte par l'API avec ce mot de passe
Then la connexion réussit
```

### Scénario : une recherche de plus de 255 caractères est refusée avec son message

```gherkin
Given un membre du personnel connecté — l'administrateur pour la recherche des comptes
When il cherche des livres, des emprunts, des réservations, des comptes ou des genres par l'API avec un texte de 256 caractères
Then l'API répond 400 avec le message « Search must be at most 255 characters. »
```

### Scénario : une recherche de 255 caractères est acceptée

```gherkin
Given un bibliothécaire connecté
When il cherche des livres par l'API avec un texte de 255 caractères
Then l'API répond 200
```

### Scénario : un filtre de genre de plus de 255 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il cherche des livres par l'API avec un filtre de genre de 256 caractères
Then l'API répond 400 avec le message « Genre filters must be at most 255 characters. »
```

### Scénario : une projection `fields` de plus de 255 caractères est refusée avec son message

```gherkin
Given un bibliothécaire connecté
When il lit un livre ou une copie par l'API avec un paramètre fields de 256 caractères
Then l'API répond 400 avec le message « Fields must be at most 255 characters. »
```

### Scénario : le formulaire d'un compte coupe la maison à 255 caractères et les emails à 254

```gherkin
Given un administrateur sur le formulaire de création d'un compte élève
When il colle un texte de 300 caractères dans la maison, l'email et l'email du parent
Then la maison contient les 255 premiers caractères
And chaque email contient les 254 premiers caractères
```

### Scénario : le changement de mot de passe coupe le nouveau mot de passe à 64 caractères et l'actuel à 72

```gherkin
Given un bibliothécaire sur sa page de compte
When il colle un texte de 100 caractères dans le mot de passe actuel, le nouveau et la confirmation
Then le mot de passe actuel contient les 72 premiers caractères
And le nouveau et la confirmation contiennent les 64 premiers caractères
```

### Scénario : le formulaire de connexion coupe l'email à 254 caractères et le mot de passe à 72

```gherkin
Given un visiteur sur la page de connexion
When il colle un texte de 300 caractères dans l'email et dans le mot de passe
Then l'email contient les 254 premiers caractères
And le mot de passe contient les 72 premiers caractères
```

### Scénario : les champs de recherche s'arrêtent à 255 caractères

```gherkin
Given un membre du personnel connecté — l'administrateur pour la recherche des comptes
When il colle un texte de 300 caractères dans la recherche du catalogue, le filtre de genre, la recherche des comptes, celle des emprunts et la recherche d'élève des modales de prêt et de réservation
Then chacun de ces champs contient les 255 premiers caractères
```

### Scénario : un nouveau mot de passe trop chargé d'accents affiche le message du serveur

```gherkin
Given un bibliothécaire sur sa page de compte
When il saisit comme nouveau mot de passe 40 lettres « é », le confirme et enregistre
Then la page affiche « Password must be at most 72 bytes long; accented letters count as two »
```

---

## Critères d'acceptation

- [x] Les refus des corps JSON (`house`, `email`, `parentEmail`) répondent 400 au format des erreurs de validation existantes (`handleValidationExceptions`), message rattaché au champ, comme les autres champs de `CreateUserRequest` et `UpdateUserRequest`
- [x] Le maximum du mot de passe est dans `PasswordPolicy`, et ses refus passent par `PasswordRejectedException`
- [x] Les refus de paramètres de requête (`q`, `genres`, `fields`) répondent 400 au format `ApiError` des autres erreurs
- [x] Aucune entrée de cette story ne peut plus produire un 500 par sa longueur ; aucune n'atteint `BCryptPasswordEncoder` au-delà de 72 octets
- [x] Aucune migration
- [x] `maxlength` posé sur chaque champ cité par les scénarios de formulaire
- [x] `server/API/AuthController/change-password.bru` cite le nouveau message si elle documente une erreur de validation ; les autres `.bru` n'ont pas à changer
- [x] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend démarré depuis `server/` (`./mvnw spring-boot:run`) ; `npm run dev` dans
`web/`. Préparer un texte de 300 caractères dans le presse-papiers.

1. Sur la page de connexion, coller le texte dans l'email et dans le mot de passe
   → l'email s'arrête à 254 caractères, le mot de passe à 72.
2. Se connecter avec `admin@example.com` / `booksnap-admin`.
3. Users, créer un compte élève : coller le texte dans la maison, l'email et
   l'email du parent → la maison s'arrête à 255, les emails à 254.
4. Dans la recherche des comptes, coller le texte → le champ s'arrête à 255 ; la
   liste répond (aucun compte trouvé).
5. Catalogue : coller le texte dans la recherche et dans le filtre de genre → les
   deux s'arrêtent à 255.
6. Emprunts : coller le texte dans la recherche → 255. Ouvrir la modale de prêt
   puis celle de réservation d'un livre, coller le texte dans la recherche d'élève
   → 255.
7. Se déconnecter, se connecter avec `librarian@example.com` /
   `booksnap-librarian`, ouvrir sa page de compte : coller le texte dans les trois
   champs → l'actuel s'arrête à 72, le nouveau et la confirmation à 64.
8. Saisir le mot de passe actuel, puis 40 « é » en nouveau mot de passe et en
   confirmation, enregistrer → « Password must be at most 72 bytes long; accented
   letters count as two ».

Les refus de l'API pour un texte trop long envoyé sans formulaire, la connexion
d'un mot de passe existant de 65 à 72 caractères et le refus des paramètres
`fields` n'ont pas de geste dans l'application : leurs scénarios sont prouvés par
leurs tests.

**Nettoyage** : `server/scripts/reset-dev-db.sh --yes`.

---

## Points de vigilance

- **Une annotation de validation sur `CreateUserRequest` ou `UpdateUserRequest`
  ne voit que la valeur nettoyée** — leur constructeur (`trim`, `blankToNull`
  d'`AccountFieldRules`) s'exécute avant la validation. Un `@Size` posé tel quel
  sur `email`, `house` ou `parentEmail` compterait après le `trim()` et
  laisserait passer le scénario des espaces. Ne pas toucher au `trim()` du
  prénom et du nom pour autant.

- **bcrypt compte en octets, `maxlength` et `@Size` en caractères** — 64
  caractères ne garantissent pas 72 octets ; le contrôle des octets est
  indispensable côté serveur, en UTF-8.
- **Ne pas laisser un mot de passe trop long atteindre `BCryptPasswordEncoder`**
  — à la connexion, le fournisseur d'authentification appelle `matches` même
  pour un email inconnu (protection contre la mesure du temps de réponse) : un
  mot de passe de plus de 72 octets lève `IllegalArgumentException`, qui n'est
  pas une `AuthenticationException`. Le refus doit venir avant.
- **Ne pas appliquer 64 caractères à la connexion ni au mot de passe actuel** —
  un mot de passe existant de 65 à 72 caractères deviendrait inutilisable, sans
  moyen de savoir lesquels.
- **`ChangePasswordRequest` et `LoginRequest` réécrivent `toString`** pour ne
  pas imprimer les mots de passe : un message de validation ou un journal ne
  cite jamais la valeur reçue.
- **`GET /users/search` et `/genres/search` ont un `q` obligatoire** — un
  paramètre requis manquant répond 500 (`.claude/CLAUDE.md`, « Queries and
  controllers ») ; cette story ne change pas ce comportement, mais ne doit pas
  l'aggraver.
- **Une recherche refusée par un 403 affiche « You do not have permission to do
  that »** (`web/src/api/http.js`) — un 400 de recherche ne passe pas par là,
  mais une recherche réservée au personnel ne s'envoie jamais depuis une page
  d'élève.
