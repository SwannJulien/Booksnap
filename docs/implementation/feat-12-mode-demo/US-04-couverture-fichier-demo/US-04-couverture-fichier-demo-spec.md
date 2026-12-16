# US-04 — En démo, une couverture ne vient que d'Open Library

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | approved 16/12/2026 |
| **Nature** | feature |
| **Dépend de** | [US-02](../US-02-comptes-demo-connexion/US-02-comptes-demo-connexion-spec.md) (le front connaît le mode démo), [US-06](../US-06-open-library-par-le-serveur/US-06-open-library-par-le-serveur-spec.md) (le serveur obtient lui-même la couverture Open Library) |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Oui, pour un client de l'API : `DELETE /api/v1/covers/{isbn}` disparaît dans tous les modes. Aucune action de l'interface ne l'appelait. Hors mode démo, l'interface ne change pas. |

---

## Story

**En tant que** visiteur de la démo
**je veux** ne pas trouver dans le catalogue une image choisie par un visiteur
précédent, tout en voyant que l'application permet de changer une couverture
**afin de** voir une démo propre, montrable par un recruteur à son équipe, et pas
un panneau d'affichage ouvert à tous.

---

## Contexte

### Le bouton « Change Cover »

`book-form-bks` sert à l'ajout (`web/src/views/add-book-view/add-book-view.js`)
et à la modification (`web/src/views/catalog-view/catalog-view.js:175`,
`mode="update"`). Il contient `cover-upload-bks` :

```js
// web/src/features/cover/cover-upload-bks/cover-upload-bks.js:35
  render() {
    return html`
      ${this._coverDisplayTpl()}
      <button-bks type="button" label="Change Cover" @click=${this._handleUploadClick}></button-bks>
      <input id="cover-upload" class="cover-input" type="file"
        accept="image/jpeg,image/jpg,.jpg,.jpeg" @change=${this._handleCoverChange} />
    `;
  }

  _handleUploadClick() {
    this.shadowRoot.getElementById('cover-upload').click();
  }
```

Le composant signale déjà une erreur par l'événement `cover-error` (fichier qui
n'est pas un JPEG) ; seul `add-book-view` l'écoute, `catalog-view` non.

### Après US-06

Le serveur fait l'[ISBN lookup](../../../GLOSSARY.md#catalogue) et enregistre
lui-même la couverture Open Library d'un livre ajouté par ISBN.
`POST /api/v1/covers` ne reçoit plus que des fichiers choisis par l'utilisateur.

### Les routes des couvertures

| Route | Qui | Appelée par |
|---|---|---|
| `GET /api/v1/covers/{isbn}` | tout compte connecté | le catalogue, les formulaires |
| `POST /api/v1/covers?isbn=` | `LIBRARIAN`, `ADMIN` | le front, pour un fichier choisi |
| `DELETE /api/v1/covers/{isbn}` | `LIBRARIAN`, `ADMIN` | **personne** : ni le front, ni les tests, ni le serveur ; seul `server/API/CoverController/deleteCover.bru` l'appelle |

Quand l'ISBN d'un livre change, `BookServiceImpl.followCover` déplace sa
couverture par `CoverService.moveCoverImage`, qui appelle
`CoverService.deleteCoverImage`. C'est la méthode du service, pas la route.

### Le refus d'US-03

En mode démo, une modification d'un compte de démo est refusée en **423** avec
« Demo accounts cannot be changed. » (`DemoAccountChangeRefusedException`,
`GlobalExceptionHandler.handleDemoAccountChangeRefused`), avant toute écriture.

### Lecture du mode démo

`getDemoMode()` (`web/src/api/demo.js`) est asynchrone. En cas d'échec,
`login-view` se comporte comme hors mode démo : « Without an answer the screen is
what it is outside demo mode: the form still works. »

### Une route sans méthode répond 500 aujourd'hui

`GlobalExceptionHandler.handleGeneralException` attrape `Exception` et répond
500 « Internal server error ». Aucun handler ne traite
`HttpRequestMethodNotSupportedException`.

---

## Décisions et non-objectifs

- **En mode démo, « Change Cover » reste affiché**, à l'ajout comme à la
  modification, pour que le visiteur voie que la fonctionnalité existe. Un clic
  n'ouvre pas de sélecteur de fichier et affiche « Covers cannot be changed in
  demo mode. » sous le bouton, dans la zone de couverture, au même endroit dans
  les deux formulaires. Rejeté : retirer le bouton en démo (version précédente
  de cette story), parce que le visiteur ne verrait pas que la fonctionnalité
  existe.
- **En mode démo, le serveur refuse `POST /api/v1/covers`** en 423, avec
  « Covers cannot be changed in demo mode. », avant toute écriture. C'est ce qui
  protège la démo ; le bouton n'est que l'interface du refus. Le front et le
  serveur disent le même texte.
- **La couverture Open Library d'un livre ajouté par ISBN reste enregistrée en
  démo**, par le chemin d'US-06 : c'est le parcours le plus visuel de la démo.
- **`DELETE /api/v1/covers/{isbn}` est supprimé, dans tous les modes**, avec son
  fichier Bruno. Personne ne l'appelle, et en démo il permettait de vider le
  catalogue de ses couvertures. La méthode `CoverService.deleteCoverImage` reste :
  la couverture suit toujours un changement d'ISBN. Rejetés : le garder et le
  refuser en démo (une règle pour une route sans usage) ; le supprimer dans une
  story à part (le trou restait ouvert en démo).
- **Un `DELETE` sur la route des couvertures répond 405**, pas 500. Sans
  correction de `GlobalExceptionHandler`, la route supprimée répondrait
  « Internal server error » et écrirait une erreur dans les logs.
- **Tant que le mode démo n'est pas connu, un clic sur « Change Cover » n'ouvre
  pas de sélecteur.** Si la lecture du mode échoue, le formulaire se comporte
  comme hors mode démo, comme l'écran de connexion d'US-02. En démo, le serveur
  refuse alors l'envoi, et le livre est enregistré avec l'avertissement de
  couverture habituel.
- **Le poids maximal d'une couverture ne change pas** : 2 Mo.
- Rejetés plus tôt et toujours rejetés : un quota de livres ou de couvertures
  créés (un seul abus bloquerait tous les visiteurs suivants) ; garder le choix
  de fichier avec un poids réduit (n'importe quelle image resterait visible).

**Hors de cette story** : toute protection de la démo autre que celle des
couvertures ; la modification d'un ISBN, qui déplace la couverture et reste
permise en démo (elle n'introduit aucune image).

---

## Scénarios

### Scénario : en mode démo, « Change Cover » du formulaire d'ajout affiche le refus au lieu d'ouvrir un sélecteur de fichier

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
When il ouvre Add Book, choisit « Fill Form » et clique sur « Change Cover »
Then aucun sélecteur de fichier ne s'ouvre
And la zone de couverture affiche « Covers cannot be changed in demo mode. »
And la zone de couverture affiche toujours « No cover available »
```

### Scénario : en mode démo, « Change Cover » du formulaire de modification affiche le refus au lieu d'ouvrir un sélecteur de fichier

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
And un livre du catalogue a une couverture
When il ouvre la modification de ce livre et clique sur « Change Cover »
Then aucun sélecteur de fichier ne s'ouvre
And la zone de couverture affiche « Covers cannot be changed in demo mode. »
And elle montre toujours la couverture du livre
```

### Scénario : en mode démo, le serveur refuse une couverture envoyée depuis un fichier

```gherkin
Given le mode démo est activé
And Demo Librarian est connecté
And l'ISBN 9780140328721 a une couverture enregistrée
When une image JPEG est envoyée à POST /api/v1/covers?isbn=9780140328721
Then le serveur répond 423 avec le message « Covers cannot be changed in demo mode. »
And la couverture enregistrée pour 9780140328721 n'a pas changé
```

### Scénario : en mode démo, un livre ajouté par ISBN lookup reçoit sa couverture Open Library

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
And Open Library a une couverture pour l'ISBN 9780140328721
When il fait l'ISBN lookup de 9780140328721 puis enregistre le livre
Then le formulaire affichait la couverture Open Library et le bouton « Change Cover »
And la ligne du livre dans le catalogue montre cette couverture
```

### Scénario : en mode démo, « Change Cover » n'ouvre pas de sélecteur tant que le mode n'est pas connu

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
And la réponse du serveur sur le mode démo n'est pas encore arrivée
When il ouvre Add Book, choisit « Fill Form » et clique sur « Change Cover »
Then aucun sélecteur de fichier ne s'ouvre
```

### Scénario : hors mode démo, « Change Cover » ouvre un sélecteur de fichier dans les deux formulaires

```gherkin
Given le mode démo n'est pas activé
And un bibliothécaire est connecté
When il clique sur « Change Cover » dans l'ajout d'un livre en saisie manuelle, puis dans la modification d'un livre
Then un sélecteur de fichier s'ouvre chaque fois
And « Covers cannot be changed in demo mode. » n'est jamais affiché
```

### Scénario : hors mode démo, le serveur accepte une couverture envoyée depuis un fichier

```gherkin
Given le mode démo n'est pas activé
And un bibliothécaire est connecté
When une image JPEG est envoyée à POST /api/v1/covers?isbn=9780140328721
Then le serveur répond 201
And la couverture enregistrée pour 9780140328721 est cette image
```

### Scénario : la suppression d'une couverture par l'API n'existe plus

```gherkin
Given un bibliothécaire est connecté, en mode démo comme hors mode démo
And l'ISBN 9780140328721 a une couverture enregistrée
When il envoie DELETE /api/v1/covers/9780140328721
Then le serveur répond 405
And la couverture de 9780140328721 est toujours enregistrée
```

### Scénario : en mode démo, la couverture d'un livre suit toujours un changement d'ISBN

```gherkin
Given le mode démo est activé
And Demo Librarian est connecté
And un livre d'ISBN 9780140328721, seul à porter cet ISBN, a une couverture
When il remplace l'ISBN du livre par 9780747532699 et enregistre
Then la couverture est enregistrée pour 9780747532699
And la ligne du livre dans le catalogue la montre toujours
```

---

## Critères d'acceptation

- [x] Le front lit le mode démo par la lecture livrée en US-02 ; aucun nouvel endpoint pour cela
- [x] En mode démo, le champ fichier n'est pas rendu : il n'est pas seulement caché par le style
- [x] Le refus de `POST /api/v1/covers` en démo a lieu avant toute écriture, et répond 423 avec le corps d'erreur habituel (`ApiError`), comme le refus d'US-03
- [x] `HttpRequestMethodNotSupportedException` a son handler dans `GlobalExceptionHandler` (405, sans trace dans le corps)
- [x] La route `DELETE /api/v1/covers/{isbn}`, sa règle dans `SecurityConfig` et `server/API/CoverController/deleteCover.bru` sont supprimées ; `CoverService.deleteCoverImage` reste
- [x] `server/API/CoverController/uploadCover.bru` mentionne le refus 423 en mode démo, et `folder.bru` ne liste plus `DELETE`
- [x] Les tests de bout en bout du mode démo tournent sur l'instance démo du harnais (`:5181`) et simulent Open Library côté serveur (US-06)
- [x] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend lancé depuis `server/` avec
`./mvnw spring-boot:run -Dspring-boot.run.arguments=--booksnap.demo.enabled=true` ;
`npm run dev` dans `web/` ; accès à internet (Open Library).

1. « Sign in as Librarian » → tableau de bord.
2. Add Book → « Fill Form », cliquer sur « Change Cover » → aucun sélecteur de
   fichier ; « Covers cannot be changed in demo mode. » sous le bouton.
3. « Enter ISBN », saisir `9780140328721`, « Submit ISBN » → le formulaire
   affiche la couverture Open Library et le bouton « Change Cover ».
4. Choisir une bibliothèque et une section, enregistrer → dans le catalogue, la
   ligne du livre montre la couverture.
5. Ouvrir la modification de ce livre, cliquer sur « Change Cover » → aucun
   sélecteur ; le message s'affiche et la couverture reste affichée.
6. Arrêter le backend, le relancer sans argument, se reconnecter avec
   `librarian@example.com` / `booksnap-librarian`, rouvrir la modification du
   livre, cliquer sur « Change Cover » → le sélecteur de fichier s'ouvre.

**Nettoyage** : `server/scripts/reset-dev-db.sh --yes` ; arrêter le backend lancé
pour la vérification.

---

## Points de vigilance

- **Ne pas croire que le bouton protège quoi que ce soit** — avec les
  identifiants publics de la démo, n'importe qui appelle `POST /api/v1/covers`
  directement. C'est le refus du serveur qui protège ; un test qui ne vérifie que
  le bouton ne prouve rien sur la démo.
- **Ne pas casser la couverture Open Library en démo** — refuser l'envoi par
  fichier ne doit pas toucher au chemin d'US-06. Le scénario « en mode démo, un
  livre ajouté par ISBN lookup reçoit sa couverture Open Library » le garde.
- **Ne pas supprimer `CoverService.deleteCoverImage`** avec la route : elle sert
  à `moveCoverImage` quand l'ISBN d'un livre change.
- **Le mode démo est lu de façon asynchrone** — un clic avant la réponse ne doit
  pas ouvrir le sélecteur en démo.
- **`catalog-view` n'écoute pas `cover-error`** — un message qui passerait par
  cet événement ne s'afficherait qu'à l'ajout. Le message est attendu au même
  endroit dans les deux formulaires.
- **Un refus en 403 serait remplacé par « You do not have permission to do
  that »** (`announceRefusal`, voir les dangers connus du README) : le refus est
  un 423.
- **Le helper `signIn` sans `exact` échoue sur l'instance démo** (NOTES.md,
  plan US-02) : se connecter par `{ name: 'Sign in', exact: true }` ou par
  « Sign in as Librarian ».
