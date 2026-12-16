# US-06 — Le serveur interroge Open Library à la place du navigateur

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | approved 16/12/2026 (amendée le 16/12/2026 : un ISBN corrigé dans le formulaire est enregistré, à l'ajout comme à la modification) |
| **Nature** | enabler |
| **Dépend de** | — |
| **Bloque** | [US-04](../US-04-couverture-fichier-demo/US-04-couverture-fichier-demo-spec.md) (le serveur ne peut refuser l'envoi d'un fichier en démo que s'il obtient lui-même la couverture Open Library) |
| **Portée** | back + front |
| **Casse l'existant ?** | Non. Mêmes écrans, mêmes messages ; changent qui contacte Open Library, et un ISBN corrigé dans le formulaire, ignoré jusqu'ici, est enregistré. |

---

## Objectif

Aujourd'hui, le navigateur fait l'[ISBN lookup](../../../GLOSSARY.md#catalogue)
auprès d'Open Library, télécharge l'image de la
[couverture](../../../GLOSSARY.md#catalogue) et en renvoie les octets au
serveur : le serveur enregistre une image dont il ne peut pas connaître
l'origine. Après cette story, c'est le serveur qui interroge Open Library, pour
la fiche du livre comme pour sa couverture, et le navigateur ne contacte plus
openlibrary.org du tout. Le serveur sait alors qu'une couverture vient d'Open
Library parce qu'il l'y a prise lui-même. US-04 en dépend : elle refuse en mode
démo tout envoi d'image par le navigateur, ce qui n'est possible que si la
couverture Open Library n'a plus besoin d'en passer par là.

---

## Contexte

### L'ISBN lookup se fait dans le navigateur

```js
// web/src/api/openLibrary.js
export async function fetchBookByIsbn(isbn) {
  const response = await fetch(
    `https://openlibrary.org/api/books?bibkeys=ISBN:${isbn}&jscmd=data&format=json`,
  );
  ...
}
```

`BookService.fetchByIsbn` (`web/src/api/bookService.js`) prend le premier livre
de la réponse, ou lève une erreur `notFound` si elle est vide.
`add-book-view` (`web/src/views/add-book-view/add-book-view.js:194`) affiche
alors l'un des deux messages, puis le bouton « Fill in the details manually » :

```js
          ${notFound
            ? html`No book with ISBN <strong>${isbn}</strong> was found on Open
                Library.`
            : 'Open Library could not be reached. Try again in a moment.'}
```

Le formulaire `book-form-bks` lit la réponse **au format Open Library** :
`title`, `authors[].name`, `publish_date`, `identifiers.isbn_10[0]` /
`identifiers.isbn_13[0]`, `number_of_pages`, `publishers[0]` (objet `{ name }`
ou chaîne), et `cover.medium` pour l'aperçu. La modification d'un livre passe par
le même formulaire : `toFormFormat` (`web/src/utils/bookMapper.js`) convertit le
livre enregistré **vers** ce format Open Library.

### L'aperçu de la couverture est chargé depuis Open Library

`book-form-bks.js:122` passe `.coverUrl=${this.book?.cover?.medium || null}` à
`cover-upload-bks`, qui l'affiche dans un `<img>` : le navigateur charge
`https://covers.openlibrary.org/b/id/<id>-M.jpg`. Si l'image ne se charge pas, le
composant affiche « No cover available ».

### La couverture est envoyée par le navigateur après la création du livre

```js
// web/src/api/cover.js — uploadCover(coverSource, isbn)
  } else if (typeof coverSource === 'string') {
    // It's an external URL (OpenLibrary), fetch the bytes before uploading them
    const imageResponse = await fetch(coverSource);
    ...
  const response = await apiFetch(`${API_BASE_URL}${API_ROUTES.COVERS}?isbn=...`, {
    method: 'POST', ...
```

`BookService.createBook` crée le livre, puis envoie la couverture (le fichier
choisi, sinon l'URL Open Library) sous l'ISBN du livre (`isbn13`, sinon
`isbn10`). Si l'envoi échoue, le livre reste créé et `create-book-bks` affiche
« The book was created, but its cover could not be saved. ».

Côté serveur, `POST /api/v1/covers` (`CoverServiceImpl.uploadCoverImage`)
refuse une image vide, de plus de `booksnap.cover.max-size-bytes` (2 Mo) ou dont
le type n'est pas `image/*`. Il **remplace** une couverture déjà enregistrée
pour cet ISBN. Le serveur n'a aucun client HTTP sortant aujourd'hui.

### Un ISBN corrigé dans le formulaire est ignoré

```js
// web/src/features/book/book-form-bks/book-form-bks.js — _handleSubmit
    if (this.book?.identifiers) {
      if (this.book.identifiers.isbn_10 && !bookData.isbn10) {
        [bookData.isbn10] = this.book.identifiers.isbn_10;
      }
      if (this.book.identifiers.isbn_13 && !bookData.isbn13) {
        [bookData.isbn13] = this.book.identifiers.isbn_13;
      }
    }
```

Le formulaire n'a qu'un champ ISBN. `_handleSubmit` recopie les ISBN du livre
d'origine (celui de l'ISBN lookup, ou le livre enregistré en modification), et
`mapBookFormData` ne range l'ISBN saisi en `isbn10` ou `isbn13` que si ce champ est
encore vide. Un ISBN remplacé par un autre de même longueur est donc ignoré : après
l'ISBN lookup de 9780140328721, saisir 9780747532699 enregistre toujours le livre
sous 9780140328721. La modification d'un livre a le même défaut.

### Accès

`POST /api/v1/books` et `POST /api/v1/covers` sont réservés à `LIBRARIAN` et
`ADMIN` (`SecurityConfig`). L'écran d'ajout d'un livre n'est proposé qu'au
personnel.

### Tests existants

Un seul test touche Open Library : `catalog-polish.spec.js`, « an ISBN unknown to
Open Library offers to fill in the form by hand ». Il simule la réponse dans le
navigateur :

```js
    await page.route('https://openlibrary.org/api/books*', route => route.fulfill({ json: {} }));
```

---

## Décisions et non-objectifs

- **Le navigateur ne contacte plus openlibrary.org, ni pour la fiche ni pour
  l'image.** Le serveur fait l'ISBN lookup, récupère aussi l'image de la
  couverture, et c'est de lui que le front reçoit l'aperçu. Rejeté : garder le
  `<img>` qui charge l'aperçu depuis Open Library. L'utilisateur l'a refusé :
  deux appels pour une même image, et le front resterait en contact avec Open
  Library.
- **Le front ne renvoie jamais au serveur l'image d'une couverture Open
  Library.** Sinon le serveur recevrait de nouveau des octets dont il ne connaît
  pas l'origine, ce qui défait la story. `POST /api/v1/covers` ne sert plus
  qu'aux fichiers choisis par l'utilisateur.
- **La couverture Open Library est enregistrée quand le livre est enregistré,
  pas pendant la recherche.** Une recherche abandonnée ne laisse rien en base.
  Rejeté : l'enregistrer dès la recherche (un seul appel à Open Library, mais une
  recherche abandonnée laisse une couverture sans livre). Que le serveur
  réutilise l'image de la recherche ou la télécharge de nouveau est un choix du
  plan.
- **La couverture enregistrée est celle de l'ISBN sous lequel le livre est
  enregistré.** Si le bibliothécaire corrige l'ISBN entre la recherche et
  l'enregistrement, le livre reçoit la couverture Open Library du nouvel ISBN, ou
  aucune si Open Library n'en a pas. C'est un changement par rapport à
  aujourd'hui, où les octets de l'ancien ISBN étaient rangés sous le nouveau.
  Une couverture appartient à une édition (`CoverServiceImpl.copyCoverImage` le
  dit déjà). L'aperçu montrait l'ancienne ; ce cas est rare.
- **L'ISBN saisi dans le formulaire est celui qui est enregistré, à l'ajout comme
  à la modification.** L'autre ISBN du livre d'origine (l'ISBN-10 d'un ISBN-13, ou
  l'inverse) n'est gardé que si l'ISBN saisi est inchangé ; sinon seul l'ISBN saisi
  est enregistré. Sans cela, les scénarios « un ISBN corrigé… » ne peuvent pas
  passer, et US-04 (« la couverture suit toujours un changement d'ISBN ») bute sur
  le même défaut à la modification. Rejeté : ne corriger que l'ajout (la
  modification garderait un défaut identique dans le même code).
- **Seul un formulaire rempli par un ISBN lookup reçoit une couverture Open
  Library.** Une saisie à la main (« Fill Form », ou « Fill in the details
  manually » après un ISBN introuvable) n'en reçoit pas, même si Open Library en
  a une pour cet ISBN : le formulaire affiche « No cover available », et c'est ce
  qui est enregistré. Rejeté : toujours chercher la couverture par l'ISBN (règle
  plus simple, mais changement visible).
- **Un fichier choisi par l'utilisateur remplace la couverture Open Library**,
  comme aujourd'hui. US-04 le refuse en mode démo ; cette story ne change rien au
  mode démo.
- **Les échecs gardent leurs messages d'aujourd'hui**, au mot près : ISBN
  inconnu, Open Library injoignable, livre trouvé sans couverture, couverture
  impossible à enregistrer.
- **Assumé, non confirmé** : un Open Library qui ne répond pas dans un délai
  raisonnable est traité comme injoignable. Le délai est fixé par le plan.
- **confirmé** : l'ISBN lookup est réservé au personnel
  (`LIBRARIAN`, `ADMIN`), comme l'ajout d'un livre.
- **confirmé** : une couverture Open Library enregistrée pour un
  ISBN qui en avait déjà une la remplace, comme l'envoi d'aujourd'hui.
- **La taille maximale d'une couverture vaut aussi pour la couverture Open
  Library** : 2 Mo (`booksnap.cover.max-size-bytes`).

**Hors de cette story** : tout ce qui est propre au mode démo (US-04) ; la
suppression de `DELETE /api/v1/covers/{isbn}` (US-04) ; un cache des réponses
d'Open Library ; la modification d'un livre, qui ne fait pas d'ISBN lookup et ne
change pas, sauf la prise en compte d'un ISBN corrigé ; ce que devient la couverture
quand l'ISBN d'un livre est modifié (US-04).

---

## Scénarios

Open Library est simulé dans chaque test (voir les critères d'acceptation).

### Scénario : l'ISBN lookup remplit le formulaire et montre la couverture sans que le navigateur contacte Open Library

```gherkin
Given un bibliothécaire est connecté
And Open Library connaît l'ISBN 9780140328721 : « Fantastic Mr. Fox », de Roald Dahl, 96 pages, avec une couverture
When il ouvre Add Book, choisit « Enter ISBN », saisit 9780140328721 et clique sur « Submit ISBN »
Then le formulaire affiche le titre « Fantastic Mr. Fox », l'auteur « Roald Dahl », 96 pages et l'ISBN 9780140328721
And la zone de couverture affiche l'image de la couverture Open Library
And le navigateur n'a envoyé aucune requête à openlibrary.org ni à covers.openlibrary.org
```

### Scénario : un livre ajouté par ISBN lookup reçoit la couverture Open Library de son ISBN

```gherkin
Given un bibliothécaire a fait l'ISBN lookup de 9780140328721, pour lequel Open Library a une couverture
When il choisit une bibliothèque et une section, sans choisir de fichier, et enregistre le livre
Then le livre est créé
And la couverture enregistrée pour 9780140328721 est l'image fournie par Open Library
And la ligne du livre dans le catalogue montre cette couverture
```

### Scénario : un ISBN inconnu d'Open Library propose de remplir le formulaire à la main

```gherkin
Given un bibliothécaire est connecté
And Open Library ne connaît pas l'ISBN 9780000000002
When il fait l'ISBN lookup de 9780000000002
Then il voit « No book with ISBN 9780000000002 was found on Open Library. »
And le bouton « Fill in the details manually » ouvre le formulaire avec l'ISBN 9780000000002
```

### Scénario : un Open Library injoignable est annoncé à l'ISBN lookup

```gherkin
Given un bibliothécaire est connecté
And Open Library ne répond pas
When il fait l'ISBN lookup de 9780140328721
Then il voit « Open Library could not be reached. Try again in a moment. »
And le bouton « Fill in the details manually » est proposé
```

### Scénario : un livre qu'Open Library connaît sans couverture est enregistré sans couverture

```gherkin
Given un bibliothécaire est connecté
And Open Library connaît l'ISBN 9780140328721 mais n'a pas de couverture pour lui
When il en fait l'ISBN lookup
Then la zone de couverture affiche « No cover available »
When il enregistre le livre sans choisir de fichier
Then le livre est créé
And aucune couverture n'est enregistrée pour 9780140328721
```

### Scénario : un fichier choisi après l'ISBN lookup remplace la couverture Open Library

```gherkin
Given le mode démo n'est pas activé
And un bibliothécaire a fait l'ISBN lookup de 9780140328721, pour lequel Open Library a une couverture
When il clique sur « Change Cover », choisit un fichier JPEG et enregistre le livre
Then la couverture enregistrée pour 9780140328721 est l'image du fichier
```

### Scénario : un ISBN corrigé après l'ISBN lookup reçoit la couverture Open Library de son propre ISBN

```gherkin
Given un bibliothécaire a fait l'ISBN lookup de 9780140328721, pour lequel Open Library a une couverture
And Open Library a une autre couverture pour l'ISBN 9780747532699
When il remplace l'ISBN du formulaire par 9780747532699 et enregistre le livre sans choisir de fichier
Then la couverture enregistrée pour 9780747532699 est celle qu'Open Library a pour 9780747532699
And aucune couverture n'est enregistrée pour 9780140328721
```

### Scénario : un ISBN corrigé vers un ISBN sans couverture Open Library donne un livre sans couverture

```gherkin
Given un bibliothécaire a fait l'ISBN lookup de 9780140328721, pour lequel Open Library a une couverture
And Open Library n'a pas de couverture pour l'ISBN 9780747532699
When il remplace l'ISBN du formulaire par 9780747532699 et enregistre le livre sans choisir de fichier
Then le livre est créé
And aucune couverture n'est enregistrée pour 9780747532699 ni pour 9780140328721
```

### Scénario : un ISBN corrigé à la modification d'un livre est enregistré

```gherkin
Given un livre d'ISBN 9780140328721 est au catalogue
When un bibliothécaire ouvre sa modification, remplace l'ISBN par 9780747532699 et enregistre
Then le livre est enregistré sous l'ISBN 9780747532699
And il n'a plus l'ISBN 9780140328721
```

### Scénario : un livre saisi à la main ne reçoit pas la couverture Open Library de son ISBN

```gherkin
Given un bibliothécaire est connecté
And Open Library a une couverture pour l'ISBN 9780140328721
When il ouvre Add Book, choisit « Fill Form », saisit un livre d'ISBN 9780140328721 et l'enregistre sans choisir de fichier
Then le livre est créé
And aucune couverture n'est enregistrée pour 9780140328721
```

### Scénario : une couverture Open Library impossible à enregistrer laisse le livre créé, avec un avertissement

```gherkin
Given un bibliothécaire a fait l'ISBN lookup de 9780140328721
And l'image de couverture qu'Open Library fournit pour cet ISBN dépasse 2 Mo
When il enregistre le livre sans choisir de fichier
Then le livre est créé
And la fenêtre de confirmation affiche « The book was created, but its cover could not be saved. »
And aucune couverture n'est enregistrée pour 9780140328721
```

### Scénario : un élève ne peut pas faire d'ISBN lookup

```gherkin
Given un élève est connecté
When il demande au serveur l'ISBN lookup de 9780140328721
Then le serveur répond 403
And Open Library n'est pas interrogé
```

---

## Critères d'acceptation

- [x] Aucun code du front ne contient plus d'URL d'Open Library (`openlibrary.org`, `covers.openlibrary.org`)
- [x] L'adresse d'Open Library utilisée par le serveur est une propriété de configuration, que les tests pointent vers une simulation : aucun test, du backend ou de bout en bout, ne dépend de la disponibilité d'openlibrary.org
- [x] Le test existant « an ISBN unknown to Open Library offers to fill in the form by hand » (`catalog-polish.spec.js`) simule Open Library côté serveur, et non plus par `page.route` dans le navigateur
- [x] Les deux instances du harnais de bout en bout (normale et mode démo) utilisent la simulation d'Open Library
- [x] Les requêtes du serveur vers Open Library ont un délai d'attente ; un dépassement est traité comme « Open Library could not be reached »
- [x] Le nouvel endpoint (ou les nouveaux) est réservé à `LIBRARIAN` et `ADMIN` dans `SecurityConfig`, et a son fichier `.bru` dans `server/API/<Controller>/`
- [x] `POST /api/v1/covers` ne reçoit plus que des fichiers choisis par l'utilisateur : le front n'y envoie plus jamais l'image d'une couverture Open Library
- [x] Un ADR dans `docs/adr/` consigne la décision « le navigateur ne parle plus à Open Library » : le serveur fait l'ISBN lookup et récupère la couverture, pour savoir d'où vient une couverture ; rejetés, le `<img>` vers covers.openlibrary.org et le renvoi des octets par le navigateur
- [x] La modification d'un livre affiche et enregistre sa couverture comme avant (les tests existants qui la couvrent passent)
- [x] L'ISBN saisi dans le formulaire est celui qui est enregistré, à l'ajout comme à la modification ; l'autre ISBN du livre d'origine n'est gardé que si l'ISBN saisi est inchangé
- [x] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend lancé depuis `server/` (`./mvnw spring-boot:run`), **sans** le mode
démo ; `npm run dev` dans `web/` ; accès à internet (Open Library réel).
Les ISBN `9780140328721` et `9780747532699` ne sont pas dans le jeu de démo.

1. Se connecter avec `librarian@example.com` / `booksnap-librarian`.
2. Add Book → « Enter ISBN », saisir `9780140328721`, « Submit ISBN » → le
   formulaire affiche « Fantastic Mr. Fox », Roald Dahl, et la couverture.
3. Choisir une bibliothèque et une section, enregistrer → la fenêtre de
   confirmation n'affiche pas d'avertissement sur la couverture. Dans le
   catalogue, la ligne du livre montre la couverture.
4. Add Book → « Enter ISBN », saisir `9780000000002`, « Submit ISBN » →
   « No book with ISBN 9780000000002 was found on Open Library. » ; « Fill in the
   details manually » ouvre le formulaire avec cet ISBN.
5. Add Book → « Enter ISBN », saisir `9780140328721` de nouveau ; dans le
   formulaire, remplacer l'ISBN par `9780747532699`, enregistrer → dans le
   catalogue, ce livre montre la couverture de « Harry Potter and the
   Philosopher's Stone », pas celle de « Fantastic Mr. Fox ».
6. Add Book → « Fill Form », saisir un livre d'ISBN `9780140328721`, enregistrer
   → la ligne de ce livre montre la même couverture que celle de l'étape 3 (la
   couverture appartient à l'ISBN) ; la saisie à la main n'en a pas enregistré
   d'autre.
7. Ouvrir la modification du livre de l'étape 3 → la couverture est affichée ;
   « Change Cover », choisir un fichier JPEG, enregistrer → la ligne montre la
   nouvelle image.
8. Ouvrir de nouveau la modification de ce livre, remplacer l'ISBN par
   `9780000000002`, enregistrer, rouvrir la modification → le formulaire affiche
   l'ISBN `9780000000002`.

**Nettoyage** : `server/scripts/reset-dev-db.sh --yes` ; arrêter le backend lancé
pour la vérification.

---

## Points de vigilance

- **Ne pas renvoyer l'aperçu au serveur** — la tentation est de garder
  `uploadCover(url)` en remplaçant l'URL Open Library par celle de l'aperçu
  servi par le serveur : le front renverrait alors des octets, et US-04 ne
  pourrait plus distinguer une couverture Open Library d'un fichier.
- **`page.route` ne voit pas les appels du serveur** — un test de bout en bout
  qui simule Open Library dans le navigateur passera sans rien prouver, ou
  appellera le vrai Open Library depuis le backend du harnais. La simulation se
  fait côté serveur, pour les deux instances du harnais.
- **Le formulaire parle le format Open Library, y compris pour la
  modification** — `toFormFormat` convertit un livre enregistré vers ce format.
  Changer la forme de ce que le formulaire reçoit d'un ISBN lookup sans toucher
  à `toFormFormat` casse la modification d'un livre.
- **Une couverture introuvable n'est pas une erreur** — un livre qu'Open Library
  connaît sans couverture doit donner « No cover available » et un livre créé
  sans avertissement, pas « The book was created, but its cover could not be
  saved. ».
- **L'ISBN qui compte est celui de l'enregistrement** — le livre est enregistré
  sous `isbn13`, sinon `isbn10` (`getPrimaryIsbn`, `BookServiceImpl.primaryIsbn`),
  et pas forcément sous l'ISBN saisi pour la recherche.
- **Une erreur non gérée du client HTTP devient un 500 « Internal server
  error »** — `GlobalExceptionHandler` attrape `Exception`. Un Open Library
  injoignable doit produire la réponse que le front traduit en « Open Library
  could not be reached », pas un 500.
