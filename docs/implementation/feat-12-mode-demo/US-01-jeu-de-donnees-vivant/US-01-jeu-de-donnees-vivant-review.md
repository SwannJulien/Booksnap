# US-01 — Revue

[← Spec](US-01-jeu-de-donnees-vivant-spec.md) · [← Plan](US-01-jeu-de-donnees-vivant-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 1 — 2026-12-15 |
| **Diff revu** | arbre de travail contre `c366643` (non commité : 12 fichiers modifiés dont un renommage, plus `server/sql/demo.sql`, `server/sql/demo-covers.sql`, `server/src/test/java/net/booksnap/demo/DemoDatasetTest.java`) |
| **Empreinte** | `ec50e883673fc96ea6c6c9518cd6d4f806cce8ac` |
| **Fichiers hors de la story** | `docs/GLOSSARY.md` (section « Demo ») et `docs/implementation/feat-12-mode-demo/` : écrits à l'étape spec (la spec renvoie à `GLOSSARY.md#demo`), pas revus comme code de la story |
| **Verdict** | prête pour la vérification de bout en bout |

> La revue écrit les constats ; build remplit **Statut** quand il y répond, et
> le tour suivant les vérifie. Build ne modifie rien d'autre dans ce document.

---

## Critères décochés

Aucun.

- Le critère « La CI charge le jeu de démo avant les tests du backend, et ces tests y
  passent » était déjà décoché par build et le reste : seule une exécution de la CI sur
  la branche poussée le prouve. Ce qui se vérifie en local tient : le diff de
  `.github/workflows/ci.yml` suit l'étape 7 du plan (`reset-dev-db.sh --yes` avec
  `BOOKSNAP_CONTAINER`, et `BOOKSNAP_CONTAINER` sur l'étape « Test ») ; `reset-dev-db.sh`
  tourne sur un schéma que Flyway vient de construire (première remise à zéro de
  `DemoDatasetTest`) ; la suite passe sur la base de développement chargée avec le jeu de
  démo (376/376).

Preuves des critères cochés :

- **`reset-dev-db.sh` charge le jeu de démo, garde `--database` et `--yes`** — base de
  développement : quatre comptes du personnel `@example.com`, 288 emprunts du 2025-11-10
  au 2026-12-15 ; `DemoDatasetTest` appelle le script avec `--database … --yes`.
- **Le harnais e2e charge toujours `seed.sql` et `e2e-accounts.sql` ; la suite passe sans
  modifier ses specs** — `npm run test:e2e` entier : 238/238, sortie « loading seed.sql »
  puis « ✓ 3 accounts in booksnap_e2e » ; seul `web/test/e2e/support/global-setup.js` a
  changé sous `web/test/`.
- **Schéma neuf comme base remplie** — `DemoDatasetTest` : `recreate-e2e-db.sh` puis
  Flyway, puis remise à zéro (schéma neuf), puis le scénario 1 et le scénario « à un jour
  d'écart » sur la base remplie.
- **Aucun test sur la base partagée** — `DemoDatasetTest` passe par
  `recreate-e2e-db.sh` (`require_throwaway_db`) et `--database booksnap_demo_test`.
- **Aucun email hors `example.com`** — requête sur `users.email` et `parent_email` de
  `booksnap_demo_test` : aucune ligne.
- **Couvertures Open Library, ISBN-13 d'abord** — les 32 couvertures ont pour clé
  l'ISBN-13 d'un livre, toutes commencent par l'en-tête JPEG, 7,8 à 29,5 Ko ; celle de
  *Matilda* est identique octet pour octet (SHA-256) à
  `covers.openlibrary.org/b/isbn/9780142410370-M.jpg` téléchargée ce jour.
- **`.claude/CLAUDE.md`** — « real loans dated 2026 and 9 active students » remplacé,
  commandes de chargement à jour, e2e sur `seed.sql` dit (voir S2 pour un manque).
- **Critères permanents** — tests nommés (16 `feat-12:` pour 16 scénarios), suite
  entière, lint, pas d'endpoint ni de migration ; le backend démarre avec
  `ddl-auto=validate` (contexte de `DemoDatasetTest` sur un schéma neuf).

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 0 erreur (9 avertissements `no-console` existants), Prettier OK |
| back (unitaire + intégration) | `./mvnw -q test` depuis `server/` | 376/376, dont `DemoDatasetTest` 16/16 |
| bout en bout | `npm run test:e2e` dans `web/`, **suite entière** : la carte des tests n'en nomme aucun, mais le critère 3 porte sur `global-setup.js`, commun à tous | 238/238 (11,5 min) |

Contrôles complémentaires sur `booksnap_demo_test` (jeu chargé au 2054-03-01) : journal
du 2053-01-05 au 2054-03-01, 4 événements seulement datés de J, aucun daté du jour réel ;
aucun `copy_status_changed` vers ou depuis `borrowed`/`on_hold` sans événement métier au
même `occurred_at` (pas de doublons dans l'historique) ; retards et expiration
attribués à `system` ; les deux élèves désactivés n'ont que des emprunts rendus.

---

## Constats

### Bloquants

Aucun.

### À corriger

| # | Où | Constat | Jugé contre | Statut |
|---|---|---|---|---|
| S1 | `server/scripts/reset-dev-db.sh:52-62` | « Everything runs in one transaction: a failure leaves the database as it was » est faux quand c'est le côté gauche du tube qui échoue : si un fichier manque, `die` sort de la sous-coquille, `psql -1` lit une fin de fichier et **valide** ce qu'il a reçu — `reset.sql`, Dewey et les couvertures sans `demo.sql`, soit une base vidée. Vérifié sur une base jetable : `(echo "CREATE TABLE t(x int);"; exit 1) \| psql -1 -f -` → tube en code 1, table `t` validée. Peu probable (les fichiers sont dans le dépôt), mais c'est la garantie que le script annonce. Vérifier l'existence des fichiers avant le tube suffit. | plan, étape 5 (« Un échec ne laisse rien ») ; en-tête du script | fixed |
| S2 | `.claude/CLAUDE.md:60-63`, `:127` | L'étape 9 du plan demandait que « Integration tests and the dev database » nomme les comptes `admin@example.com` / `librarian@example.com` et les deux autres bibliothécaires ; le diff ne parle que d'« about 40 students ». Et « Both take `--database NAME` … and `--yes` » ne vaut plus pour `load-e2e-fixtures.sh`, où `--database` est obligatoire et ne peut pas nommer la base de développement. | plan, étape 9 ; critère 8 | fixed |

### Notes

- **N1** — La base jetable `booksnap_demo_scratch` (étape 8.1 du plan) est restée dans le
  conteneur ; elle peut être supprimée
  (`DROP DATABASE booksnap_demo_scratch` depuis la base `postgres`). `booksnap_demo_test`
  reste par conception : `DemoDatasetTest` la recrée à chaque lancement.
- **N2** — La base de développement est déjà sur le jeu de démo, chargé le 2026-12-15 :
  `admin@admin.com` et `librarian@librarian.com` n'existent plus ; on se connecte avec
  `admin@example.com` / `booksnap-admin`. Le backend du conteneur `booksnap-backend`
  (`:8080`) tournait avant ; une session ouverte avant la remise à zéro peut désigner un
  autre compte (README, « Dangers connus »).
- **N3** — Écart sans conséquence : 54 copies (52 non supprimées : Preschool 15,
  Primary 37) au lieu des « ~70 » du plan ; les minimums des scénarios tiennent.
- **N4** — Le critère CI se vérifie sur la pull request : la suite du backend y appelle
  désormais `docker` (`DemoDatasetTest`), ce qui n'a jamais tourné sur un runner GitHub.

### Problèmes de spec

Aucun.

---

## Tour précédent

Premier tour.
