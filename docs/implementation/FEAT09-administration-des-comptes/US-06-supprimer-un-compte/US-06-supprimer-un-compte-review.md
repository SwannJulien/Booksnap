# US-06 — Revue

[← Spec](US-06-supprimer-un-compte-spec.md) · [← Plan](US-06-supprimer-un-compte-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 1 — 2026-12-10 |
| **Diff revu** | arbre de travail contre `5d0a302` (non commité, fichiers non suivis compris) |
| **Empreinte** | `947076ecc8fae0b5758d0af49edcbed09f168af1` |
| **Fichiers hors de la story** | `US-05-desactiver-un-compte-plan.md` et `US-05-desactiver-un-compte-review.md` supprimés — rangement de US-05 (commitée dans `5d0a302`, plan « jetable »), pas du travail de US-06 ; non revus |
| **Verdict** | prêt pour la vérification de bout en bout |

> La revue écrit les constats ; le build remplit **Statut** quand il y répond, et
> le tour suivant les vérifie. Le build ne modifie rien d'autre dans ce document.

---

## Critères décochés

Aucun. Chaque critère coché a été vérifié :

- **`DELETE /api/v1/users/{id}` 204/403/404/409, ADMIN seulement** — `AccountDeletionTest` (15 tests, 0 échec) : `204` puis `201` sur le même email, `403` + message exact sur son propre compte avec un vrai `AuthenticatedUser`, `404`, `409` + message exact sur les 6 exemples, `403` pour `LIBRARIAN` et `USER`.
- **La lecture indique `deletable` ; le serveur revérifie** — `UserResponse.deletable` ; `getUsers` le calcule par page (`findUsedIds`), `toResponse` par compte ; `deleteUser` refait `findUsedIds` sous verrou. Tests « Delete n'est proposé que… » (back) : `true` / `false` ×3.
- **Même transaction ; jamais une ligne de `borrowing`** — `UserServiceImpl.deleteUser` est `@Transactional`, verrou `SELECT id FROM users … FOR UPDATE` natif puis contrôle. Vérifié dans psql sur la base de dev : sous un `FOR UPDATE` tenu, un `FOR KEY SHARE` (celui de la clé étrangère d'un `INSERT INTO borrowing`) attend (`lock timeout`) ; sous un `FOR NO KEY UPDATE`, il passe. Le choix du plan tient.
- **Règle dans `SecurityConfig`, ligne `ADMIN_ONLY` dans la matrice** — `SecurityConfig` l. 213, `ApiAuthorizationMatrixTest` l. 127 ; la matrice passe.
- **Textes de l'interface** — `delete-account-modal-bks.js` : « Delete account », « {Name} has never been used. The account will be removed for good. » (`accountName`, comme US-04), « Delete », « Cancel », « The account could not be deleted. » ; menu « Delete ». Le texte de la modale est affirmé mot pour mot par l'e2e.
- **Règles accès §6 et décisions §4** — les deux paragraphes ajoutés dans le diff.
- **`.bru`** — `server/API/UserController/deleteUser.bru`.
- **Chaque scénario a un test `US-06: …`** — les 10 scénarios ont leur test (5 e2e dans `delete-account.spec.js`, le reste dans `AccountDeletionTest`, plus la ligne de matrice).
- **Suite entière, lint, migrations, `ddl-auto=validate`, commentaires** — voir ci-dessous ; aucune migration dans le diff ; le contexte Spring démarre (`validate`) dans chaque test `@SpringBootTest` ; les trois commentaires ajoutés au Java disent un *pourquoi* (verrou, ordre des suppressions, SQL natif), en anglais.

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 9 erreurs ESLint et 10 fichiers Prettier, tous préexistants (cf. `NOTES.md`) ; aucun fichier de la story n'apparaît |
| back unitaire + intégration | `./mvnw -q test` depuis `server/` | 294 / 294 (dont `AccountDeletionTest` 15 / 15) |
| end-to-end | `npm run test:e2e` dans `web/` | 184 / 184 (8,0 min), dont les 5 tests de `delete-account.spec.js` |

---

## Constats

### Bloquants

Aucun.

### À corriger

Aucun.

### Notes

- **N1** — `web/test/e2e/delete-account.spec.js:216-238` : l'exemple « Clara Dupont, qui a un emprunt rendu » n'isole pas sa raison dans une exécution complète. Mesuré dans `booksnap_e2e` après la suite : Clara a `last_login` renseigné, 28 emprunts dont 15 en cours et 3 réservations (laissés par d'autres specs) ; Bob s'est connecté avant même l'`UPDATE` du test. Le test affirme bien le `Then` (pas de « Delete »), et `AccountDeletionTest` isole chaque raison une par une, donc la règle est prouvée ; seul l'exemple e2e de Clara ne prouverait rien à lui seul. Rien à faire tant que la spec nomme Clara.
- **N2** — même test : l'emprunt rendu de Clara et le livre « US-06 … » créés par le test restent dans `booksnap_e2e` ; le plan disait « retire ce qu'il a ajouté aux comptes de fixture ». Écart mineur au plan (un `borrowing` porte un journal `lifecycle_event` append-only, et `archive-view.spec.js` fait de même) ; sans effet sur les autres specs, la suite complète passe.
- **N3** — Le plan annonce « 7 exemples » pour le refus `409` ; la spec en a 6, et les 6 sont testés. Erreur de compte du plan seulement.
- **N4** — Course résiduelle déjà signalée par le plan, hors spec : une première connexion (`AuthController.recordLastLogin`, `findById` puis `save` sans verrou) simultanée à la suppression. De même, une réservation créée pendant que la suppression tient le verrou attend, puis échoue sur `hold_user_id_fkey` (pas de cascade) — vraisemblablement en `500` plutôt qu'en `404`. Fenêtres minuscules, aucune donnée perdue.

### Problèmes de spec

Aucun.
