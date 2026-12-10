# US-05 — Revue

[← Spec](US-05-desactiver-un-compte-spec.md) · [← Plan](US-05-desactiver-un-compte-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 2 — 2026-12-10 |
| **Diff revu** | arbre de travail (non commité) contre `7658fcf`, fichiers non suivis compris |
| **Empreinte** | `5af9ff1a9bd2999d9a2ec160b53141dc1fafd560` |
| **Fichiers hors story** | aucun — tous les fichiers modifiés relèvent d'une étape du plan (role-modal-bks : étape 10 ; REGLES-METIER-ACCES : étape 14 ; `DeactivationHoldRaceTest` : réponse à B1 ; NOTES : entrées du plan et de la revue US-05) |
| **Verdict** | prêt pour le walkthrough |

> La revue écrit les constats ; build remplit **Statut** quand il y répond, et
> le tour suivant les vérifie. Build ne modifie rien d'autre dans ce document.

---

## Critères décochés

Aucun. Chaque critère coché a été revérifié à ce tour :

- endpoints, aperçu, refus `409` de prêt et de réservation, matrice `ADMIN_ONLY` :
  `AccountDeactivationTest` (15), `UserControllerDeactivationTest` (4),
  `ApiAuthorizationMatrixTest` (51, dont les trois lignes de la story), tous verts ;
- même transaction et sessions fermées après validation : `UserServiceImpl.deactivate`
  (`@Transactional`) puis `sessionInvalidator.invalidateAllOf` dans le contrôleur,
  ordre vérifié par `UserControllerDeactivationTest` ;
- réservation `active` expirée par `expireHold` : le journal de `./mvnw -q test` montre,
  pour une désactivation, la lecture des réservations, `select id from hold where id=? for update`,
  puis la relecture de la réservation, puis l'`update hold` — le chemin de B1 corrigé ;
- textes de l'interface : comparés mot pour mot avec la spec dans
  `deactivate-modal-bks.js`, `reactivate-modal-bks.js`, `users-view.js` ;
- règles accès §6 : la ligne « Désactivé » et le paragraphe final sont réécrits ;
- `.bru` : `getDeactivationPreview.bru`, `deactivateUser.bru`, `reactivateUser.bru` ;
- aucune migration touchée (rien sous `db/migration` dans `git status`) ; contexte
  démarré en `ddl-auto=validate` par les deux suites ;
- les 20 scénarios ont chacun au moins un test `US-05: …` (10 en e2e, 9 en intégration,
  « une session ouverte est fermée » en e2e et en unitaire).

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 9 erreurs ESLint et 10 fichiers Prettier, tous préexistants (aucun fichier de la story cité) ; `prettier --check` sur les fichiers de la story : propre |
| back unitaire + intégration | `cd server && ./mvnw -q test` | 278 / 278, 0 échec (dont `AccountDeactivationTest` 15, `UserControllerDeactivationTest` 4, `ApiAuthorizationMatrixTest` 51, `DeactivationHoldRaceTest` 1) |
| end-to-end | `npm run test:e2e` dans `web/` | 179 / 179 (8,0 min), dont les 10 de `deactivate-account.spec.js` |

---

## Constats

### Bloquants

Aucun nouveau.

### À corriger

Aucun nouveau.

### Notes

- **N1** (reportée du tour 1, toujours valable) — La décision « un refus `409` … bascule
  la modale sur la vue de refus, avec la raison donnée par le serveur » : la vue de refus
  affiche son texte fixe, pas le message du serveur. C'est la même raison ; à confirmer
  au walkthrough si « la raison donnée par le serveur » voulait dire autre chose. Ce
  chemin (409 après confirmation, aperçu en échec) n'a pas de test automatisé — ce n'est
  pas un scénario.
- **N2** (reportée du tour 1) — La course notée par le plan (une promotion qui a lu une
  `pending` du compte avant la désactivation écrit `active` par-dessus l'`expired`)
  reste ouverte ; hors story selon le plan.
- **N4** — `DeactivationHoldRaceTest` simule la promotion concurrente dans la même
  transaction (espion sur `HoldRepository`, `UPDATE` SQL entre la lecture et l'écriture),
  pas dans une seconde connexion. Il prouve que les entités sont relues après le verrou,
  pas l'attente du verrou elle-même ; la relecture après `for update` se voit dans le
  journal (voir « Critères décochés »). Suffisant pour B1.

### Problèmes de spec

Aucun.

---

## Tour précédent

| # | Statut | Preuve |
|---|---|---|
| B1 | résolu | `HoldServiceImpl.expireAllOf` relit chaque réservation (`holds.forEach(entityManager::refresh)`) après la requête verrouillée, avant de trier `pending` / `active`. Journal de `./mvnw -q test` : `select id from hold where id=? for update` puis `select h1_0.id, … from hold …` (relecture) puis `update hold …`. `DeactivationHoldRaceTest` (promotion de la réservation entre la lecture et l'écriture) vert : réservation `expired`, copie `available`. Commentaire de `HoldRepository` aligné sur le comportement réel. |
| S1 | résolu | `deactivate-modal-bks.js:89-100` : pendant le chargement, seulement le titre, « Deactivate » désactivé et « Cancel » ; le texte de confirmation n'est rendu que par `_confirmTpl`, une fois l'aperçu chargé sans emprunt. « Cancel » en plus du plan, signalé par build dans le statut. |
| S2 | résolu | `deactivate-account.spec.js:323-336` : Daniel Smith renommé « Dupont » le temps du test (restauré en `finally`) ; sa ligne doit être visible dans la modale de prêt puis dans celle de réservation avant que l'absence de Clara soit lue. Test vert. |
