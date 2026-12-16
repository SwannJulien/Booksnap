# US-05 — Les textes d'un livre et d'une copie sont limités à 255 caractères

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | draft |
| **Nature** | feature |
| **Dépend de** | — |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Oui, à la marge : un titre ou un éditeur de plus de 255 caractères, accepté aujourd'hui, est refusé. Aucun livre de la base de développement ni du jeu de démo n'en a. Le refus vaut dans tous les modes, pas seulement en démo. |

---

## Story

**En tant que** bibliothécaire, ou visiteur de la démo
**je veux** qu'un titre, un éditeur, une section, un auteur ou un genre trop long
soit refusé avec un message qui dit pourquoi
**afin de** ne pas tomber sur une erreur inexpliquée, et que personne ne puisse
coller un texte de plusieurs pages dans le catalogue que tous les autres
consultent.

---

## Contexte

### Ce que la base et l'API acceptent aujourd'hui

| Champ | Colonne | Validation de l'API | Au-delà de 255 caractères |
|---|---|---|---|
| Titre du livre | `book.title text` | `@NotNull` seulement | accepté, sans limite |
| Éditeur | `book.publisher text` | aucune | accepté, sans limite |
| Section d'une copie | `copy.section_name varchar(255)` | `@NotNull` à la création, rien à la modification | **500** |
| Nom d'auteur | `author.name varchar(255)` (`citext` depuis `V4`) | aucune | **500** |
| Nom de genre | `genre.name varchar(255)` (`citext` depuis `V4`) | aucune | **500** |

Les requêtes concernées : `CreateBookRequest` (titre, éditeur, auteurs, genres,
section de la première copie), `UpdateBookRequest` (titre, éditeur, auteurs,
genres), `CreateCopyRequest` et `UpdateCopyRequest` (section).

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

Les comptes et les bibliothèques ont déjà cette limite :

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
- Les sections d'une copie se saisissent aussi dans `new-copy-modal-bks`
  (`#new-copy-section`) et `copy-section-modal-bks` (`#new-section-name`), qui
  affichent le message de l'erreur reçue.
- À l'ajout, `create-book-bks` affiche le message du corps de la réponse dans sa
  modale d'erreur. À la modification, `updateBook` (`web/src/api/book.js`) jette
  « HTTP error! status: 400 » sans lire le corps, et `catalog-view`
  (`_handleUpdateSubmit`) affiche « The book could not be saved. Please try
  again. » quel que soit l'échec.

---

## Décisions et non-objectifs

- **255 caractères pour les cinq champs, dans tous les modes** — un 500 est un bug
  partout, et une limite propre à la démo n'aurait pas de sens. Rangée dans
  feat-12 parce que la roadmap la place dans J2.
- **Les limites sont celles des colonnes existantes** ; `title` et `publisher`
  restent `text` en base : la limite est posée par l'API. Rejeté : une migration
  qui passe ces colonnes en `varchar(255)`, sans utilité pour le visiteur.
- **Un message par champ**, sur le modèle des comptes :
  « Title must be at most 255 characters. », « Publisher must be at most 255
  characters. », « Section name must be at most 255 characters. », « Author names
  must be at most 255 characters. », « Genre names must be at most 255
  characters. »
- **La longueur se compte sur la valeur reçue**, pour les cinq champs. Les
  auteurs et les genres ne sont nettoyés par `trim()` qu'ensuite, dans
  `BookApiMapper` : un nom de 255 caractères entouré d'espaces est refusé, ce qui
  ne gêne personne.
- **Le formulaire empêche de dépasser** par `maxlength="255"` sur le titre,
  l'éditeur et les champs de section, comme le nom d'une bibliothèque. Les champs
  auteurs et genres contiennent une liste : la limite y vaut par nom, et c'est le
  message du serveur qui s'affiche.

**Hors de cette story** : les autres champs texte (ISBN, année, Dewey ont déjà
leurs contraintes) ; le refus des textes vides ou blancs, qui ne change pas.

---

## Scénarios

### Scénario : un titre de 256 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API avec un titre de 256 caractères
Then l'API répond 400 avec le message « Title must be at most 255 characters. »
And aucun livre n'est créé ni modifié
```

### Scénario : un titre de 255 caractères est accepté

```gherkin
Given un bibliothécaire connecté
When il crée un livre par l'API avec un titre de 255 caractères
Then l'API répond 201 et le livre porte ce titre entier
```

### Scénario : un éditeur de 256 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API avec un éditeur de 256 caractères
Then l'API répond 400 avec le message « Publisher must be at most 255 characters. »
```

### Scénario : une section de 256 caractères est refusée avec son message

```gherkin
Given un bibliothécaire connecté
When il crée un livre, crée une copie ou modifie la section d'une copie par l'API avec une section de 256 caractères
Then l'API répond 400 avec le message « Section name must be at most 255 characters. »
And aucune copie n'est créée ni modifiée
```

### Scénario : un nom d'auteur de 256 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API dont un des auteurs a un nom de 256 caractères
Then l'API répond 400 avec le message « Author names must be at most 255 characters. »
And aucun auteur n'est créé
```

### Scénario : un nom de genre de 256 caractères est refusé avec son message

```gherkin
Given un bibliothécaire connecté
When il crée ou modifie un livre par l'API dont un des genres a un nom de 256 caractères
Then l'API répond 400 avec le message « Genre names must be at most 255 characters. »
And aucun genre n'est créé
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
When il saisit un genre de 300 lettres et enregistre
Then la modale de modification affiche « Genre names must be at most 255 characters. »
```

---

## Critères d'acceptation

- [ ] Les limites sont des annotations de validation sur les requêtes (`CreateBookRequest`, `UpdateBookRequest`, `CreateCopyRequest`, `UpdateCopyRequest`), répondues par le `handleValidationExceptions` existant ; aucune nouvelle exception
- [ ] Aucune migration
- [ ] `maxlength="255"` sur `title`, `publisher` et `sectionName` dans `book-form-bks`, sur `#new-copy-section` et sur `#new-section-name`
- [ ] Plus aucune de ces requêtes ne peut produire un 500 par la longueur d'un de ces cinq champs
- [ ] Les fichiers `.bru` des endpoints concernés n'ont pas à changer ; si l'un documente une erreur de validation, il cite le nouveau message
- [ ] Les critères permanents de `.claude/spec/conventions.md` sont remplis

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
5. Dans le catalogue, modifier ce livre avec un genre de 300 lettres → « Genre
   names must be at most 255 characters. » dans la modale.
6. Ajouter une copie au livre en collant le texte dans la section → le champ
   s'arrête à 255 caractères ; enregistrer → la copie est créée.

**Nettoyage** : `server/scripts/reset-dev-db.sh --yes`.

---

## Points de vigilance

- **Ne pas annoter `Set<String>` sans viser les éléments** — `@Size` sur
  `authors` compterait le nombre d'auteurs, pas la longueur de chaque nom.
- **`citext` ne change rien à la longueur** — l'auteur et le genre restent
  limités à 255 par leur colonne ; seul `trim()` est appliqué avant la recherche
  (`.claude/CLAUDE.md`, « Case-insensitive columns »).
- **`updateBook` jette le statut, pas le message, et `catalog-view` affiche un
  message fixe** — le scénario de la modification ne passe pas tant que les deux
  ne laissent pas passer le message du serveur pour un 400. Les autres échecs
  gardent « The book could not be saved. Please try again. »
