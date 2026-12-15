# Une échéance est figée à sa création

Modifier une règle de prêt n'a d'effet que sur l'avenir : la `end_date` d'un emprunt est calculée une fois, à sa création, et la fenêtre de retrait d'une réservation une fois, à sa promotion. Un élève à qui l'on a annoncé « à rendre le 15 mars » ne doit pas changer de date parce qu'un administrateur a modifié un nombre entre-temps.

## Consequences

Toute durée future suit la même règle. L'expiration des réservations en attente, quand elle sera construite, portera une date `hold.expires_at` calculée à la création, et non un calcul depuis `created_date` au moment du passage de l'ordonnanceur : sinon, réduire la durée ferait expirer rétroactivement des réservations déjà posées.
