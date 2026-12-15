# Un compte n'est jamais supprimé, sauf s'il n'a jamais servi

Un compte qui a servi se désactive (`users.is_active = false`) et n'est jamais supprimé : `borrowing.user_id` est `ON DELETE CASCADE` alors que `hold.user_id` et `notification.user_id` ne le sont pas. Une suppression détruirait donc silencieusement tout l'historique d'emprunts, ou échouerait si le compte a une réservation, selon ses données. Seul le compte qui n'a jamais servi (jamais connecté, aucun emprunt, réservation ni notification) peut être supprimé, par l'administrateur, avec un contrôle refait dans la transaction de la suppression.

## Considered Options

- **Corriger les cascades par une migration** : la suppression deviendrait prévisible, mais elle détruirait toujours l'historique de prêt d'un élève, qui doit survivre au compte.
- **Créer un second compte quand l'adresse change** (passage à une adresse de l'école) : l'historique serait coupé en deux et un livre en cours resterait sur un compte désactivé. On change l'identité rattachée au compte, jamais le compte (voir [0007](0007-le-compte-et-le-moyen-de-preuve-sont-separes.md)).
