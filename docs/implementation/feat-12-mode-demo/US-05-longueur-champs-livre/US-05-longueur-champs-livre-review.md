# US-05 — Revue

[← Spec](US-05-longueur-champs-livre-spec.md) · [← Plan](US-05-longueur-champs-livre-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 1 — 2026-12-17 |
| **Diff revu** | arbre de travail (non commité) contre `0e03860`, fichiers non suivis compris |
| **Empreinte** | `546a53e6cbc36a68c1bf440b7039381202b42d88` |
| **Fichiers hors story** | `.claude/CLAUDE.md` (règle « le schéma de `booksnap_db` n'est écrit que par Flyway », demandée par l'utilisateur après la reconstruction de la base — pas du périmètre de la story, pas revu) ; `docs/implementation/feat-12-mode-demo/README.md` et `US-07-longueur-comptes-recherches/` (découpage de la spec en US-05 / US-07 — travail de spec, pas revu) |
| **Verdict** | prête pour la recette |

> La revue écrit les constats ; build remplit **Statut** quand il y répond, et le
> tour suivant les vérifie. Rien d'autre dans ce document n'est modifié par build.

---

## Critères décochés

Aucun. Chaque critère coché tient :

- **Annotations sur les quatre requêtes, répondues par `handleValidationExceptions`** — `@Size(max = MAX_LENGTH, message = …)` sur `title`, `publisher`, `sectionName` et sur l'argument de type de `Set<…String> genres/authors` dans `CreateBookRequest`, `UpdateBookRequest`, `CreateCopyRequest`, `UpdateCopyRequest` ; `BookAndCopyTextLimitsTest` reçoit 400 avec le message exact (12/12).
- **ISBN de couverture : 400 au format `ApiError`** — `CoverApiTest.refusesACoverWhoseIsbnHasFourteenCharacters` vérifie `status`, `message`, `path` (3/3).
- **Aucune migration** — aucun fichier sous `db/migration` dans le diff.
- **`maxlength="255"`** — présent sur `#title`, `#publisher`, `#sectionName` (`book-form-bks.js`), `#new-copy-section`, `#new-section-name` ; `book-text-limits.spec.js` le prouve dans le navigateur.
- **Plus de 500 par la longueur** — `grep` des `@RequestBody` : les seuls corps qui écrivent ces champs sont les quatre requêtes annotées ; l'ISBN de couverture est borné à 10/13 avant `save` (`varchar(13)`). Types vérifiés sur `booksnap_db` : `book.title`/`publisher` `text`, `author.name`/`genre.name` `citext`, `copy.section_name` `varchar(255)`, `cover.isbn` `varchar(13)`.
- **`.bru`** — `uploadCover.bru` cite « ISBN must be 10 or 13 characters long. » ; aucun `.bru` de `BookController/` ni `CopyController/` ne documente d'erreur de validation.
- **Critères permanents** — scénarios nommés `feat-12: …` (11 scénarios, tous trouvés), suite back verte, fichiers e2e verts, lint sans erreur, contexte Spring démarré par la suite avec `ddl-auto=validate`, aucun commentaire ajouté hors la Javadoc de classe du nouveau test (contrainte non évidente : une seule valeur fautive par requête).

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 0 erreur, 9 avertissements `no-console` (préexistants), Prettier OK |
| back (unitaire + intégration) | `./mvnw -q test` depuis `server/` | 424 / 424 |
| bout en bout | `npm run test:e2e -- test/e2e/book-text-limits.spec.js test/e2e/edit-book.spec.js` dans `web/` (lancé après la suite back, pas en parallèle) | 6 / 6 |

## Tests de mutation

`./mvnw -q test-compile org.pitest:pitest-maven:mutationCoverage` sur
`CoverServiceImpl`, `GlobalExceptionHandler`, `InvalidCoverIsbnException`,
`CreateBookRequest`, `UpdateBookRequest`, `CreateCopyRequest`, `UpdateCopyRequest`,
`BookFieldRules`, avec `net.booksnap.domain.cover.*`,
`BookAndCopyTextLimitsTest` et `net.booksnap.exception.*`.

Sur les lignes de la story : `CoverServiceImpl:38` (deux conditions niées) et
`GlobalExceptionHandler:259` (retour `null`) — **tous tués**. Les records et
`BookFieldRules` ne portent que des annotations et des constantes : PIT n'y génère
aucun mutant. Les 6 survivants (`GlobalExceptionHandler:119-120`,
`CoverServiceImpl:44`, `:133`, `:141`) et les `NO_COVERAGE` sont sur des lignes que la
story n'a pas touchées.

Aucun survivant sur les lignes de la story.

---

## Constats

### Bloquants

Aucun.

### À corriger

| # | Où | Constat | Jugé contre | Statut |
|---|---|---|---|---|
| S1 | `server/src/test/java/net/booksnap/domain/book/api/BookAndCopyTextLimitsTest.java` (`authorOver255IsRefusedOnCreation`, `genreOver255IsRefusedOnCreation`) | Le « And aucun auteur / genre n'est créé » n'est vérifié que pour le nom trop long. La requête de création porte aussi un nom court **neuf** (`author()`, `letters(20)`), dont l'absence en base n'est pas vérifiée : un refus qui n'interviendrait qu'après la création du premier nom passerait le test. Aujourd'hui le refus a lieu avant le service (`@Valid`), donc le code est correct ; c'est le test qui ne prouve pas toute la phrase. Ajouter le même `count(*) … = 0` pour le nom court suffit. | Scénarios « un nom d'auteur… » / « un nom de genre de plus de 255 caractères est refusé avec son message » (`And aucun auteur/genre n'est créé`) | fixed |

### Notes

- **N1 — Écart au plan, étape 3** : le plan prévoyait `BadRequestException("ISBN must be 10 or 13 characters long.")` ; le diff ajoute `InvalidCoverIsbnException` (`server/src/main/java/net/booksnap/exception/cover/InvalidCoverIsbnException.java`) et son handler `GlobalExceptionHandler.handleInvalidCoverIsbn` (400, `ApiError`). Raison visible dans le code : `BadRequestException` préfixe tout message de « Bad request: », ce qui aurait cassé le message exact de la spec (entrée « build US-05 » de `NOTES.md`). L'écart est justifié et suit le motif des autres exceptions dédiées ; à comparer avec ce que build a déclaré.
- **N2 — Écart mineur au test map** : le scénario de la modification crée son livre par `createBookWithBothIsbns` (helper déjà présent dans `edit-book.spec.js`) au lieu de `createBook` ; sans effet sur ce que le test prouve.
- **N3 — Un ISBN de couverture de 10 caractères accepté** n'est prouvé par aucun test (seuls 14 refusé et 13 accepté le sont) ; la spec ne le demande pas par un scénario. À ajouter seulement si vous y tenez.
- **N4 — Effet de bord voulu** : à la modification d'un livre, tout 400 affiche désormais le message du serveur, y compris ceux de `FictionBookHasDeweyCodeException`, `IllegalArgumentException` et `BadRequestException` (ce dernier préfixé de « Bad request: »). Conforme à la décision « un 400 affiche le message du serveur ».

### Problèmes de spec

Aucun.

---

## Tour précédent

Premier tour.
