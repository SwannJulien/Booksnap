# Perte d'un livre emprunté

Aujourd'hui, un livre emprunté qui ne reviendra jamais n'a pas de geste à lui :
le seul chemin est d'enregistrer un retour qui n'a pas eu lieu, puis de déclarer
la copie perdue. Une fois la feature livrée, un bibliothécaire ou un
administrateur **marque l'emprunt comme perdu** depuis la liste des emprunts :
l'emprunt est clos, la copie devient `lost` et disparaît du catalogue des
élèves, et l'historique de la copie garde la trace de la perte, jamais celle
d'un retour. Si c'était la dernière copie du livre dans sa bibliothèque, les
réservations qui y attendaient ce livre sont annulées, et le bibliothécaire
en est averti avant de confirmer.

Voir le glossaire : [Lost loan, Loan in progress, Loan, Copy, Hold, Cancelled
hold, History](../../GLOSSARY.md).

## Pourquoi maintenant

La désactivation d'un compte (FEAT09 US-05) est refusée tant que le compte a un
emprunt en cours. Pour un élève qui part sans rendre un livre qu'il a perdu,
ce geste est la seule issue. Il sert aussi, en dehors de tout départ, à l'élève
qui reste et qui a perdu un livre.

---

## Décisions valables pour toute la feature

- **Une perte est une fin d'emprunt distincte du retour.** L'emprunt ne passe
  jamais par « rendu » : l'historique ne doit pas affirmer qu'un livre est
  revenu. Rejeté : enregistrer un retour puis déclarer la copie perdue (le
  chemin actuel), qui enregistre un faux retour et, surtout, sert la file
  d'attente avec une copie qui n'existe pas (voir US-01, Contexte).
- **C'est un geste de comptoir : `LIBRARIAN` et `ADMIN`.** Comme le retour et
  comme « Declare lost » sur une copie
  ([règles accès §4.1](../../business-rules/REGLES-METIER-ACCES.md)). Rejeté :
  le réserver à l'`ADMIN`, qui obligerait le bibliothécaire à passer par lui
  pour chaque livre perdu.
- **Aucune sanction pour l'élève** : ni amende, ni remboursement, ni blocage.
  À reprendre au backlog si l'école le souhaite.

- **Une perte ne fait jamais « passer » une réservation d'une copie à une
  autre** : une réservation en attente vise un livre dans une bibliothèque, et
  la prochaine copie qui y revient la sert. Elle n'est annulée que lorsque sa
  bibliothèque n'a plus aucune copie non perdue du livre (US-02).

**Hors périmètre de la feature** : les sanctions ; le remboursement d'un livre
perdu ; la perte déclarée par l'élève lui-même (l'espace élève n'existe pas) ;
la notification par e-mail des élèves dont la réservation est annulée
([backlog, « Notifications par email »](../../BACKLOG.md#notifications-par-email)).

---

## User stories

L'ordre est l'ordre d'implémentation recommandé. Chaque story est vérifiable de
bout en bout seule et livrable sans la suivante ; sa section **Vérification de
bout en bout** décrit le parcours exact.

| # | Titre | Nature | Portée | Dépend de |
|---|---|---|---|---|
| [US-01](US-01-marquer-un-emprunt-perdu/US-01-marquer-un-emprunt-perdu-spec.md) | Marquer un emprunt comme perdu | feature | db + back + front | — |
| [US-02](US-02-annuler-les-reservations-sans-copie/US-02-annuler-les-reservations-sans-copie-spec.md) | Annuler les réservations que plus aucune copie ne peut servir | feature | db + back + front | US-01 |

À construire **avant** [FEAT09 US-05](../FEAT09-administration-des-comptes/US-05-desactiver-un-compte/US-05-desactiver-un-compte-spec.md),
dont le message de refus renvoie à ce geste.

---

## Préparation commune aux vérifications

- **Base** : `docker compose up -d db`.
- **Comptes** : le harnais de bout en bout (`npm run test:e2e` dans `web/`)
  fournit sur la base jetable `booksnap_e2e` le bibliothécaire
  `bob.johnson@example.com`, l'admin `alice.martin@example.com` et l'élève
  `clara.dupont@example.com`, mot de passe `E2E_PASSWORD`
  (`web/test/e2e/support/accounts.js`). Les autres élèves des fixtures (Daniel
  Smith, Emma Wilson…) n'ont pas de mot de passe.
- **Parcours manuel** : sur `booksnap_e2e`, avec un backend et un frontend
  pointés dessus
  ([guide technique](../../GUIDE-TECHNIQUE.md#environnement-des-vérifications-de-bout-en-bout)).
  Les prêts et les pertes laissent des lignes définitives dans
  `lifecycle_event` ; la base de développement n'est pas le bon endroit.
- **Nettoyage** : rien sur `booksnap_e2e`, reconstruite à chaque exécution.

---

## Points de vigilance connus

- **`copy.status` appartient aux triggers** (`.claude/CLAUDE.md`, « Copy status
  is owned by database triggers ») : après une écriture sur `borrowing`,
  l'entité `Copy` en mémoire est périmée.
- **`lifecycle_event` est en ajout seul** : les tests d'intégration qui créent
  prêts et pertes doivent annuler leurs écritures.
