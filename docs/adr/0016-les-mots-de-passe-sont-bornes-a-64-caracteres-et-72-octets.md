# Un nouveau mot de passe fait au plus 64 caractères et 72 octets ; la connexion accepte jusqu'à 72 octets

bcrypt ne prend que les 72 premiers octets d'un mot de passe, et Spring Security refuse au-delà. Un nouveau mot de passe est donc borné à 64 caractères — la règle qu'un utilisateur comprend — et à 72 octets en UTF-8 (`PasswordPolicy`). À la connexion et pour le mot de passe actuel d'un changement, le seuil est 72 octets, pas 64 caractères : au-delà, la réponse est celle d'un mauvais identifiant.

Rejetés : appliquer 64 caractères partout (un compte existant dont le mot de passe compte 65 à 72 caractères ne pourrait plus se connecter, et les hash ne disent pas lesquels) ; une limite en octets seule (incompréhensible) ; un autre hachage pour aller au-delà (les mots de passe existants exigeraient une migration de leur hash).

## Consequences

Les deux seuils ne doivent pas être « unifiés ». Le contrôle des octets se fait côté serveur, avant que le mot de passe n'atteigne l'encodeur.
