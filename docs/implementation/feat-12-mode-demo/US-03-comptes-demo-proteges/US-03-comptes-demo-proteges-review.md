# US-03 — Revue

[← Spec](US-03-comptes-demo-proteges-spec.md) · [← Plan](US-03-comptes-demo-proteges-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 2 — 2026-12-16 |
| **Diff revu** | arbre de travail contre `3ace269` (non commité, fichiers non suivis compris) |
| **Empreinte** | `8364ca7be46528753285e62062bb5735d197e3b3` |
| **Fichiers hors de la story** | aucun : chaque fichier modifié ou ajouté relève d'une étape du plan (1 à 7) ou de sa carte des tests, sauf `DemoModeControllerTest.java`, que le plan ne prévoyait pas (voir S1) ; `NOTES.md` et le statut de la spec (`draft` → `approved`) viennent des étapes spec, plan, build et du tour 1 de la revue |
| **Verdict** | prêt pour la vérification de bout en bout |

> La revue écrit les constats ; build remplit **Statut** quand il y répond, et
> le tour suivant les vérifie. Build ne modifie rien d'autre dans ce document.

---

## Critères décochés

Aucun. Chaque critère coché tient, avec les mêmes preuves qu'au tour 1, réexécutées :

- **Ni 403 ni 401, même statut pour les cinq refus** : `GlobalExceptionHandler.handleDemoAccountChangeRefused` → `HttpStatus.LOCKED` (423). `DemoAccountProtectionTest` attend 423 sur les cinq endpoints, vert.
- **`ApiError` ordinaire, message « Demo accounts cannot be changed. »** : même construction que les handlers voisins ; `expectRefusal` vérifie `$.status` = 423 et `$.message`, vert.
- **Refus avant toute écriture, aucune session fermée, aucun journal** : `refuseChangesTo` en première instruction de `updateUser`, `changeRole`, `deactivate`, `deleteUser` (`UserController.java:73,86,100,119`) et de `changePassword` (`AuthController.java:137`). `expectRefusal` compare avant/après email, nom, rôle, `is_active`, `last_modified_by/date`, `password_hash` et `count(*)` de `lifecycle_event` ; les quatre tests standalone vérifient `verify(sessionInvalidator, never())`. Vert.
- **Les quatre modales affichent le message du serveur pour ce refus, gardent les leurs sinon ; pas de rechargement des emprunts** : branches `DEMO_ACCOUNT_LOCKED` dans les quatre modales, celle de `deactivate-modal-bks` avant la branche 409 et sans `_loadPreview`. Les quatre tests e2e lisent le message dans `p.form-error[role=alert]`, verts.
- **Page Account, message tel quel** : `account-view.js:130` n'ajoute le suffixe que sur 409 ; le test e2e lit exactement « Demo accounts cannot be changed. », vert.
- **`.bru`** : requêtes inchangées, une ligne `423` dans le bloc `docs` des cinq fichiers.
- **Critères permanents** : 10 scénarios couverts par 14 tests `feat-12: …` (6 e2e, 8 back). Suite back verte, lint sans erreur, aucune migration, le contexte démarre avec `ddl-auto=validate`, commentaires en anglais.

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 0 erreur, 9 avertissements `no-console` déjà présents ; Prettier : tout formaté |
| back (unitaire + intégration) | `./mvnw -q test` depuis `server/` | 392 / 392 (0 échec, 0 erreur, 0 ignoré ; totaux des rapports surefire) |
| end-to-end | `npm run test:e2e -- test/e2e/demo-account-protection.spec.js test/e2e/demo-sign-in.spec.js` dans `web/` | 13 / 13 (6 + 7, comme le prévoit l'étape 8 du plan) |

---

## Constats

### Bloquants

| # | Où | Constat | Jugé contre | Statut |
|---|---|---|---|---|
| — | | Aucun nouveau. B1 du tour 1 est résolu (voir « Tour précédent »). | | |

### À corriger

| # | Où | Constat | Jugé contre | Statut |
|---|---|---|---|---|
| S1 | `server/src/test/java/net/booksnap/domain/demo/api/DemoModeControllerTest.java` (`@DirtiesContext(BEFORE_CLASS)` + paragraphe de Javadoc) | Repris du tour 1 : un test existant que le plan ne listait pas a été changé. Build le conteste (voir « Tour précédent ») ; la revue partage son analyse : l'écart est justifié et consigné dans `NOTES.md`. Reste une décision de l'utilisateur : accepter ce démarrage de contexte supplémentaire par exécution de la suite. | plan, « Tests existants que cette story change » | disputed — kept as is: without it the backend suite fails (392 run, 1 failure, reproduced by `-Dtest='DemoAccountProtectionDisabledTest,DemoModeControllerTest'` and by the untouched `LoanTest` before it), so it is the departure from the plan reported by build, not a defect; accepting it is the user's call, put to them at the walkthrough handover |

### Notes

- **N1** : depuis le tour 1, seul `web/test/e2e/demo-account-protection.spec.js` a changé de contenu (correction de B1). `UserController.java` a été réécrit sur disque après le tour 1 (horodatage 15:06) mais son diff contre `HEAD` est identique à celui revu au tour 1 : les quatre appels au garde, rien d'autre.
- **N2** : le statut 423 reste celui du choix de conception du plan ; la question « pourquoi pas 403 » a été posée et tranchée par l'utilisateur (« On garde 423 »). Rien à reprendre.
- **N3** : aucun endpoint d'écriture sur un compte n'échappe au garde (inchangé depuis le tour 1) : hors `reactivate` (exclu par la spec), il ne reste que la création `POST /api/v1/users` et `POST /api/v1/auth/login`, qui écrit `last_login`.
- **N4** : `:8080` était libre au moment de la revue ; aucun backend n'a été laissé en marche par la revue.

### Problèmes de spec

Aucun.

---

## Tour précédent

| # | Statut maintenant | Preuve |
|---|---|---|
| B1 | résolu | Le test « the demo administrator cannot edit their own account » lit désormais `first_name || ' ' || last_name` de l'id 1 dans `booksnap_e2e_demo` (= « Demo Administrator »), puis, après `page.reload()`, la première cellule (`Name`, `users-view.js:205,265`) de la ligne `admin@example.com` de la liste Users. Les deux lectures viennent de la base, plus du principal de session : une protection absente ferait échouer le test. Vert dans l'exécution e2e ci-dessus. |
| S1 | contesté par build ; la revue ne maintient pas d'objection — à l'utilisateur | Raison de build vérifiée : la suite entière passe avec l'annotation (392 / 392). Pas de défaut ; seule l'acceptation de l'écart au plan reste à donner. |
