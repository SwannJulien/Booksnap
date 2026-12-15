# Les colonnes d'audit enregistrent un email, jamais une clé étrangère

`created_by` et `last_modified_by` enregistrent l'adresse email de la personne connectée, `system` sans session (ordonnanceur, amorçage), et ne sont jamais des clés étrangères vers `users`. Ces colonnes servent à remonter une trace depuis `psql`, où un email se lit sans jointure ; elles disent qui écrivait au moment de l'écriture, pas quel compte existe aujourd'hui.

## Considered Options

- **Identifiant numérique, clé étrangère vers `users`** : stable si l'adresse change, mais illisible sans jointure, sensible à l'état du compte, et la conversion serait à sens unique (`system`, `NULL` et les adresses disparues ne deviennent pas des `bigint`).

## Consequences

Une adresse corrigée laisse les anciennes lignes à l'ancien nom, et c'est voulu. L'appelant anonyme de Spring Security est enregistré `system`, jamais `anonymousUser`.
