# Accueil du mode démo

En mode démo, l'écran de connexion devient une page d'accueil : il présente la démo à
un visiteur qui ne connaît pas Booksnap, lui dit ce qu'il peut y faire, et lui propose
les deux comptes démo. Le formulaire email / mot de passe n'y apparaît plus.

## Why now

La démo est en ligne depuis feat-13. Son premier écran est aujourd'hui l'écran de
connexion d'une école, avec un formulaire que le visiteur ne peut pas utiliser (il n'a
pas de compte) et deux boutons qui ne disent pas ce qu'on trouvera derrière.

---

## Decisions that span the whole feature

Une seule histoire : voir US-01.

**Out of scope for this feature**: l'écran de connexion hors mode démo, qui ne change pas.

---

## User stories

| # | Title | Kind | Scope | Depends on |
|---|---|---|---|---|
| [US-01](US-01-accueil-demo/US-01-accueil-demo-spec.md) | En mode démo, l'écran de connexion accueille le visiteur | feature | front | — |

---

## Shared setup for verification

Une instance en mode démo : le backend lancé avec `--booksnap.demo.enabled=true` sur la
base de développement chargée par `server/scripts/reset-dev-db.sh --yes`, et `npm run dev`
dans `web/`.

---

## Known hazards

- Les tests e2e du mode démo tournent sur l'instance `:8181`/`:5181` et se connectent par
  les boutons « Sign in as … » (`demo-account-protection.spec.js`, `covers.spec.js`) :
  leur nom accessible ne doit pas changer. Un test qui passerait par le formulaire
  (`support/sign-in.js`) sur cette instance ne trouverait plus `#email`.
