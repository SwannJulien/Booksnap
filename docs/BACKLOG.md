# Backlog des features

Les features à spécifier ensuite, dans l'ordre où elles se débloquent. Chacune
passera par `spec` dans sa propre session ; ce document dit seulement ce
qu'elles couvrent, ce dont elles dépendent, et ce qui a déjà été décidé à leur
sujet. Les notes libres restent dans [todo.md](todo.md).

---

## Phase 4 — Gestion des utilisateurs

Suite de [FEAT09 — Administration des comptes](implementation/FEAT09-administration-des-comptes/README.md).
Voir la [phase 4](implementation/authentication-system/phase-4-gestion-utilisateurs/README.md).

### B. Activation par email

- **Contenu** : couche d'envoi d'emails (configuration SMTP, gabarits, envoi,
  traitement des échecs) ; jeton à usage unique, haché, avec expiration ; lien
  « activer mon compte » sur la page de connexion ; page de choix du mot de
  passe ; réinitialisation d'un mot de passe oublié.
- **Dépend de** : FEAT09 (des comptes à activer).
- **Déjà décidé** (session FEAT09, 2026-10-27) :
  - L'élève n'**ouvre** pas de compte depuis la page de connexion : il
    **active** le compte que l'école a créé ou importé. Il saisit son adresse,
    et reçoit un lien pour choisir son mot de passe. Une adresse inconnue reçoit
    la même réponse neutre, sans email. Rejetées : l'inscription libre, et
    l'inscription limitée au domaine de l'école (création à la volée,
    [phase 7](implementation/authentication-system/phase-7-sso-microsoft/README.md)).
  - L'administrateur ne régénère pas de mot de passe dans FEAT09 : un mot de
    passe oublié attend cette feature.
  - Dans FEAT09, un membre du personnel créé reçoit un **mot de passe
    temporaire**, vu par l'administrateur, et **rien ne l'oblige à le
    changer**. C'est un risque accepté provisoirement : beaucoup le garderont.
- **Proposé pour cette feature** (à confirmer lors de sa spec) :
  - **L'invitation par email devient la voie normale de création d'un compte du
    personnel** qui a une adresse exploitable : l'administrateur crée le
    compte, BookSnap envoie un lien à usage unique, la personne choisit son mot
    de passe elle-même. L'administrateur ne voit jamais de mot de passe.
  - **Le mot de passe temporaire de FEAT09 devient le secours** : panne SMTP,
    ou adresse sans boîte de réception
    (la voie qui ne dépend ni de SMTP ni de Microsoft).
  - **Les comptes du personnel créés avec un mot de passe temporaire avant
    cette feature** : leur proposer, ou leur imposer, de passer par le lien de
    réinitialisation, pour qu'aucun mot de passe connu de l'administrateur ne
    reste en service. À trancher : simple invitation, ou changement obligatoire
    à la prochaine connexion. C'est dans cette feature que l'état « mot de
    passe à changer », écarté de FEAT09, se rediscutera.
  - **Un élève promu membre du personnel sans mot de passe** (FEAT09 US-04)
    reçoit une invitation, ce qui comble le trou laissé par FEAT09, où il ne
    peut pas se connecter.
- **À trancher** : le moment où un élève peut activer son compte, puisque
  l'espace élève (phase 5) n'existe pas encore ; le destinataire des messages
  pour la maternelle (`email` ou `parent_email`) ; les jetons ne doivent jamais
  apparaître dans une URL consignée dans les logs d'accès.
- **Sert aussi** au lot de notifications (`hold_ready`, `overdue_reminder`…).

### C. Import iSAMS

- **Contenu** : import des élèves d'une classe à partir d'une extraction du
  logiciel de l'école (type iSAMS) ; prévisualisation avant écriture ;
  traitement explicite des adresses déjà connues (`users.email` est unique sans
  tenir compte de la casse) ; compte rendu.
- **Dépend de** : FEAT09 (règles des champs d'un élève). Probablement de
  « Rattachements et portée », si l'import doit placer l'élève dans sa
  bibliothèque.
- **À trancher** : le format exact de l'extraction, et ce que devient un élève
  déjà présent (mise à jour, ignoré, signalé). Vérifier que les valeurs de sexe
  de l'export correspondent à la liste de FEAT09 (`female`, `male`, `other`, ou
  vide).

### Rattachements et portée

- **Contenu** : `users.library_id` (la bibliothèque d'un élève) et
  `librarian_library` (les bibliothèques d'un bibliothécaire) ; le sort des
  élèves existants, qui n'ont pas de bibliothèque ; la portée réellement
  appliquée aux copies, prêts et réservations, déplacer une copie exigeant les
  droits sur ses deux bibliothèques ; le droit du
  bibliothécaire de créer, inviter et désactiver les élèves de ses
  bibliothèques.
- **Dépend de** : FEAT09.
- **Déjà décidé** (conception multi-utilisateur) : un élève appartient à une
  seule bibliothèque, et cela le contraint : il voit le catalogue de sa
  bibliothèque, y emprunte et y réserve. Sans ce rattachement, un élève de
  maternelle pourrait réserver un ouvrage de KS5 au Primary. Un bibliothécaire
  est rattaché à une ou plusieurs bibliothèques, l'administrateur à aucune
  ([ADR 0009](adr/0009-un-role-global-et-une-portee-par-rattachement.md)).
- **Déjà décidé** (session FEAT09) : FEAT09 crée des comptes sans bibliothèque,
  et réserve leur gestion à l'`ADMIN`, parce que rien ne lirait la bibliothèque
  d'un compte avant cette feature.
- **Déjà décidé** (session spec de la page d'accueil, 2026-12-13) : le
  sélecteur de bibliothèque du tableau de bord de la page d'accueil (« All
  libraries » par défaut) n'existe que parce que personne n'est encore rattaché.
  Il **doit disparaître** avec cette feature : le tableau de bord montre alors
  les bibliothèques de la personne connectée.
- **À trancher** : ce que voit un bibliothécaire rattaché à plusieurs
  bibliothèques, et l'administrateur, qui n'est rattaché à aucune.
- **Débloque** : le nombre maximal d'emprunts par élève, et la question du prêt
  entre bibliothèques (voir FEAT08, hors périmètre).

---

## Notifications par email

- **Contenu** : l'envoi automatique d'un email à l'élève dans cinq cas :
  1. sa **réservation a été annulée** (`cancelled`, introduit par
     [FEAT10 US-02](implementation/FEAT10-perte-d-un-emprunt/US-02-annuler-les-reservations-sans-copie/US-02-annuler-les-reservations-sans-copie-spec.md)) ;
  2. sa **réservation est disponible** : une copie a été mise de côté pour lui
     (passage `pending` → `active`) ;
  3. sa **réservation va expirer** : la fenêtre de retrait arrive à son terme
     sans qu'il soit venu chercher la copie ;
  4. son **emprunt approche de la date de retour** ;
  5. son **emprunt a dépassé la date de retour** (passage `overdue`).
- **Dépend de** : B. Activation par email (la couche d'envoi : SMTP,
  gabarits, traitement des échecs).
- **Existe déjà** :
  - la table `notification` (`user_id`, `hold_id`, `borrowing_id`, `sent_at`,
    `type`) et l'énumération `notification_type` : `overdue_reminder`,
    `overdue_follow_up`, `hold_ready`, `hold_follow_up`, `hold_expired`
    (`V1__baseline_schema.sql`). Rien ne les écrit ;
  - l'emplacement de l'envoi à la promotion :
    `// TODO: notify the user (hold_ready) once NotificationService exists`
    (`HoldServiceImpl.promoteNextPendingHold`) ;
  - les deux schedulers quotidiens qui portent déjà les transitions dans le
    temps : `OverdueBorrowingScheduler` (passage `overdue`) et
    `HoldExpirationScheduler` (expiration des réservations `active`).
- **Déjà décidé** (session FEAT10, 2026-11-02) : l'annulation d'une réservation
  ne stocke pas sa cause sur la réservation : c'est l'historique qui la donne.
  `cancelled` est un état générique, que l'annulation par l'élève réutilisera.
- **À trancher** :
  - la correspondance entre les cinq cas et `notification_type`. Il manque un
    type pour l'annulation. On ne sait pas lequel de `overdue_reminder` ou de
    `overdue_follow_up` désigne le rappel avant échéance. `hold_follow_up`
    désigne peut-être le rappel avant expiration ;
  - si l'expiration d'une réservation (`hold_expired`, qui n'est pas dans la
    liste ci-dessus) donne lieu à un email ;
  - le délai des rappels (combien de jours avant l'échéance, avant la fin de la
    fenêtre de retrait). S'il devient une règle de prêt propre à chaque
    bibliothèque, c'est aux côtés de la durée d'emprunt et de la fenêtre de
    retrait ;
  - les relances d'un emprunt en retard : un seul email, ou un email répété, et
    à quel rythme ;
  - le cas de l'email d'annulation : si la cause doit y figurer (la copie
    perdue), elle devra être lue dans l'historique ou passée à l'envoi ;
  - le destinataire pour la maternelle (`email` ou `parent_email`), question
    déjà ouverte par B ;
  - ce que voit le bibliothécaire des emails envoyés ou en échec ;
  - un élève sans adresse exploitable, ou un compte désactivé.

---

## Réserver au nom de l'élève connecté

- **Contenu** : `POST /api/v1/holds` ne lit plus le `userId` du corps quand
  l'appelant est un élève : l'élève est celui de la session. Le champ reste
  accepté pour le personnel, qui réserve au comptoir pour un élève. C'est la
  dernière faille connue de l'API depuis US-009.
- **Dépend de** : rien. Elle ne devient exploitable que lorsque des élèves se
  connecteront (phase 5), et doit être fermée avant.
- **Existe déjà** : `SecurityConfig` ouvre `POST /holds` à un `USER` et décrit
  le trou en commentaire. `ChangePasswordRequest` montre le modèle : aucun
  identifiant de compte dans le corps.
- **Déjà décidé** : l'élève vient de la session, jamais d'un identifiant
  envoyé par le client.
- **À trancher** : si un `userId` envoyé par un élève est ignoré ou refusé.
  Précédent : le changement de mot de passe l'ignore (test *« ignores a user id
  smuggled into the body and acts on the session's account »*).

---

## Annuler une réservation

- **Contenu** : l'élève annule lui-même sa réservation, `pending` ou `active`,
  depuis l'espace élève. La réservation passe `cancelled`. Une réservation
  `active` libère sa copie, qui sert la suivante dans la file de sa
  bibliothèque. Seul l'élève à qui appartient la réservation peut l'annuler.
- **Dépend de** :
  - [FEAT10 US-02](implementation/FEAT10-perte-d-un-emprunt/US-02-annuler-les-reservations-sans-copie/US-02-annuler-les-reservations-sans-copie-spec.md),
    qui crée l'état `cancelled`, son événement `hold_cancelled` dans
    l'historique, la pastille et le filtre « Cancelled » côté personnel ;
  - la phase 5 : les comptes élèves qui se connectent, les endpoints `/me` et
    l'interface élève ([FEAT02](implementation/FEAT02-authentification-personnel/README.md)).
    Aucun élève ne se connecte aujourd'hui ;
  - B. Activation par email, par laquelle un élève obtient son mot de passe.
- **Existe déjà** :
  - `GET /api/v1/holds` est réservé au personnel. `POST /api/v1/holds` est
    ouvert à un `USER`, mais fait confiance au `userId` du corps : un élève
    peut réserver au nom d'un autre (voir « Réserver au nom de l'élève
    connecté »). L'annulation ne doit pas reproduire ce trou : c'est le compte
    connecté qui désigne l'élève, jamais un identifiant envoyé par le client ;
  - le trigger `fn_sync_copy_on_hold_update` ne libère la copie d'une
    réservation `active` que vers `expired` ou `fulfilled`. Une annulation
    `active` → `cancelled` laisserait la copie `on_hold` ;
  - `HoldServiceImpl.expireHold` fait déjà le même enchaînement pour une
    réservation qui expire : il écrit la réservation, rafraîchit la copie,
    puis promeut la suivante. Une annulation `active` en suit le modèle.
- **Déjà décidé** (session FEAT10, 2026-11-02) : `cancelled` est l'état de
  toute réservation retirée exprès, que ce soit la bibliothèque (copie perdue)
  ou l'élève qui la retire. La cause n'est pas stockée sur la réservation ;
  l'historique la donne, ici par l'acteur de l'événement : l'élève lui-même.
- **À trancher** :
  - si le personnel doit distinguer d'un coup d'œil une annulation par l'élève
    d'une annulation pour perte (le libellé « Hold cancelled: {Name} » de
    FEAT10 ne le dit pas) ;
  - si le bibliothécaire est prévenu quand un élève annule une réservation
    `active`, dont la copie est déjà mise de côté au comptoir ;
  - si l'élève peut réserver à nouveau aussitôt le même livre.
- **Hors périmètre** : l'annulation d'une réservation par le bibliothécaire à
  la place de l'élève. À reprendre si le comptoir en a besoin.

---

## Configuration initiale de l'application

- **Contenu** : le parcours de première installation, joué au premier démarrage
  (déjà évoqué par FEAT03 et FEAT08) : nommer la ou les bibliothèques, régler
  leurs règles de prêt, et **créer les maisons de l'école**. L'administrateur
  gère lui-même la liste des maisons (créer, renommer).
- **Déjà décidé** (session FEAT09, 2026-10-27) : en attendant, le champ
  « House » d'un compte élève (FEAT09 US-02) propose les maisons déjà utilisées
  dans `users.house` et accepte une valeur nouvelle. La liste gérée par
  l'administrateur remplacera ces suggestions.
- **À trancher** : ce que deviennent les maisons déjà saisies qui ne figurent
  pas dans la liste gérée, et si une maison peut être retirée alors que des
  élèves y sont.

---

## Dates de l'année scolaire

- **Contenu** : l'administrateur configure les dates de début et de fin de
  l'année scolaire (et, à terme, de ses trimestres : Autumn, Spring, Summer
  term). Ces dates deviennent la base du calcul des périodes des statistiques
  de la page d'accueil.
- **Déjà décidé** (session spec de la page d'accueil, 2026-12-13) : en
  attendant, les statistiques utilisent des périodes calendaires en cours — la
  semaine depuis lundi, le mois depuis le 1er, le trimestre civil, et
  l'**année scolaire depuis le 1er septembre**, règle fixe sans configuration.
- **À trancher** : si les trimestres scolaires remplacent le trimestre civil
  dans les statistiques, et ce qu'affiche une période qui tombe pendant les
  vacances.

---

## Expiration des réservations en attente

- **Contenu** : une réservation `pending` qui attend trop longtemps sans copie
  expire. Aujourd'hui elle attend indéfiniment (test *« US-03: a pending hold
  does not expire »*). Prévue au jalon J7 de la [roadmap](ROADMAP.md).
- **Existe déjà** : `HoldExpirationScheduler` fait expirer les réservations
  `active`, chaque nuit à 00:05 et au démarrage ;
  `HoldRepository.findByStatusAndCreatedDateBefore` existe mais n'est appelée
  par rien.
- **Déjà décidé** : la date d'expiration est figée à la création, dans une
  colonne `hold.expires_at`, et non recalculée depuis `created_date` au passage
  de l'ordonnanceur : réduire la durée ne doit pas faire expirer rétroactivement
  les réservations déjà posées ([ADR 0006](adr/0006-une-echeance-est-figee-a-sa-creation.md)).
  La durée ne peut pas être plus courte que la fenêtre de retrait.
- **À trancher** : la durée (5 semaines étaient prévues) et si elle est propre à
  chaque bibliothèque, comme les autres règles de prêt
  ([ADR 0005](adr/0005-les-regles-de-pret-sont-propres-a-chaque-bibliotheque.md)) ;
  la date donnée aux réservations `pending` déjà en file ; la notification
  `hold_expired` (voir « Notifications par email »).

---

## Archiver une bibliothèque

- **Contenu** : l'administrateur archive une bibliothèque qui ferme. Elle
  disparaît des sélecteurs et n'accepte plus de nouvel emprunt ni de
  réservation ; ses copies et son historique restent consultables. La
  suppression physique reste réservée à une bibliothèque créée par erreur, sans
  aucune copie ni réservation.
- **Déjà décidé** (conception multi-utilisateur) : archiver plutôt que
  « supprimer quand c'est vide ». Une bibliothèque dont une
  copie a servi ne se vide jamais : les copies ne sont supprimées que
  logiquement ([ADR 0001](adr/0001-suppression-logique-des-livres-et-des-copies.md)),
  et `copy.library_id` comme `hold.library_id` continuent de la référencer.
- **À trancher** : ce que deviennent les emprunts en cours et les réservations
  `pending` d'une bibliothèque archivée.

---

## Borrowings : l'état de la page dans l'adresse

- **Contenu** : l'adresse de Borrowings reflète toujours ce que la page
  affiche (onglet « Borrowed » / « On Hold », filtre, recherche, page), pour
  qu'elle se partage, se mette en favori et se recharge à l'identique, et que
  le retour arrière repasse d'un filtre à l'autre.
- **Existe déjà** (FEAT11 US-02) : Borrowings lit un seul paramètre,
  `?status=`, et seulement les filtres de l'onglet « Borrowed » (`overdue`,
  `borrowed`) ; toute autre valeur retombe sur « All Loans ». C'est une porte
  d'entrée pour le lien du tableau de bord, pas un reflet de la page : au
  premier changement de filtre ou d'onglet, le paramètre est retiré de
  l'adresse.
- **Revient sur** la décision « Amendé le 2026-12-14 » de
  [FEAT11 US-02](implementation/FEAT11-tableau-de-bord-accueil/US-02-retards-a-traiter/US-02-retards-a-traiter-spec.md),
  qui avait écarté ce reflet parce que l'adresse de Borrowings ouverte depuis le
  menu se mettrait à bouger. La règle « le premier clic efface l'adresse »
  serait remplacée.
- **À trancher** : `pushState` (chaque filtre est une étape d'historique) ou
  `replaceState` ; ce que fait un clic sur « Borrowings » dans le menu quand la
  page est déjà ouverte — Vaadin Router réutilise alors l'élément et n'appelle
  pas `onBeforeEnter` sur lui (NOTES de FEAT11).

---

## Les sessions survivent au redémarrage du backend en développement

- **Constat** (vérification de bout en bout de feat-12 US-02, 2026-12-16) : un
  navigateur connecté le reste après l'arrêt et la relance du backend par
  `./mvnw spring-boot:run`. Il a fallu se déconnecter à la main pour revoir
  l'écran de connexion de la nouvelle instance.
- **Cause** : `spring-boot-devtools` est une dépendance `runtime` de
  `server/pom.xml`. Sous `spring-boot:run`, devtools active
  `server.servlet.session.persistent=true` : Tomcat sérialise les sessions à
  l'arrêt dans un `SESSIONS.ser` (`/tmp/<hash>/servlet-sessions/`) et les
  recharge au démarrage. Dans un jar empaqueté, devtools est absent et les
  sessions sont bien perdues.
- **Ce qui est faux aujourd'hui** : le commentaire « Session Configuration » de
  `application.properties` dit que les sessions « are lost on every restart ».
- **Pourquoi bientôt** : le développement ne se comporte pas comme la
  production sur un point de sécurité. Une vérification qui compte sur un
  redémarrage pour fermer les sessions est trompée, comme celle du mode démo,
  où l'on bascule le même backend avec et sans `booksnap.demo.enabled`. Et des
  sessions authentifiées restent écrites en clair dans `/tmp`.
- **À trancher** : corriger seulement le commentaire, ou poser
  `server.servlet.session.persistent=false` pour que le développement se
  comporte comme la production. Faut-il garder devtools, et pour quoi ?
