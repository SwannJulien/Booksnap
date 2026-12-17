# feat-12 — Mode démo

La démo publique de BookSnap est une instance partagée par des inconnus, des
recruteurs surtout. Une fois cette feature livrée, un visiteur ouvre la démo,
trouve sur l'écran de connexion un compte administrateur et un compte
bibliothécaire, se connecte en un clic et découvre **une bibliothèque en
activité**, quel que soit le jour : emprunts en retard, réservations dont la
fenêtre de retrait se termine, copies abîmées et perdues, archive, historique et
statistiques remplis. Il peut tout essayer. Le visiteur précédent n'a pu ni lui
fermer la démo (les comptes de démo ne se modifient pas), ni lui laisser une
image de son choix : en démo, une couverture ne vient que d'Open Library, que
le serveur interroge lui-même. Une commande remet la base à zéro avec ce jeu de
données ; le développement et les tests du backend, en local comme en CI,
utilisent ce même jeu.

## Pourquoi maintenant

C'est ce qui bloque la mise en ligne publique ([ROADMAP](../../ROADMAP.md),
J2) : sans comptes protégés, le premier visiteur qui change le mot de passe de
l'administrateur ferme la démo aux suivants. La réinitialisation planifiée de
feat-13 (J3 + J4) rejoue le jeu de données livré ici.

---

## Décisions qui valent pour toute la feature

- **La remise à zéro est une commande, pas une fonction de l'application.**
  feat-12 livre la commande qui vide les données et recharge le jeu de démo ;
  feat-13 la planifie sur l'instance (cron) et redémarre le backend, ce qui vide
  les sessions. Rejeté : un scheduler du backend actif en mode démo. Il aurait
  pu fermer les sessions et connaître l'heure de la prochaine remise à zéro,
  mais un effacement complet des données aurait alors vécu dans le binaire que
  l'école fait tourner, protégé par une seule propriété.
- **Le mode démo est une propriété, `booksnap.demo.enabled`, désactivée par
  défaut.** Désactivé, il ne change rien au comportement de l'application.
- **Un seul jeu de données pour la démo, le développement et les tests du
  backend**, le [jeu de démo](../../GLOSSARY.md#demo) : les tests du backend
  tournent sur les mêmes données en local et en CI. Les tests de bout en bout
  gardent `seed.sql` et leurs comptes : leurs specs en dépendent, et leur
  harnais reconstruit sa propre base à chaque lancement, si bien qu'ils verront
  les mêmes données en local et le jour où la CI les lancera — ce qui est hors
  de cette feature.
- **Les comptes de démo** sont `admin@example.com` (« Demo Administrator »,
  mot de passe `booksnap-admin`) et `librarian@example.com` (« Demo
  Librarian », mot de passe `booksnap-librarian`). `example.com` est un domaine
  réservé : aucun email réel ne partira quand J5 enverra des emails. Les mots de
  passe sont publics par nature ; ils respectent la politique des 12 caractères.
- **Le visiteur peut tout modifier hormis les comptes de démo** : bibliothèques,
  règles de prêt, livres, copies, autres comptes. La remise à zéro répare.
- **Les textes affichés sont en anglais**, comme le reste de l'interface.

**Hors de cette feature** : la planification de la remise à zéro, le
redémarrage du backend qui l'accompagne, le profil de production et tout ce qui
touche à l'instance (feat-13) ; le bandeau « À propos de cette démo » et l'heure
de la prochaine remise à zéro (J1, après feat-13) ; un compte élève de démo
(J6).

---

## User stories

L'ordre est l'ordre d'implémentation recommandé. Chaque story est vérifiable de
bout en bout seule et livrable sans la suivante ; sa section **Vérification de
bout en bout** décrit le parcours exact. US-06, ajoutée après les autres,
garde son numéro mais se place avant US-04, qui en dépend.

| # | Titre | Nature | Portée | Dépend de |
|---|---|---|---|---|
| [US-01](US-01-jeu-de-donnees-vivant/US-01-jeu-de-donnees-vivant-spec.md) | Une bibliothèque en activité, quel que soit le jour | feature | db (jeu de données, scripts) + CI | — |
| [US-02](US-02-comptes-demo-connexion/US-02-comptes-demo-connexion-spec.md) | Se connecter à la démo sans rien taper | feature | back + front | US-01 |
| [US-03](US-03-comptes-demo-proteges/US-03-comptes-demo-proteges-spec.md) | Les comptes de démo ne se modifient pas | feature | back + front | US-02 |
| [US-06](US-06-open-library-par-le-serveur/US-06-open-library-par-le-serveur-spec.md) | Le serveur interroge Open Library à la place du navigateur | enabler | back + front | — |
| [US-04](US-04-couverture-fichier-demo/US-04-couverture-fichier-demo-spec.md) | En démo, une couverture ne vient que d'Open Library | feature | back + front | US-02, US-06 |
| [US-05](US-05-longueur-champs-livre/US-05-longueur-champs-livre-spec.md) | Les textes d'un livre et d'une copie ne dépassent pas leur limite | feature | back + front | — |
| [US-07](US-07-longueur-comptes-recherches/US-07-longueur-comptes-recherches-spec.md) | Les textes d'un compte, d'un mot de passe et d'une recherche ne dépassent pas leur limite | feature | back + front | — |

---

## Mise en place commune pour la vérification

- Base : `docker compose up -d db`.
- **Jeu de démo (à partir d'US-01)** : `server/scripts/reset-dev-db.sh` remet la
  base de développement à zéro avec le jeu de démo. Elle efface aussi les
  comptes de développement actuels (`admin@admin.com`,
  `librarian@librarian.com`) : on se connecte ensuite avec les comptes de démo.
- **Mode démo (US-02 à US-04)** : démarrer le backend avec
  `booksnap.demo.enabled=true`, depuis `server/`, par exemple
  `./mvnw spring-boot:run -Dspring-boot.run.arguments=--booksnap.demo.enabled=true`.
  Vérifier d'abord que `:8080` est libre (`ss -ltnp | grep 8080`).
- Front : `npm run dev` dans `web/`, sur `:5000`.
- Après une remise à zéro, se reconnecter : une session ouverte avant peut
  désigner un autre compte (voir Dangers connus).

---

## Dangers connus

- **La remise à zéro efface la base qu'on lui donne.** Un test qui charge le jeu
  de démo ne le fait jamais dans la base de développement que les autres tests
  utilisent : il travaille sur une base jetable, comme le harnais de bout en
  bout (`booksnap_e2e`).
- **Les sessions survivent à la remise à zéro.** Elles vivent dans la mémoire de
  Tomcat et portent l'id du compte. Après `RESTART IDENTITY`, cet id peut
  désigner un autre compte. En démo, feat-13 redémarre le backend ; en
  développement, se reconnecter.
- **Un refus en 403 est remplacé par « You do not have permission to do
  that ».** `web/src/api/http.js` (`announceRefusal`) l'annonce pour toute
  l'application ; un message propre à un refus ne s'affiche que s'il ne passe
  pas par là.
- **`CLAUDE.md` décrit la base de développement actuelle** (« real loans dated
  2026 and 9 active students ») : la remise à zéro avec le jeu de démo rend ces
  lignes fausses.
