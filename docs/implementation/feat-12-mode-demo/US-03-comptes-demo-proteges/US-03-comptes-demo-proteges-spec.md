# US-03 — Les comptes de démo ne se modifient pas

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | approved 16/12/2026 |
| **Nature** | feature |
| **Dépend de** | [US-02](../US-02-comptes-demo-connexion/US-02-comptes-demo-connexion-spec.md) (le mode démo et la désignation des comptes de démo) |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Non. Hors mode démo, aucun compte n'est protégé et les messages d'erreur des modales restent ceux d'aujourd'hui. |

---

## Story

**En tant que** visiteur de la démo
**je veux** que personne, ni moi ni le visiteur d'avant, ne puisse changer le mot
de passe, l'email, le nom, le rôle ou l'état des comptes de démo
**afin de** trouver la démo ouverte quand j'arrive, au lieu d'un compte dont un
autre visiteur a changé le mot de passe.

---

## Contexte

### Les écritures possibles sur un compte

| Action | Endpoint | Qui | Garde-fous actuels |
|---|---|---|---|
| Changer son propre mot de passe | `POST /api/v1/auth/password` | tout compte connecté, sur lui-même | mot de passe actuel exigé, 12 caractères minimum |
| Modifier un compte (nom, email, niveau, maison…) | `PUT /api/v1/users/{id}` | admin | aucun ; un changement d'email ferme les sessions du compte |
| Changer le rôle | `PUT /api/v1/users/{id}/role` | admin | pas sur soi-même |
| Désactiver | `POST /api/v1/users/{id}/deactivate` | admin | pas sur soi-même ; refus 409 si emprunts en cours |
| Supprimer | `DELETE /api/v1/users/{id}` | admin | pas sur soi-même ; seulement un compte inutilisé (409 sinon) |
| Réactiver | `POST /api/v1/users/{id}/reactivate` | admin | — |

```java
// server/src/main/java/net/booksnap/domain/user/api/UserController.java
@PostMapping("/{id}/deactivate")
public UserResponse deactivate(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser caller) {
    if (caller != null && caller.getId().equals(id)) {
        throw new OwnAccountActionRefusedException("You cannot deactivate your own account.");
    }
    ...
```

`OwnAccountActionRefusedException` répond **403** (`GlobalExceptionHandler:301`).

Le menu d'une ligne de Users (`web/src/views/users-view/users-view.js:224`)
propose « Edit » sur tout compte ; « Change role » et « Deactivate » /
« Reactivate » sur tout compte sauf le sien ; « Delete » seulement si le compte
est `deletable` (inutilisé). Juste après une remise à zéro, aucun compte de démo
ne s'est encore connecté : « Delete » est donc proposé sur eux.

### Ce que le visiteur voit d'un refus aujourd'hui

Les modales affichent un message fixe, quelle que soit la réponse du serveur :

| Modale | Message affiché sur un échec |
|---|---|
| `account-modal-bks` (Edit) | « The account could not be saved. » (409 : erreur sur le champ email) |
| `role-modal-bks` | « The role could not be changed. » |
| `deactivate-modal-bks` | « The account could not be deactivated. » (409 : recharge la liste des emprunts) |
| `delete-account-modal-bks` | « The account could not be deleted. » |

La page Account affiche le message du serveur :

```js
// web/src/views/account-view/account-view.js:130
    } catch (error) {
      this.errorMessage =
        error.status === 409
          ? `${error.message}. Change it where your account is managed.`
          : error.message;
```

Et tout 403 est remplacé pour toute l'application par « You do not have
permission to do that » (`web/src/api/http.js`, `announceRefusal`).

---

## Décisions et non-objectifs

- **Un compte de démo est entièrement en lecture seule en mode démo** : mot de
  passe, modification (tous les champs), rôle, désactivation, suppression. Un
  changement d'email ferme la démo comme un changement de mot de passe, et un
  changement de nom fait passer un message à tous les visiteurs suivants. Rejeté :
  la seule liste de la roadmap (mot de passe, désactivation, suppression, rôle),
  qui laisse l'email ouvert.
- **Un seul message pour tous ces refus : « Demo accounts cannot be changed. »**
- **Les actions restent affichées ; c'est le serveur qui refuse**, et la modale
  ou la page affiche son message. Rejeté : masquer les actions sur les comptes de
  démo, qui demande au front de les reconnaître dans plusieurs écrans pour un
  résultat que le visiteur ne voit même pas.
- **La réactivation n'est pas refusée** : un compte de démo ne peut pas être
  désactivé, la réactiver ne change rien.
- **Les autres comptes ne sont pas protégés**, y compris ceux que le visiteur
  crée et les deux autres bibliothécaires du jeu de démo : c'est sur eux qu'il
  essaie l'administration des comptes. La remise à zéro répare.
- **Hors mode démo, rien ne change**, y compris pour `admin@example.com` et
  `librarian@example.com` dans la base de développement.

**Hors de cette story** : limiter ce qu'un visiteur fait aux bibliothèques, aux
règles de prêt ou aux livres (la remise à zéro répare) ; masquer les actions.

---

## Scénarios

### Scénario : en mode démo, un compte de démo ne peut pas changer son mot de passe

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Librarian
When sur la page Account, il saisit « booksnap-librarian » comme mot de passe actuel et un nouveau mot de passe de 12 caractères, puis « Change password »
Then la page affiche « Demo accounts cannot be changed. »
And « booksnap-librarian » permet toujours de se connecter comme Demo Librarian
```

### Scénario : en mode démo, un administrateur ne peut pas modifier un compte de démo

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Administrator
When dans Users, il ouvre « Edit » sur Demo Librarian, remplace l'email par « someone@example.com » et enregistre
Then la modale affiche « Demo accounts cannot be changed. »
And Demo Librarian garde l'email librarian@example.com
```

### Scénario : en mode démo, l'administrateur de démo ne peut pas modifier son propre compte

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Administrator
When dans Users, il ouvre « Edit » sur Demo Administrator, change le prénom et enregistre
Then la modale affiche « Demo accounts cannot be changed. »
And le compte garde le nom « Demo Administrator »
```

### Scénario : en mode démo, le rôle d'un compte de démo ne peut pas être changé

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Administrator
When dans Users, il choisit « Change role » sur Demo Librarian, choisit Admin et confirme
Then la modale affiche « Demo accounts cannot be changed. »
And Demo Librarian est toujours bibliothécaire
```

### Scénario : en mode démo, un compte de démo ne peut pas être désactivé

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Administrator
When dans Users, il choisit « Deactivate » sur Demo Librarian et confirme
Then la modale affiche « Demo accounts cannot be changed. »
And Demo Librarian est toujours actif et peut se connecter
```

### Scénario : en mode démo, un compte de démo jamais connecté ne peut pas être supprimé

```gherkin
Given le mode démo est activé
And Demo Librarian ne s'est jamais connecté, et « Delete » est proposé sur sa ligne
And le visiteur est connecté comme Demo Administrator
When il choisit « Delete » sur Demo Librarian et confirme
Then la modale affiche « Demo accounts cannot be changed. »
And Demo Librarian existe toujours
```

### Scénario : en mode démo, un bibliothécaire qui n'est pas un compte de démo se désactive normalement

```gherkin
Given le mode démo est activé
And le visiteur est connecté comme Demo Administrator
When il désactive un des deux autres bibliothécaires du jeu de démo
Then ce compte est désactivé
```

### Scénario : en mode démo, un compte créé par un visiteur avec le nom d'un compte de démo n'est pas protégé

```gherkin
Given le mode démo est activé
And le visiteur, connecté comme Demo Administrator, a créé un bibliothécaire « Demo Librarian » avec l'email copycat@example.com
When il change l'email de ce compte en « copycat2@example.com »
Then la modification est enregistrée
```

### Scénario : hors mode démo, les comptes de démo se modifient comme les autres

```gherkin
Given le mode démo n'est pas activé
And la base contient le jeu de démo
When un administrateur change le prénom de Demo Librarian
Then la modification est enregistrée
```

### Scénario : le refus d'un compte de démo est expliqué par l'API

```gherkin
Given le mode démo est activé
When un administrateur appelle directement la modification, le changement de rôle, la désactivation ou la suppression d'un compte de démo, ou un compte de démo son propre changement de mot de passe
Then chaque appel est refusé, sans rien écrire
And le message d'erreur de la réponse est « Demo accounts cannot be changed. »
```

---

## Critères d'acceptation

- [x] Le refus n'est pas un 403 ni un 401 : ces statuts sont remplacés par l'annonce générale du front (`announceRefusal`) et le message ne serait jamais lu ; le statut retenu est le même pour les cinq refus
- [x] Le corps du refus est un `ApiError` ordinaire de `GlobalExceptionHandler`, dont `message` est « Demo accounts cannot be changed. »
- [x] Le refus est décidé avant toute écriture : aucune colonne d'audit, aucune session fermée, aucune ligne de journal pour un refus
- [x] Les quatre modales (Edit, Change role, Deactivate, Delete) affichent le message du serveur pour ce refus, et gardent leurs messages actuels pour les autres échecs ; la modale de désactivation ne recharge pas la liste des emprunts pour ce refus
- [x] La page Account affiche le message tel quel, sans le suffixe « Change it where your account is managed. »
- [x] Les fichiers `.bru` des cinq endpoints n'ont pas à changer (le contrat d'une réussite ne change pas) ; si un exemple de refus y est documenté, il cite le nouveau statut
- [x] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : jeu de démo chargé (`server/scripts/reset-dev-db.sh --yes`) ;
backend lancé depuis `server/` avec
`./mvnw spring-boot:run -Dspring-boot.run.arguments=--booksnap.demo.enabled=true` ;
`npm run dev` dans `web/`. Ne pas encore se connecter comme Demo Librarian.

1. « Sign in as Administrator » → tableau de bord.
2. Users → « Delete » sur Demo Librarian, confirmer → « Demo accounts cannot be
   changed. » dans la modale.
3. « Deactivate » sur Demo Librarian, confirmer → même message ; la ligne reste
   active.
4. « Change role » sur Demo Librarian vers Admin → même message.
5. « Edit » sur Demo Librarian, changer l'email → même message ; « Edit » sur
   Demo Administrator, changer le prénom → même message.
6. « Deactivate » sur un des deux autres bibliothécaires → il passe désactivé.
7. Se déconnecter, « Sign in as Librarian » → connecté ; page Account, changer le
   mot de passe avec `booksnap-librarian` comme mot de passe actuel → « Demo
   accounts cannot be changed. »
8. Se déconnecter, « Sign in as Librarian » à nouveau → la connexion fonctionne :
   rien n'a changé.

**Nettoyage** : `server/scripts/reset-dev-db.sh --yes` pour réactiver le
bibliothécaire désactivé à l'étape 6 ; arrêter le backend lancé pour la
vérification.

---

## Points de vigilance

- **Ne pas répondre 403** — c'est le statut naturel d'un refus, et
  `OwnAccountActionRefusedException` l'utilise, mais `http.js` remplace tout 403
  par « You do not have permission to do that » : le visiteur ne lirait jamais
  pourquoi.
- **Attention aux 409 déjà interprétés par les modales** — la modale Edit traite
  un 409 comme un email déjà pris, la modale de désactivation comme un emprunt
  enregistré entre-temps. Un refus de démo qui partagerait ce statut sans être
  distingué y afficherait la mauvaise explication.
- **Refuser avant d'écrire, et avant de fermer les sessions** — `UserController`
  ferme les sessions après le service (changement d'email, de rôle,
  désactivation) ; un refus de démo levé trop tard aurait déjà déconnecté les
  visiteurs du compte.
- **Ne pas reconnaître un compte de démo à son rôle ou à son nom** — c'est la
  configuration du mode démo (US-02) qui les désigne ; un compte créé par un
  visiteur avec le même nom n'est pas protégé.
- **L'email est `citext`** : la comparaison d'un compte avec les emails de la
  configuration doit ignorer la casse, comme la base (`.claude/CLAUDE.md`,
  « Case-insensitive columns »).
