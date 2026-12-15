# Le compte et le moyen de preuve sont séparés

La ligne `users` est la personne ; les moyens de prouver qu'on est elle sont des lignes `auth_identity` rattachées (`local` avec un hash BCrypt, plus tard `microsoft` ou `google`), et un compte peut n'en avoir aucun : il est alors géré au comptoir. Tout ce qui suit l'authentification (rôle, emprunts, audit) ne dépend que de la ligne `users`, si bien que l'arrivée du SSO est un ajout et non une réécriture.

## Considered Options

- **Colonnes `password_hash` et `microsoft_sub` sur `users`** : plus simple au départ, mais chaque nouveau moyen de preuve devient une migration de `users` et un second chemin de code.

## Consequences

Passer du mot de passe au SSO change les lignes `auth_identity`, jamais le compte : l'historique de la personne reste sur une seule ligne `users`, à vie. Le rattachement d'une identité se fait par un geste explicite, jamais par correspondance d'adresse email.
