# US-04 — Pas de couverture envoyée depuis un fichier en démo

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | draft |
| **Nature** | feature |
| **Dépend de** | [US-02](../US-02-comptes-demo-connexion/US-02-comptes-demo-connexion-spec.md) (le front connaît le mode démo) |
| **Bloque** | — |
| **Portée** | front |
| **Casse l'existant ?** | Non. Hors mode démo, le formulaire du livre garde « Change Cover ». |

---

## Story

**En tant que** visiteur de la démo
**je veux** ne pas trouver dans le catalogue une image choisie par un visiteur
précédent
**afin de** voir une démo propre, montrable par un recruteur à son équipe, et pas
un panneau d'affichage ouvert à tous.

---

## Contexte

### Le formulaire du livre et sa couverture

`book-form-bks` sert à l'ajout (`web/src/views/add-book-view/add-book-view.js`,
après une recherche par ISBN ou en saisie manuelle) et à la modification
(`web/src/views/catalog-view/catalog-view.js:175`, `mode="update"`). Il contient
`cover-upload-bks` :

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
```

L'image affichée est, dans l'ordre : le fichier choisi, sinon `coverUrl` (la
couverture Open Library trouvée par l'ISBN, ou celle du livre en modification),
sinon « No cover available ».

### La couverture Open Library passe par le navigateur

```js
// web/src/api/cover.js — uploadCover(coverSource, isbn)
  } else if (typeof coverSource === 'string') {
    // It's an external URL (OpenLibrary), fetch the bytes before uploading them
    const imageResponse = await fetch(coverSource);
    ...
    imageBlob = await imageResponse.blob();
  }
  const response = await apiFetch(`${API_BASE_URL}${API_ROUTES.COVERS}?isbn=...`, {
    method: 'POST', headers: { 'Content-Type': imageBlob.type || DEFAULT_COVER_TYPE }, body: imageBlob,
  });
```

`POST /api/v1/covers` reçoit des octets, limités à `booksnap.cover.max-size-bytes`
(2 Mo, `CoverServiceImpl`). Il ne peut pas savoir si ces octets viennent d'Open
Library ou d'un fichier du visiteur.

---

## Décisions et non-objectifs

- **En mode démo, le bouton « Change Cover » n'est pas affiché**, à l'ajout comme
  à la modification. La couverture Open Library d'un livre ajouté par ISBN reste
  enregistrée comme aujourd'hui : c'est le parcours le plus visuel de la démo.
- **Le serveur ne change pas.** C'est un garde-fou d'interface, pas une
  protection : avec les identifiants publics de la démo, un visiteur peut
  toujours envoyer une image de son choix en appelant `POST /api/v1/covers`
  lui-même. Elle reste visible jusqu'à la remise à zéro suivante. Choix assumé
  de l'utilisateur. Rejetés :
  - le serveur qui télécharge lui-même la couverture Open Library de l'ISBN
    (seule façon de garantir l'origine, mais un appel sortant et un chemin propre
    à la démo dans le back) ;
  - le serveur qui refuse tout envoi en démo (plus aucune couverture pour un
    livre ajouté) ;
  - un quota de livres ou de couvertures créés : commun à tous les visiteurs, un
    seul abus le viderait et bloquerait l'ajout de livres pour tous les suivants,
    sans empêcher l'envoi d'une seule image choquante ;
  - garder le choix de fichier avec un poids réduit : la fonctionnalité se
    montre, mais n'importe quelle image reste affichée jusqu'à une heure.
- **Le poids maximal d'une couverture ne change pas** : 2 Mo, déjà réglable par
  `booksnap.cover.max-size-bytes` si la démo veut l'abaisser.

**Hors de cette story** : toute vérification côté serveur de l'origine d'une
couverture ; la suppression d'une couverture (aucune action de l'interface ne le
propose aujourd'hui).

---

## Scénarios

### Scénario : en mode démo, le formulaire d'ajout d'un livre ne propose pas de choisir un fichier de couverture

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
When il ouvre l'ajout d'un livre et choisit la saisie manuelle
Then le formulaire n'affiche pas de bouton « Change Cover »
And la zone de couverture affiche « No cover available »
```

### Scénario : en mode démo, un livre ajouté par ISBN reçoit sa couverture Open Library

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
And Open Library connaît l'ISBN saisi et a une couverture pour lui
When il recherche ce livre par ISBN puis l'enregistre
Then le formulaire affichait la couverture Open Library, sans bouton « Change Cover »
And le livre apparaît dans le catalogue avec cette couverture
```

### Scénario : en mode démo, le formulaire de modification d'un livre ne propose pas de choisir un fichier de couverture

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
When il ouvre la modification d'un livre qui a une couverture
Then le formulaire affiche cette couverture
And il n'affiche pas de bouton « Change Cover »
```

### Scénario : hors mode démo, le formulaire du livre propose « Change Cover »

```gherkin
Given le mode démo n'est pas activé
And un bibliothécaire est connecté
When il ouvre l'ajout d'un livre en saisie manuelle, puis la modification d'un livre
Then les deux formulaires affichent le bouton « Change Cover »
```

---

## Critères d'acceptation

- [ ] Le front lit le mode démo par la lecture livrée en US-02 ; aucun nouvel endpoint
- [ ] En mode démo, le champ fichier n'est pas seulement caché par le style : il n'est pas rendu, et aucune couverture issue d'un fichier ne peut partir du formulaire
- [ ] Le test du scénario Open Library ne dépend pas de la disponibilité d'openlibrary.org : la réponse et l'image d'Open Library sont simulées dans le test
- [ ] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend lancé depuis `server/` avec
`./mvnw spring-boot:run -Dspring-boot.run.arguments=--booksnap.demo.enabled=true` ;
`npm run dev` dans `web/` ; accès à internet (Open Library).

1. « Sign in as Librarian » → tableau de bord.
2. Add Book, saisir l'ISBN `9780747532699` et rechercher → le formulaire affiche
   la couverture Open Library, sans bouton « Change Cover ».
3. Choisir une bibliothèque et une section, enregistrer → le livre est créé ; dans
   le catalogue, sa ligne montre la couverture.
4. Ouvrir la modification de ce livre → la couverture est affichée, pas de
   « Change Cover ».
5. Arrêter le backend, le relancer sans argument, se reconnecter avec
   `librarian@example.com` / `booksnap-librarian`, rouvrir la modification du
   livre → « Change Cover » est de retour.

**Nettoyage** : `server/scripts/reset-dev-db.sh --yes` ; arrêter le backend lancé
pour la vérification.

---

## Points de vigilance

- **Ne pas croire que le serveur est protégé** — retirer le bouton ne ferme pas
  `POST /api/v1/covers`. Un test ou un commentaire qui présenterait cette story
  comme un filtrage des couvertures serait faux ; la limite est écrite dans les
  décisions ci-dessus.
- **Ne pas casser l'envoi de la couverture Open Library** — il passe par le même
  composant et le même `POST` que le fichier : c'est le bouton et le champ
  fichier qu'on retire, pas l'enregistrement de la couverture.
- **Le mode démo est lu de façon asynchrone** — tant que la réponse n'est pas
  arrivée, le formulaire ne doit pas afficher brièvement « Change Cover » en
  mode démo.
