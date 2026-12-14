# Tableau de bord de la page d'accueil

Aujourd'hui, la page d'accueil, premier écran après la connexion, n'affiche que
« Welcome to BookSnap ». Pour savoir où en est sa bibliothèque, le personnel doit
fouiller la page Borrowings, et aucune statistique n'est calculée nulle part. Une
fois la feature livrée, un bibliothécaire ou un administrateur arrive sur un
**tableau de bord** qui montre :

- l'état présent : les copies possédées, les emprunts en cours, les emprunts en
  retard, les réservations en attente et celles prêtes à retirer ;
- les dix emprunts en retard les plus anciens, avec l'élève concerné ;
- sur une période (la semaine, le mois, le trimestre ou l'année scolaire en
  cours), les livres les plus et les moins empruntés, les grands lecteurs, et le
  classement des houses et des key stages.

L'élève garde l'écran actuel.

Point de départ visuel : la maquette **A · Overview** du canvas
[BookSnap – 3 propositions de page d'accueil](https://claude.ai/artifact/Tp55b3VFoemmXSFd9h5DY8),
choisie le 2026-12-11. Les specs priment sur la maquette là où elles diffèrent.

Voir le glossaire : [Dashboard, Statistics period, School year, Overdue loan,
Loan in progress, Hold, Copy, Library, House, Key stage, Student, Staff
member](../../GLOSSARY.md).

## Pourquoi maintenant

La [feuille de route](../../ROADMAP.md) relève que la page d'accueil est vide
alors que c'est le premier écran après la connexion. Le bibliothécaire a besoin
de deux choses en arrivant : savoir qui n'a pas rapporté son livre à temps, et,
sur une période, ce qui est lu et par qui. C'est ce qui lui permet de relancer
les élèves, de mettre en avant ou de désherber les livres délaissés, et de
récompenser les houses qui lisent le plus.

---

## Décisions valables pour toute la feature

- **Le tableau de bord est réservé au personnel** (`LIBRARIAN`, `ADMIN`). Il
  montre nommément des élèves et leurs retards. L'élève qui se connecte voit
  toujours « Welcome to BookSnap », et les données du tableau de bord lui sont
  refusées (403). Rejeté : un accueil propre à l'élève (ses emprunts, ses
  retards), qui est une autre fonctionnalité, non demandée.
- **Un sélecteur de bibliothèque filtre toute la page**, avec « All libraries »
  par défaut. Un emprunt appartient à la bibliothèque de sa copie ; une
  réservation, à sa propre bibliothèque (`hold.library_id`). Ce sélecteur
  n'existe que parce que le rattachement du personnel aux bibliothèques
  (`librarian_library`, [backlog](../../BACKLOG.md#rattachements-et-portée))
  n'est pas construit : tout le personnel voit aujourd'hui toutes les
  bibliothèques. Il **devra disparaître** avec ce rattachement
  ([backlog, « Rattachements et portée »](../../BACKLOG.md#rattachements-et-portée)).
  Rejetés : aucun sélecteur (classements de Preschool et Primary mélangés en
  permanence), et un sélecteur sans « All libraries » (choix arbitraire de la
  première bibliothèque).
- **Le choix de bibliothèque n'est pas mémorisé** : chaque ouverture de l'accueil
  repart sur « All libraries ».
- **Les compteurs et les retards décrivent le présent ; seules les statistiques
  dépendent de la période.**
- **Les périodes sont calendaires et courent jusqu'à aujourd'hui** : la semaine
  depuis lundi, le mois depuis le 1er, le trimestre civil (janvier–mars,
  avril–juin, juillet–septembre, octobre–décembre) et l'année scolaire depuis le
  1er septembre. Rejetés : les fenêtres glissantes (7 jours, 30 jours…), dont
  « l'année » chevauche deux années scolaires et fausse la récompense des houses,
  et les vrais trimestres scolaires, qui demandent une configuration. Les dates
  de l'année scolaire deviendront configurables par l'administrateur
  ([backlog, « Dates de l'année scolaire »](../../BACKLOG.md#dates-de-lannée-scolaire)).
- **Un emprunt compte dans la période où il a commencé** (sa date de début), qu'il
  soit en cours, rendu, en retard ou perdu : un emprunt perdu a eu lieu.
- **Les emprunts du personnel** comptent dans les compteurs, les retards et les
  statistiques de livres, car ce sont des emprunts. Ils ne comptent **pas** dans
  les grands lecteurs, les houses ni les key stages, qui ne concernent que les
  élèves.
- **« Les livres de la bibliothèque » et « les copies de la bibliothèque »**
  désignent les copies **possédées** : ni supprimées (`deleted_at`), ni `lost`,
  ni `removed`.

**Hors périmètre de la feature** :

- la courbe des emprunts dans le temps (maquette C) ;
- le regroupement des retards par gravité et tout code couleur selon l'ancienneté
  du retard (maquette B) ;
- un accueil pour l'élève ;
- les vrais trimestres scolaires et la configuration des dates de l'année
  scolaire (au backlog) ;
- la portée réelle par bibliothécaire (au backlog) ;
- un filtre par bibliothèque dans la page Borrowings.

---

## User stories

L'ordre est l'ordre d'implémentation recommandé. Chaque story est vérifiable de
bout en bout seule et livrable sans la suivante ; sa section **Vérification de
bout en bout** décrit le parcours exact.

| # | Titre | Nature | Portée | Dépend de |
|---|---|---|---|---|
| [US-01](US-01-etat-des-lieux/US-01-etat-des-lieux-spec.md) | Voir l'état des lieux en arrivant | feature | back + front | — |
| [US-02](US-02-retards-a-traiter/US-02-retards-a-traiter-spec.md) | Voir qui est en retard | feature | back + front | US-01 |
| [US-03](US-03-livres-sur-une-periode/US-03-livres-sur-une-periode-spec.md) | Voir les livres les plus et les moins empruntés sur une période | feature | back + front | US-01 |
| [US-04](US-04-lecteurs-houses-key-stages/US-04-lecteurs-houses-key-stages-spec.md) | Voir les grands lecteurs, les houses et les key stages sur une période | feature | back + front | US-03 |

Aucune migration n'est prévue : tout se calcule depuis `borrowing`, `copy`,
`hold`, `book` et `users`. Si le plan en trouve une nécessaire (un index, par
exemple), c'est une nouvelle `V<n>__….sql`.

---

## Préparation commune aux vérifications

- **Base** : `docker compose up -d db`.
- **Comptes** : le harnais de bout en bout fournit sur la base jetable
  `booksnap_e2e` l'admin `alice.martin@example.com`, le bibliothécaire
  `bob.johnson@example.com` et l'élève `clara.dupont@example.com`, avec le mot de
  passe de `web/test/e2e/support/accounts.js`.
- **Parcours manuel** : sur `booksnap_e2e`, avec un backend et un frontend
  pointés dessus
  ([guide technique](../../GUIDE-TECHNIQUE.md#environnement-des-vérifications-de-bout-en-bout)).
  Les emprunts laissent des lignes définitives dans `lifecycle_event` ; la base
  de développement n'est pas le bon endroit.
- **Les fixtures n'ont aucun emprunt ni aucune réservation**, et toutes leurs
  copies sont dans `Preschool` (`server/sql/seed.sql`). Chaque parcours crée ses
  emprunts par l'application (page de la copie ou scan), puis, pour simuler le
  passé, recule leurs dates dans le shell de la base (`borrowing.start_date`,
  `borrowing.end_date`). Le passage en retard se fait au démarrage du backend
  (`OverdueBorrowingScheduler`, aussi déclenché par `ApplicationReadyEvent`) : il
  faut redémarrer le backend après avoir reculé une date d'échéance.
- **Nettoyage** : rien sur `booksnap_e2e`, reconstruite à chaque exécution.

---

## Points de vigilance connus

- **Le statut `overdue` est posé par un job nocturne**, pas calculé à la lecture
  (`OverdueBorrowingScheduler`, cron `0 5 0 * * *`). Le tableau de bord lit ce
  statut, comme le filtre « Late » de Borrowings. Ne pas recalculer le retard à
  partir de `end_date`, sous peine de deux définitions du retard.
- **Les fixtures donnent une house et un key stage au personnel** (Alice et Bob,
  `server/sql/seed.sql`), malgré le commentaire « Staff have no house, key stage
  or parent email ». L'exclusion du personnel des classements d'élèves doit
  passer par le rôle, pas par l'absence de house.
- **`lifecycle_event` est en ajout seul** : les tests d'intégration qui créent
  des emprunts doivent annuler leurs écritures.
- **Les dates dépendent du jour du test** : semaine, mois, trimestre et année
  scolaire se calculent depuis aujourd'hui. Un test qui dépend du jour où il
  tourne passe un lundi et échoue un mardi, ou passe en décembre et échoue le
  1er septembre.
