# Le journal de cycle de vie est en ajout seul et sans clé étrangère

`lifecycle_event` (`V10`) consigne ce qui arrive à un livre et à une copie. Il est écrit par des triggers dans la transaction de l'opération, un trigger y refuse tout `UPDATE` et tout `DELETE`, et il ne porte aucune clé étrangère : une clé vers `book` ou `copy` détruirait le journal à la première suppression physique (`CASCADE`) ou la rendrait impossible (`NO ACTION`). C'est la source unique de l'historique et de l'analyse : un graphique est une requête d'agrégation sur cette table, sans stockage à part.

## Consequences

Les identifiants du journal sont des références mortes, assumées comme telles : n'y ajoutez jamais de clé étrangère « pour l'intégrité ». Les libellés (titre, section, niveau et maison de l'élève) y sont figés à la date de l'événement. Les tests d'intégration ne peuvent pas nettoyer derrière eux : ils tournent en `@Transactional`.
