# US-01 — Voir l'état des lieux en arrivant

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Tableau de bord de la page d'accueil |
| **Statut** | approved 13/12/2026 |
| **Nature** | feature |
| **Dépend de** | — |
| **Bloque** | [US-02](../US-02-retards-a-traiter/US-02-retards-a-traiter-spec.md), [US-03](../US-03-livres-sur-une-periode/US-03-livres-sur-une-periode-spec.md) |
| **Portée** | back + front |
| **Casse l'existant ?** | Oui, pour le personnel : la page d'accueil n'affiche plus « Welcome to BookSnap » mais le tableau de bord. Rien ne change pour l'élève. |

---

## Story

**En tant que** bibliothécaire ou administrateur
**je veux** voir, dès la connexion, combien de copies possède la bibliothèque,
combien sont prêtées, combien d'emprunts sont en retard et où en sont les
réservations
**afin de** savoir en un coup d'œil où en est la bibliothèque, sans fouiller la
page Borrowings.

---

## Contexte

### La page d'accueil est vide, pour tous les rôles

```js
// web/src/views/home-view/home-view.js
render() {
  return html`
    <section>
      <h1>Welcome to BookSnap</h1>
    </section>
  `;
}
```

La route `/` est déclarée par `_protectedRoute(HOME_PATH, 'home-view')`
(`web/src/booksnap-app.js:80`). Elle exige une session mais aucun rôle : un
élève y arrive aussi après sa connexion. Le shell distingue déjà les rôles avec
`isStaff()` et `isAdmin()` (`web/src/auth-state.js:72-81`).

### Ce que comptent les cinq chiffres

| Chiffre | Source aujourd'hui |
|---|---|
| Copies possédées | `copy` : `status` parmi `available`, `borrowed`, `on_hold`, `lost`, `damaged`, `removed` (`server/.../copy/Status.java`) ; une copie supprimée garde son statut et a `deleted_at` renseigné (`Copy.java:50` : « a deleted copy stays 'available' ») |
| Copies en rayon | copies empruntables, non supprimées : `Status.isBorrowable()` → `this == available || this == damaged` |
| Emprunts en cours | `borrowing.status` dans `Status.ACTIVE = List.of(borrowed, overdue)` (`server/.../borrowing/Status.java`) |
| Emprunts en retard | `borrowing.status = overdue`, posé chaque nuit par `OverdueBorrowingScheduler.markOverdueBorrowings()` (cron `0 5 0 * * *`, et au démarrage) |
| Réservations en attente | `hold.status = pending` : « Queued: every copy of the book is out, no copy assigned yet » (`server/.../hold/Status.java`) |
| Réservations prêtes à retirer | `hold.status = active` : « A copy has been set aside, waiting to be collected by end_date » |

Un emprunt n'a pas de bibliothèque à lui : il appartient à celle de sa copie
(`borrowing.copy_id` → `copy.library_id`). Une réservation porte sa
bibliothèque (`Hold.java:35`, `@JoinColumn(name = "library_id", nullable = false)`).

### La liste des bibliothèques est déjà servie au personnel

`GET /api/v1/libraries` est ouvert à `LIBRARIAN` et `ADMIN`
(`SecurityConfig.java:220`). Les fixtures créent `Preschool` (id 1) et
`Primary`, et toutes les copies des fixtures sont dans `Preschool`
(`server/sql/seed.sql`).

### Aucune statistique n'existe

Aucun endpoint ne renvoie de comptage agrégé d'emprunts, de copies ou de
réservations par bibliothèque. Les seuls comptages sont ceux qui servent les
règles de prêt (`CopyRepository.countByBookIdAndLibraryIdAndStatusAndDeletedAtIsNull`,
`HoldRepository.countByBookIdAndLibraryIdAndStatus`…), propres à un livre.

Règles : `ApiAuthorizationMatrixTest` (rôles ; la portée par bibliothèque
n'existe pas encore) ; `.claude/CLAUDE.md`, « Copy status is owned by database
triggers ».

---

## Décisions et non-objectifs

Les décisions valables pour toute la feature sont dans le
[README](../README.md#décisions-valables-pour-toute-la-feature) : tableau de bord
réservé au personnel, sélecteur de bibliothèque et son « All libraries »,
définition des copies possédées.

- **Cinq cartes** : Copies, On loan now, Overdue, Holds in queue, Ready for
  pickup. Les deux cartes de réservations sont gardées parce que « Ready for
  pickup » est un travail du jour pour le bibliothécaire.
- **« On the shelf » compte les copies empruntables tout de suite** : `available`
  et `damaged`, comme `Status.isBorrowable()`, pour que le chiffre corresponde à
  ce que le comptoir accepte de prêter. Une copie `on_hold` est mise de côté pour
  un élève ; elle n'est pas en rayon. Rejeté : `available` seule, qui ferait
  diverger le chiffre des prêts réellement possibles.
- **Un seul sous-titre** : « N on the shelf » sous Copies. Les sous-titres de la
  maquette (« of 1,412 copies », « oldest: 23 days late », « waiting for a copy »,
  « 1 expires tomorrow ») sont abandonnés.
- **Le retard est lu dans `borrowing.status`**, pas recalculé depuis la date
  d'échéance, pour que la carte Overdue et le filtre « Late » de Borrowings
  comptent la même chose.
- **Ordre du sélecteur** : « All libraries », puis les bibliothèques dans l'ordre
  de leur nom.
- **Modifié au walkthrough (2026-12-14)** : le chiffre de la carte « Overdue »
  passe en rouge dès qu'au moins un emprunt est en retard — « I was expecting to
  see some red color on the Overdue card when there are overdues ». Un seul
  rouge, celui des retards de Borrowings (`--clr-warning`), sans gradation selon
  l'ancienneté, qui reste hors périmètre.
- **Confirmé à la relecture (2026-12-13)** : si les données ne peuvent pas être chargées, la page
  affiche « Could not load the overview. Try again later. » à la place des
  cartes.

**Hors périmètre de cette story** : la liste des retards (US-02) ; tout ce qui
dépend d'une période (US-03, US-04) ; la mise à jour automatique des chiffres
sans recharger la page.

---

## Scénarios

### Scénario : un bibliothécaire arrive sur le tableau de bord

```gherkin
Given Bob, bibliothécaire, n'est pas connecté
When il se connecte
Then la page d'accueil a pour titre « Library overview »
And elle affiche un sélecteur « Library » positionné sur « All libraries »
And elle affiche cinq cartes intitulées « Copies », « On loan now », « Overdue », « Holds in queue » et « Ready for pickup »
And elle n'affiche pas « Welcome to BookSnap »
```

### Scénario : un administrateur voit le même tableau de bord

```gherkin
Given Alice, administratrice, est connectée
When elle ouvre la page d'accueil
Then la page a pour titre « Library overview » et affiche les cinq cartes
```

### Scénario : un élève garde l'écran d'accueil actuel

```gherkin
Given Clara, élève, est connectée
When elle ouvre la page d'accueil
Then la page affiche « Welcome to BookSnap »
And elle n'affiche ni le titre « Library overview », ni le sélecteur « Library », ni aucune carte
```

### Scénario : les données du tableau de bord sont refusées à un élève

```gherkin
Given Clara, élève, est connectée
When elle demande les chiffres du tableau de bord à l'API
Then la réponse est 403
```

### Scénario : les données du tableau de bord sont refusées sans session

```gherkin
Given aucune session
When on demande les chiffres du tableau de bord à l'API
Then la réponse est 401
```

### Scénario : « Copies » ne compte que les copies possédées, et « on the shelf » que celles empruntables

```gherkin
Given la bibliothèque Primary a 7 copies : 2 available, 1 borrowed, 1 on_hold, 1 damaged, 1 lost, 1 removed
And une 8e copie de Primary, available, a été supprimée
When Bob choisit « Primary » dans le sélecteur
Then la carte « Copies » affiche 5
And son sous-titre est « 3 on the shelf »
```

### Scénario : « On loan now » compte les emprunts en cours, à l'heure comme en retard

```gherkin
Given Primary a 2 emprunts borrowed, 1 emprunt overdue, 3 emprunts returned et 1 emprunt lost
When Bob choisit « Primary »
Then la carte « On loan now » affiche 3
```

### Scénario : « Overdue » ne compte que les emprunts en retard

```gherkin
Given Primary a 2 emprunts borrowed et 1 emprunt overdue
And l'un des emprunts borrowed arrive à échéance aujourd'hui
When Bob choisit « Primary »
Then la carte « Overdue » affiche 1
```

### Scénario : la carte « Overdue » passe au rouge quand il y a des retards

```gherkin
Given Primary a 1 emprunt overdue
And Preschool n'a aucun emprunt overdue
When Bob choisit « Primary »
Then le chiffre de la carte « Overdue » est affiché en rouge
When Bob choisit « Preschool »
Then le chiffre de la carte « Overdue » a la même couleur que celui des autres cartes
```

### Scénario : les cartes de réservations comptent les réservations en attente et prêtes à retirer

```gherkin
Given Primary a 2 réservations pending, 1 active, 1 expired, 1 fulfilled et 1 cancelled
When Bob choisit « Primary »
Then la carte « Holds in queue » affiche 2
And la carte « Ready for pickup » affiche 1
```

### Scénario : le sélecteur propose toutes les bibliothèques après « All libraries »

```gherkin
Given les bibliothèques Preschool et Primary
When Bob ouvre le sélecteur « Library »
Then il propose, dans cet ordre, « All libraries », « Preschool », « Primary »
```

### Scénario : choisir une bibliothèque n'affiche que ses chiffres

```gherkin
Given Preschool a 1 emprunt en cours et 1 réservation pending
And Primary a 2 emprunts en cours et aucune réservation
When Bob choisit « Preschool »
Then la carte « On loan now » affiche 1
And la carte « Holds in queue » affiche 1
When Bob choisit « Primary »
Then la carte « On loan now » affiche 2
And la carte « Holds in queue » affiche 0
```

### Scénario : « All libraries » additionne toutes les bibliothèques

```gherkin
Given Preschool a 1 emprunt en cours et Primary en a 2
When Bob laisse le sélecteur sur « All libraries »
Then la carte « On loan now » affiche 3
```

### Scénario : une bibliothèque sans activité affiche des zéros

```gherkin
Given une bibliothèque « Annex » vient d'être créée, sans copie, sans emprunt et sans réservation
When Bob choisit « Annex »
Then les cartes « Copies », « On loan now », « Overdue », « Holds in queue » et « Ready for pickup » affichent toutes 0
And le sous-titre de « Copies » est « 0 on the shelf »
```

### Scénario : le choix de bibliothèque n'est pas mémorisé

```gherkin
Given Bob a choisi « Primary »
When il recharge la page d'accueil
Then le sélecteur est sur « All libraries »
```

### Scénario : les chiffres ne peuvent pas être chargés

```gherkin
Given le serveur répond par une erreur à la demande des chiffres du tableau de bord
When Bob ouvre la page d'accueil
Then la page affiche « Could not load the overview. Try again later. »
And elle n'affiche aucune carte
```

---

## Critères d'acceptation

- [x] Chaque scénario a un test automatisé nommé `US-01: <titre du scénario en anglais>`
- [x] La suite complète passe (`./mvnw -q test` depuis `server/`)
- [x] `npm run lint` dans `web/` ne signale aucune nouvelle erreur
- [x] Le nouvel endpoint a son fichier `.bru` dans `server/API/<Controller>/`
- [x] L'accès au nouvel endpoint est déclaré dans `SecurityConfig` (`LIBRARIAN`,
      `ADMIN`), comme les autres règles d'accès, et figure dans
      `ApiAuthorizationMatrixTest`
- [x] La bibliothèque est passée en paramètre de lecture optionnel ; son absence
      signifie toutes les bibliothèques. Une bibliothèque inconnue renvoie 404,
      comme ailleurs (`LibraryNotFoundException`)
- [x] Aucune migration ; le backend démarre avec `ddl-auto=validate`
- [x] Le composant suit les conventions du frontend : vue dans
      `web/src/views/home-view/`, appels d'API dans `web/src/api/*.js`, styles
      dans un `-styles.js` voisin
- [x] Les commentaires du code sont en anglais et limités à ce que le code ne dit
      pas (`.claude/CLAUDE.md`)

---

## Vérification de bout en bout

**Préparation** : voir la [préparation commune](../README.md#préparation-commune-aux-vérifications).
Sur `booksnap_e2e`, avec un backend et un frontend pointés dessus. Toutes les
copies des fixtures sont dans `Preschool`.

1. Se connecter comme Bob (bibliothécaire) → la page d'accueil s'intitule
   « Library overview », le sélecteur est sur « All libraries », et cinq cartes
   s'affichent. « Copies » vaut le nombre de copies des fixtures, et son
   sous-titre est le même nombre suivi de « on the shelf ». Les quatre autres
   cartes valent 0, et le 0 de « Overdue » n'est pas en rouge.
2. Prêter à Clara l'unique copie de « Harry Potter » (`FIC-ROW`), puis, depuis
   cette copie dans le catalogue, poser une réservation pour Daniel Smith →
   revenir à l'accueil : « On loan now » vaut 1, « Holds in queue » vaut 1, et
   « on the shelf » a baissé de 1 tandis que « Copies » n'a pas bougé.
3. Choisir « Primary » → toutes les cartes valent 0 et « 0 on the shelf »
   s'affiche. Choisir « Preschool » → les chiffres de l'étape 2 reviennent.
4. Dans le shell de la base, reculer la date d'échéance de l'emprunt de Clara à
   hier, puis redémarrer le backend. Recharger l'accueil → « Overdue » vaut 1,
   affiché en rouge, et « On loan now » vaut toujours 1.
5. Recharger après avoir choisi « Preschool » → le sélecteur est revenu sur
   « All libraries ».
6. Se déconnecter et se connecter comme Clara → l'accueil affiche « Welcome to
   BookSnap », sans carte ni sélecteur.

**Nettoyage** : rien ; `booksnap_e2e` est reconstruite à chaque exécution.

---

## Points de vigilance

- **Ne pas compter les copies supprimées** : une copie supprimée garde le statut
  qu'elle avait, souvent `available` (`Copy.java:50`). Un comptage par statut qui
  oublie `deleted_at IS NULL` gonfle « Copies » et « on the shelf ».
- **Ne pas déduire « On loan now » de `copy.status = borrowed`** : le statut de
  la copie appartient aux triggers et suit l'emprunt. Le chiffre demandé est un
  nombre d'emprunts en cours, qui se lit dans `borrowing`.
- **Ne pas filtrer les réservations par la bibliothèque de leur copie** : une
  réservation `pending` n'a pas de copie (`hold.copy_id` nul). Sa bibliothèque
  est `hold.library_id`.
- **Le passage en retard attend le job ou un redémarrage** : un emprunt dont
  l'échéance vient d'être reculée reste `borrowed` jusqu'au prochain passage de
  `OverdueBorrowingScheduler`. Un test qui recule une date doit poser le statut
  lui-même, ou déclencher le job.
- **Le style du sélecteur et `sharedStyles`** : si le sélecteur reçoit un style propre,
  un simple sélecteur `select` est écrasé par `sharedStyles` placé en dernier
  (`.claude/CLAUDE.md`, « Frontend conventions »).
