# Les règles de prêt sont propres à chaque bibliothèque

Chaque bibliothèque a sa propre durée de prêt et sa propre fenêtre de retrait (`library.borrowing_duration_days`, `library.pickup_window_days`, `V12`), et il n'existe aucune valeur pour toute l'école : Preschool et Primary n'ont pas les mêmes besoins, et chaque bibliothèque se configure comme elle l'entend. La bibliothèque qui fait foi se déduit côté serveur, jamais du client : ce qui concerne un document suit la bibliothèque du document (la copie empruntée, la copie mise de côté), ce qui concernera une personne suivra la bibliothèque de la personne.

## Considered Options

- **Défaut global + surcharge par bibliothèque** : la décision initiale de la conception multi-utilisateur, remplacée par FEAT08. Deux niveaux de résolution pour une école de deux ou trois sites, et une question « d'où vient cette valeur » à chaque lecture.
- **Le bibliothécaire modifie les règles de ses bibliothèques** : écarté, seul l'administrateur les modifie.
