# Un emprunt est attribué à la house et au key stage actuels de l'élève

`borrowing` ne garde ni la house ni le key stage de l'élève au jour de l'emprunt. Les classements par house et par key stage attribuent donc chaque emprunt à la house et au key stage *actuels* de l'élève : un élève qui change de house, ou qui passe au key stage suivant, emporte ses emprunts passés.

Rejeté : enregistrer la house et le key stage sur chaque emprunt. Il faudrait une migration et une écriture de plus à chaque prêt, et rien ne permettrait de reconstituer ces valeurs pour les emprunts déjà faits.

## Consequences

Un classement par house sur l'année scolaire n'est juste que si les houses ne changent pas en cours d'année. Si l'école en a besoin, ajouter les deux colonnes à `borrowing` ne vaudra que pour les emprunts à venir.
