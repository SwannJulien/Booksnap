# La remise à zéro de la démo est une commande, pas une fonction de l'application

`server/scripts/reset-dev-db.sh` vide les données métier et recharge le jeu de démo. La démo publique le lance par une tâche planifiée de l'instance, qui redémarre aussi le backend (et vide ainsi les sessions).

Rejeté : un ordonnanceur dans le backend, actif en mode démo. Il aurait pu fermer les sessions et annoncer l'heure de la prochaine remise à zéro, mais un effacement complet des données aurait vécu dans le binaire que l'école fait tourner, protégé par une seule propriété (`booksnap.demo.enabled`).

## Consequences

Aucun endpoint ni aucune tâche planifiée du backend n'efface de données. Ce que l'application ne sait pas de la remise à zéro (son heure, notamment) doit lui être donné par l'instance.
