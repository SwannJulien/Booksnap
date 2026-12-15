# Les statistiques comptent les emprunts des livres et des copies supprimés

Un emprunt a eu lieu, même si son livre ou sa copie a été supprimé depuis (`deleted_at`, [0001](0001-suppression-logique-des-livres-et-des-copies.md)). Les statistiques du tableau de bord le comptent donc : les grands lecteurs, les houses et les key stages comptent tous les emprunts de la période, et un livre garde dans ses totaux les emprunts de ses copies supprimées. Seul un livre supprimé n'est jamais *affiché* : il ne figure dans aucune liste de livres, pour ne pas réapparaître dans le catalogue.

Rejeté : filtrer `deleted_at` sur les emprunts, ce qui retirerait aux élèves des lectures qu'ils ont faites et fausserait la récompense des houses.

## Consequences

C'est une exception voulue à la règle « filtrer `deleted_at IS NULL` sur toute lecture de `book` ou `copy` » : une requête qui compte des emprunts sans afficher de livre ne filtre pas, et le dit en commentaire. Une requête qui affiche un livre filtre toujours le livre.
