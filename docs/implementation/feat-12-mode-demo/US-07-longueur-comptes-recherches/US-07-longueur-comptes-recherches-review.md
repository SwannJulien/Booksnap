# US-07 — Revue

[← Spec](US-07-longueur-comptes-recherches-spec.md) · [← Plan](US-07-longueur-comptes-recherches-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 1 — 2026-12-17 |
| **Diff revu** | arbre de travail (non commité) contre `b22001f`, fichiers non suivis compris |
| **Empreinte** | `53dbb1a379d1920330306288cfa939f3df40165e` |
| **Fichiers hors story** | aucun. `NOTES.md` (entrées du plan US-07) et les amendements de la spec (statut, décision « avant le `trim()` », scénario de l'espace, administrateur pour la recherche des comptes, critère 1 réécrit) sont le travail des étapes précédentes, pas du code revu |
| **Verdict** | prête pour la recette |

> La revue écrit les constats ; build remplit **Statut** quand il y répond, et le
> tour suivant les vérifie. Rien d'autre dans ce document n'est modifié par build.

---

## Critères décochés

Aucun. Chaque critère coché tient :

- **Refus de `house`, `email`, `parentEmail` : 400 de `handleValidationExceptions`, message rattaché au champ** — `@Size` sur les composants (valeur reçue) de `CreateUserRequest` / `UpdateUserRequest`, format sur les getters `getEmail()` / `getParentEmail()` ; `handleValidationExceptions` ne rend que les `FieldError`, et les tests `UserTest` « feat-12: … » reçoivent le message exact (8/8) — donc des `FieldError`. Les tests feat-09 du nettoyage et des emails invalides passent toujours.
- **Maximum du mot de passe dans `PasswordPolicy`, refus par `PasswordRejectedException`** — `violation` porte les deux règles (64 caractères, 72 octets UTF-8) ; `validate` lève l'exception ; `AdminBootstrapRunner` lit `violation`.
- **Refus de `q`, `genres`, `fields` : 400 au format `ApiError`** — `QueryParameterTooLongException` et `handleQueryParameterTooLong` ; `SearchParameterLimitsTest` vérifie `status`, `message`, `path` sur les six recherches.
- **Plus de 500 par la longueur ; rien n'atteint bcrypt au-delà de 72 octets** — `grep` des `passwordEncoder.matches/encode` : connexion gardée avant `authenticate` (`AuthController.login`), mot de passe actuel gardé avant `matches`, nouveau mot de passe validé par `PasswordPolicy` avant le second `matches` et `encode` ; le reste encode un mot de passe temporaire de 16 caractères. `grep` des `@RequestParam String` / `List<String>` : chacun des paramètres texte libres est contrôlé (hors `CoverController.isbn`, hors périmètre — US-05).
- **Aucune migration** — aucun fichier sous `db/migration` dans le diff.
- **`maxlength`** — posé sur les dix champs des scénarios ; les quatre fichiers de bout en bout le prouvent dans le navigateur.
- **`change-password.bru`** — la ligne du 400 cite les 64 caractères et les 72 octets.
- **Critères permanents** — 21 scénarios, 21 tests `feat-12: …` trouvés ; suite back verte ; fichiers e2e verts ; lint sans erreur ; contexte démarré avec `ddl-auto=validate` par la suite ; commentaires ajoutés en anglais et justifiés (ordre de la garde de connexion, limite de bcrypt, valeur reçue contre valeur nettoyée, absence de handler pour `@Size` sur un paramètre) ; aucun ne cite de story.

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 0 erreur, 9 avertissements `no-console` (préexistants), Prettier OK |
| back (unitaire + intégration) | `./mvnw -q test` depuis `server/` | 449 / 449 |
| bout en bout | `npm run test:e2e -- test/e2e/create-account.spec.js test/e2e/change-password.spec.js test/e2e/sign-in.spec.js test/e2e/search-fields.spec.js` dans `web/` (après la suite back) | 33 / 33 |

## Tests de mutation

`./mvnw -q test-compile org.pitest:pitest-maven:mutationCoverage` depuis `server/`,
`targetClasses` : `PasswordPolicy`, `PasswordServiceImpl`, `AuthController`,
`QueryParameterRules`, `CreateUserRequest`, `UpdateUserRequest`, `AccountFieldRules`,
`UserServiceImpl`, `BookController`, `BorrowingController`, `CopyController`,
`GenreController`, `HoldController`, `UserController`, `GlobalExceptionHandler` ;
`targetTests` : `SignInAndPasswordChangeTest`, `AuthControllerChangePasswordTest`,
`PasswordServiceImplTest`, `UserTest`, `UserControllerUpdateTest`,
`SearchParameterLimitsTest`. Sur les lignes ajoutées ou changées par la story : 44
mutants, 40 tués, 4 survivants.

| Où | Changement fait par l'outil | Devient |
|---|---|---|
| `server/src/main/java/net/booksnap/domain/auth/service/PasswordPolicy.java:39` | `<= MAXIMUM_BYTES` → `< MAXIMUM_BYTES` | P1 |
| `server/src/main/java/net/booksnap/domain/auth/api/AuthController.java:74` | `> EMAIL_MAX_LENGTH` → `>= EMAIL_MAX_LENGTH` | P1 |
| `server/src/main/java/net/booksnap/domain/user/service/UserServiceImpl.java:129` | condition niée (`emailChanged`) | laissé — N1 |
| `server/src/main/java/net/booksnap/domain/user/service/UserServiceImpl.java:132` | appel `user.setEmail(...)` retiré | laissé — N1 |

---

## Constats

### Bloquants

Aucun.

### À corriger

Aucun.

### Notes

- **N1** — Les deux mutants survivants d'`UserServiceImpl.updateUser` (lignes 129 et 132) sont sur des lignes que la story n'a changées que pour lire `getEmail()` au lieu d'`email()`. Le comportement (enregistrer un nouvel email, fermer les sessions quand il change) est antérieur à la story ; aucun des tests sélectionnés ne modifie l'email d'un compte et ne relit la base. Ce n'est pas une dette de cette story ; un test « la modification d'un email est enregistrée » manque peut-être au domaine des comptes (feat-09), à vérifier hors de cette story.
- **N2** — Conception prévue au plan et appliquée telle quelle : `CreateUserRequest.email()` rend la valeur brute, `getEmail()` la valeur nettoyée (de même `house`, `parentEmail`). `grep` : aucun lecteur ne prend plus l'accesseur brut. Un futur lecteur qui écrirait `request.email()` enregistrerait un email entouré d'espaces (500 par le domaine `email`) ; seul le commentaire des deux records le signale.

### Problèmes de spec

- **P1** — Les deux bornes hautes que la story protège pour les comptes existants ne sont exercées par aucun scénario à leur valeur exacte : un mot de passe de 72 octets (le scénario « un mot de passe existant de 65 à 72 caractères… » prend 70 caractères) et une connexion avec un email de 254 caractères (le scénario de la connexion prend 255 ; celui des 254 caractères ne porte que sur la création). PIT le montre : `fitsTheHash` en `< 72` et la garde de connexion en `>= 254` survivent — avec ces erreurs, un mot de passe existant de 72 caractères, ou un compte créé avec un email de 254 caractères, ne pourrait plus se connecter, et aucun test ne le verrait. Amendement possible : deux scénarios aux bornes (« un mot de passe existant de 72 caractères permet toujours de se connecter », « un compte dont l'email compte 254 caractères se connecte »). Le code est juste aujourd'hui : c'est un manque de garde, pas un défaut.

---

## Tour précédent

Premier tour.
