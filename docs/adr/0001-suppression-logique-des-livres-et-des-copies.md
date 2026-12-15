# Suppression logique des livres et des copies

Supprimer un livre ou une copie horodate `deleted_at` au lieu de détruire la ligne (`V9`) : la suppression physique détruisait l'historique d'emprunt en cascade (`copy.book_id ON DELETE CASCADE`) ou échouait sur une clé étrangère, selon les données. Le filtre `deleted_at IS NULL` est écrit requête par requête, et non déclaré une fois sur l'entité avec `@SQLRestriction`, parce que l'archive doit lire exactement les lignes que ce filtre exclut.

## Considered Options

- **`@SQLRestriction` sur `Book` et `Copy`** : aucune requête ne pourrait oublier le filtre, mais l'archive et l'historique ne pourraient plus lire les lignes supprimées sans contourner l'entité.
- **Suppression physique avec garde-fous** : un emprunt vieux de trois ans aurait continué de bloquer, ou de disparaître, selon la clé étrangère.

## Consequences

Une requête qui oublie le filtre n'échoue pas : elle fait réapparaître un livre supprimé. `deleted_at` et `copy.status` sont deux axes indépendants : une copie supprimée reste `available`, et c'est la lecture filtrée qui refuse de la prêter. Plus aucune clé étrangère ne protège un emprunt ancien par accident ; c'est pourquoi la suppression est réservée à l'administrateur.
