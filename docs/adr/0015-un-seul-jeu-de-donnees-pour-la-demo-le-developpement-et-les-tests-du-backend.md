# Un seul jeu de données pour la démo, le développement et les tests du backend

Le jeu de démo (`server/sql/demo.sql`, dates relatives au jour du chargement) est chargé sur la démo, sur la base de développement et, en CI, sous les tests du backend : ceux-ci tournent sur les mêmes données en local et en CI. Les tests de bout en bout gardent `seed.sql` et leurs comptes : leur harnais reconstruit sa propre base à chaque lancement, et leurs specs en dépendent.

Rejeté : un jeu propre à chaque usage, qui laissait les tests du backend passer sur des données faites à la main en local et échouer ailleurs.

## Consequences

Un test du backend ne suppose rien que le jeu de démo ne garantit pas, et se protège de ce qui varie avec le jour du chargement (période datée en 2054, autres élèves désactivés dans sa transaction). Changer le jeu de démo peut casser des tests du backend.
