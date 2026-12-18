# Tableau de bord cliquable

Les compteurs de l'accueil deviennent des portes d'entrée : chaque carte ouvre la liste
qu'elle compte, déjà filtrée (Catalog, ou Borrowings sur le bon onglet et le bon filtre).
La même branche porte la reprise visuelle du tableau de bord (couleurs, mobile), qui ne
change aucun comportement et n'a donc pas de story.

## Why now

Un chiffre sans accès à ce qu'il compte oblige à refaire le filtre à la main dans
Borrowings ; et le tableau de bord, pensé pour le bureau, est coupé et trop serré sur
téléphone.

---

## Decisions that span the whole feature

- **Pas de filtre par bibliothèque hors de l'accueil** — une carte ouvre la liste de
  toutes les bibliothèques ; voir US-01.

**Out of scope for this feature** : un filtre par bibliothèque dans Borrowings ou Catalog.

---

## User stories

| # | Title | Kind | Scope | Depends on |
|---|---|---|---|---|
| [US-01](US-01-cartes-cliquables/US-01-cartes-cliquables-spec.md) | Chaque carte du tableau de bord ouvre la liste qu'elle compte | feature | front | — |
| [US-02](US-02-sans-moins-empruntes/US-02-sans-moins-empruntes-spec.md) | Le tableau de bord ne montre plus les livres les moins empruntés | feature | back + front | — |

---

## Shared setup for verification

`server/scripts/reset-dev-db.sh --yes`, backend `:8080`, `npm run dev` dans `web/`,
`librarian@example.com` / `booksnap-librarian`.

---

## Known hazards

- `booksnap_e2e` est partagé entre les specs : pas de total absolu sur "All libraries".
