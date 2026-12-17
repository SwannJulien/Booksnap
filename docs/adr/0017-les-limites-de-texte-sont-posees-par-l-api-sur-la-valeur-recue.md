# Les limites de longueur des textes sont posées par l'API, sur la valeur reçue

Aucun texte reçu ne dépasse sa limite, même là où la base n'en a pas : l'API refuse en 400, avec un message par champ, et les formulaires empêchent de dépasser (`maxlength`). La longueur se compte sur la valeur reçue, avant tout `trim()`. Dans `CreateUserRequest` et `UpdateUserRequest`, qui nettoient leurs champs, `email`, `house` et `parentEmail` gardent donc la valeur reçue (jugée par `@Size`), et leurs getters `getEmail()`, `getHouse()`, `getParentEmail()` rendent la valeur nettoyée, jugée pour le format et enregistrée. Les paramètres de recherche (`q`, `genres`, `fields`) sont contrôlés dans le code, à 255 caractères.

Rejetés : des limites en base seulement (une valeur trop longue y donne un 500) ; compter après le `trim()` (l'API accepterait plus que ce qu'elle annonce) ; couper une recherche trop longue au lieu de la refuser.

## Consequences

Un lecteur de ces requêtes lit les getters : `request.email()` est la valeur brute, et l'enregistrer donne un 500 sur un email entouré d'espaces. Le prénom et le nom restent comptés après le `trim()`.
