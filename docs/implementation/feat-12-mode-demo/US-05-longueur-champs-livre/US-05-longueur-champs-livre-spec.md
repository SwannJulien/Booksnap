# US-05 — Les textes d'un livre et d'une copie ne dépassent pas leur limite

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | approved 17/12/2026 |
| **Nature** | feature |
| **Dépend de** | — |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Oui, à la marge : un titre, un éditeur, un nom d'auteur ou de genre de plus de 255 caractères, accepté aujourd'hui, est refusé. Aucun livre du jeu de démo n'en a. Le refus vaut dans tous les modes, pas seulement en démo. |

---

## Story

**En tant que** bibliothécaire, ou visiteur de la démo
**je veux** qu'un titre, un éditeur, une section, un auteur, un genre ou un ISBN
de couverture trop long soit refusé avec un message qui dit pourquoi
**afin de** ne pas tomber sur une erreur inexpliquée, et que personne ne puisse
coller un texte de plusieurs pages dans le catalogue que tous les autres
consultent — ni depuis le formulaire, ni en appelant l'API directement.

---

## Contexte

### Ce que la base et l'API acceptent aujourd'hui

Les types sont ceux que Flyway construit (CI, `booksnap_e2e`, volume neuf, et
`booksnap_db` depuis sa reconstruction du 17/12/2026).

| Champ | Colonne | Validation de l'API | Au-delà de 255 caractères |
|---|---|---|---|
| Titre du livre | `book.title text` | `@NotNull` seulement | accepté, sans limite |
| Éditeur | `book.publisher text` | aucune | accepté, sans limite |
| Section d'une copie | `copy.section_name varchar(255)` | `@NotNull` à la création, rien à la modification | **500** |
| Nom d'auteur | `author.name citext` (depuis `V4`) | aucune | accepté, sans limite |
| Nom de genre | `genre.name citext` (depuis `V4`) | aucune | accepté, sans limite |
| ISBN d'une couverture (`POST /api/v1/covers?isbn=`) | `cover.isbn varchar(13)` | non vide | **500** dès 14 caractères |

Pour quatre de ces champs, **rien en base ne borne la longueur** : la limite ne
peut venir que de l'API. Les requêtes concernées : `CreateBookRequest` (titre,
éditeur, auteurs, genres, section de la première copie), `UpdateBookRequest`
(titre, éditeur, auteurs, genres), `CreateCopyRequest` et `UpdateCopyRequest`
(section), et le paramètre `isbn` de l'envoi d'une couverture.

```java
// server/src/main/java/net/booksnap/domain/book/api/dto/CreateBookRequest.java
    @NotNull(message = "The book title is required")
    String title,
    ...
    String publisher,
    ...
    Set<String> genres,
    Set<String> authors,
    ...
    @NotNull(message = "Section name is required")
    String sectionName
```

```java
// server/src/main/java/net/booksnap/domain/cover/service/CoverServiceImpl.java
        if (isbn == null || isbn.isBlank()) {
            throw new BadRequestException("ISBN is required to upload a cover");
        }
```

Les comptes et les bibliothèques ont déjà une limite à 255 :

```java
// server/src/main/java/net/booksnap/domain/user/api/dto/AccountFieldRules.java
    static final String NAME_TOO_LONG = "Names must be at most 255 characters.";
// server/src/main/java/net/booksnap/domain/library/api/dto/LibraryNameRequest.java
        @Size(max = 255, message = "Name must be at most 255 characters")
```

`GlobalExceptionHandler.handleValidationExceptions` répond **400** avec les
messages des champs en défaut, joints par « ; ».

### Ce que les formulaires montrent

- Le champ du nom d'une bibliothèque porte déjà `maxlength="255"`
  (`web/src/features/settings/library-section-bks/library-section-bks.js:118`).
- Le formulaire du livre (`book-form-bks`) : `title`, `publisher`, `sectionName`
  sans `maxlength` ; `authors` et `genres` sont une liste séparée par des
  virgules (`authors` : `pattern="^[A-Za-z…]{1,500}$"`).
- Dans ce formulaire, seuls `#title`, `#authors`, `#isbn`, `#sectionName`
  (`@input`), `#libraryId` et `#type` (`@change`) provoquent un nouveau rendu ;
  « Update Book » lit la validité au rendu. Une saisie dans `#genres` ou
  `#publisher` seule laisse le bouton désactivé (`NOTES.md`, plan US-05).
- Les sections d'une copie se saisissent aussi dans `new-copy-modal-bks`
  (`#new-copy-section`) et `copy-section-modal-bks` (`#new-section-name`), qui
  affichent le message de l'erreur reçue.
- À l'ajout, `create-book-bks` affiche le message du corps de la réponse dans sa
  modale d'erreur. À la modification, `updateBook` (`web/src/api/book.js`) jette
  « HTTP error! status: 400 » sans lire le corps, et `catalog-view`
  (`_handleUpdateSubmit`) affiche « The book could not be saved. Please try
  again. » quel que soit l'échec.
- L'ISBN d'une couverture n'est pas saisi : `cover-upload-bks` envoie celui du
  livre. Seul un appel direct à l'API peut en envoyer un trop long.

---

## Décisions et non-objectifs

- **Aucun texte reçu ne dépasse sa limite, même là où la base n'en a pas** —
  décision de l'utilisateur : il faut fermer ce que l'API reçoit, pas seulement
  éviter les 500. Les comptes, les mots de passe et recherches sont l'objet
  d'[US-07](../US-07-longueur-comptes-recherches/US-07-longueur-comptes-recherches-spec.md) ;
  les deux stories sont nées d'une seule, séparée parce qu'elle devenait trop
  grande pour un plan et une revue.
- **255 caractères pour les cinq champs texte, dans tous les modes** — un 500
  est un bug partout, et une limite propre à la démo n'aurait pas de sens.
  Rangée dans feat-12 parce que la roadmap la place dans J2.
- **La limite est posée par l'API, pas par la base** ; `title`, `publisher`,
  `author.name` et `genre.name` restent sans limite en base. Rejeté : une
  migration qui les passe en `varchar(255)` — l'API refuse de toute façon, et
  `citext` n'a pas de variante bornée.
- **L'ISBN d'une couverture compte 10 ou 13 caractères**, comme celui d'un livre
  (`CreateBookRequest` : `@Size(min = 10, max = 10)` / `@Size(min = 13, max = 13)`).
- **Un message par champ**, sur le modèle des comptes :
  « Title must be at most 255 characters. », « Publisher must be at most 255
  characters. », « Section name must be at most 255 characters. », « Author names
  must be at most 255 characters. », « Genre names must be at most 255
  characters. », « ISBN must be 10 or 13 characters long. »
- **La longueur se compte sur la valeur reçue**, pour tous ces champs. Les
  auteurs et les genres ne sont nettoyés par `trim()` qu'ensuite, dans
  `BookApiMapper` : un nom de 255 caractères entouré d'espaces est refusé, ce qui
  ne gêne personne.
- **Le formulaire empêche de dépasser** par `maxlength="255"` sur le titre,
  l'éditeur et les champs de section, comme le nom d'une bibliothèque. Les champs
  auteurs et genres contiennent une liste : la limite y vaut par nom, et c'est le
  message du serveur qui s'affiche.
- **« Update Book » s'active aussi quand on ne modifie que les genres ou
  l'éditeur** — sans quoi le scénario de la modification ne peut pas être joué.
  Accepté par l'utilisateur. Le premier rendu du bouton, avant que `#type` ait sa
  valeur, reste tel quel : c'est un autre sujet.
- **À la modification d'un livre, un 400 affiche le message du serveur** ; tout
  autre échec garde « The book could not be saved. Please try again. »

**Hors de cette story** : les comptes, les mots de passe, les recherches et les
paramètres de requête (US-07) ; les autres champs du livre (ISBN, année, Dewey
ont déjà leurs contraintes) ; les segments de chemin (`/covers/{isbn}`,
`/isbn-lookup/{isbn}`, codes Dewey), identifiants cherchés et jamais stockés,
qu'une valeur trop longue mène à un 404 ; le refus des textes vides ou blancs,
qui ne change pas.

---

## Scénarios

### Scénario : un titre de livre de plus de 255 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API avec un titre de 256 caractères
Then l'API répond 400 avec le message « Title must be at most 255 characters. »
And aucun livre n'est créé ni modifié
```

### Scénario : un titre de livre de 255 caractères est accepté en entier

```gherkin
Given un bibliothécaire connecté
When il crée un livre par l'API avec un titre de 255 caractères
Then l'API répond 201 et le livre porte ce titre entier
```

### Scénario : un éditeur de plus de 255 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API avec un éditeur de 256 caractères
Then l'API répond 400 avec le message « Publisher must be at most 255 characters. »
```

### Scénario : une section de plus de 255 caractères est refusée avec son message

```gherkin
Given un bibliothécaire connecté
When il crée un livre, crée une copie ou modifie la section d'une copie par l'API avec une section de 256 caractères
Then l'API répond 400 avec le message « Section name must be at most 255 characters. »
And aucune copie n'est créée ni modifiée
```

### Scénario : un nom d'auteur de plus de 255 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API dont un des auteurs a un nom de 256 caractères
Then l'API répond 400 avec le message « Author names must be at most 255 characters. »
And aucun auteur n'est créé
```

### Scénario : un nom de genre de plus de 255 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API dont un des genres a un nom de 256 caractères
Then l'API répond 400 avec le message « Genre names must be at most 255 characters. »
And aucun genre n'est créé
```

### Scénario : l'ISBN d'une couverture envoyée compte 10 ou 13 caractères

```gherkin
Given un bibliothécaire connecté, hors mode démo
When il envoie une couverture par l'API avec un ISBN de 14 caractères
Then l'API répond 400 avec le message « ISBN must be 10 or 13 characters long. »
And aucune couverture n'est enregistrée
```

### Scénario : le formulaire du livre coupe le titre, l'éditeur et la section à 255 caractères

```gherkin
Given un bibliothécaire sur le formulaire d'ajout d'un livre, en saisie manuelle
When il colle un texte de 300 caractères dans le titre, dans l'éditeur et dans la section
Then chacun de ces champs contient les 255 premiers caractères
```

### Scénario : les champs de section d'une copie s'arrêtent à 255 caractères

```gherkin
Given un bibliothécaire qui ajoute une copie, puis qui change la section d'une copie
When il colle un texte de 300 caractères dans le champ de section
Then le champ contient les 255 premiers caractères
```

### Scénario : un auteur trop long saisi dans le formulaire affiche le message du serveur

```gherkin
Given un bibliothécaire sur le formulaire d'ajout d'un livre, en saisie manuelle
When il saisit un auteur de 300 lettres et enregistre le livre
Then la modale d'erreur affiche « Author names must be at most 255 characters. »
```

### Scénario : à la modification d'un livre, un refus de validation affiche le message du serveur

```gherkin
Given un bibliothécaire qui modifie un livre depuis le catalogue
When il ne change que les genres, y saisit un genre de 300 lettres et enregistre
Then la modale de modification affiche « Genre names must be at most 255 characters. »
```

---

## Critères d'acceptation

- [x] Les limites des requêtes JSON sont des annotations de validation sur `CreateBookRequest`, `UpdateBookRequest`, `CreateCopyRequest` et `UpdateCopyRequest`, répondues par le `handleValidationExceptions` existant
- [x] Le refus de l'ISBN d'une couverture répond 400 au format `ApiError` des autres erreurs
- [x] Aucune migration
- [x] `maxlength="255"` sur `title`, `publisher` et `sectionName` dans `book-form-bks`, sur `#new-copy-section` et sur `#new-section-name`
- [x] Plus aucune de ces requêtes ne peut produire un 500 par la longueur d'un de ces champs
- [x] Les fichiers `.bru` des endpoints concernés n'ont pas à changer ; si l'un documente une erreur de validation, il cite le nouveau message
- [x] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend démarré depuis `server/` (`./mvnw spring-boot:run`) ; `npm run dev` dans
`web/`. Préparer un texte de 300 caractères dans le presse-papiers.

1. Se connecter avec `librarian@example.com` / `booksnap-librarian`.
2. Add Book, saisie manuelle : coller le texte dans le titre, l'éditeur et la
   section → chaque champ s'arrête à 255 caractères.
3. Remettre un titre court, saisir un auteur de 300 lettres, compléter et
   enregistrer → « Author names must be at most 255 characters. »
4. Corriger l'auteur, enregistrer → le livre est créé.
5. Dans le catalogue, modifier ce livre en ne changeant que les genres, avec un
   genre de 300 lettres → « Update Book » est actif ; enregistrer → « Genre
   names must be at most 255 characters. » dans la modale.
6. Ajouter une copie au livre en collant le texte dans la section → le champ
   s'arrête à 255 caractères ; enregistrer → la copie est créée.

L'ISBN de couverture n'a pas de saisie dans l'application : son scénario est
prouvé par son test.

**Nettoyage** : `server/scripts/reset-dev-db.sh --yes`.

---

## Points de vigilance

- **Ne pas annoter `Set<String>` sans viser les éléments** — `@Size` sur
  `authors` compterait le nombre d'auteurs, pas la longueur de chaque nom.
- **Ne pas compter sur la base pour borner** — `title`, `publisher`,
  `author.name` et `genre.name` n'ont aucune limite en base : un test qui
  attend un 500 ou une erreur SQL pour un texte long ne prouve rien. Seule
  l'API refuse. `citext` ne change rien à la longueur ; seul `trim()` est
  appliqué avant la recherche (`.claude/CLAUDE.md`, « Case-insensitive
  columns »).
- **`updateBook` jette le statut, pas le message, et `catalog-view` affiche un
  message fixe** — le scénario de la modification ne passe pas tant que les deux
  ne laissent pas passer le message du serveur pour un 400.
- **`handleValidationExceptions` répète le message pour chaque élément fautif,
  dans un ordre non garanti** (`NOTES.md`) — un test qui compare `$.message`
  exactement n'envoie qu'une valeur fautive par requête.
- **L'envoi de couverture est refusé en mode démo** (US-04) — son scénario
  tourne hors mode démo.
