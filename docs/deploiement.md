# Déploiement de la démo publique

La démo tourne sur une instance Lightsail (Paris, Ubuntu 24.04, 2 Go de RAM + 2 Go
de swap, Docker), à l'adresse `https://booksnap.swannjn.fr`. Le sous-domaine est un
enregistrement `A` vers l'IP statique, dans la zone DNS de `swannjn.fr` chez
Scaleway. Le firewall Lightsail n'ouvre que 80, 443 et 22 (depuis une seule IP).
L'instance est aussi dans le tailnet Tailscale (`tag:booksnap`) : c'est par là que
passent le déploiement continu et, au besoin, le SSH.

## Ce qui tourne

`docker-compose.prod.yml`, quatre services :

| Service | Rôle |
|---|---|
| `caddy` | Seul service exposé (80, 443). Obtient et renouvelle le certificat Let's Encrypt, envoie `/api/*` au backend et le reste au frontend. |
| `frontend` | nginx qui sert le build Vite (`web/Dockerfile`). Appelle `/api` sur sa propre origine. |
| `backend` | Spring Boot, profil `prod` (`application-prod.properties`), mode démo activé, `-Xmx512m`. |
| `db` | PostgreSQL 16, conteneur `booksnap-postgres`, aucun port publié. |

Le profil `prod` coupe `show-sql`, passe les logs de `net.booksnap` en `INFO`, rend
le cookie de session `Secure`, vide la liste CORS (une seule origine) et fait
confiance aux en-têtes `X-Forwarded-*` de Caddy. `/actuator/health` n'est pas
transmis par Caddy : il ne se consulte que depuis l'instance.

## Première installation

Sur l'instance, en `ubuntu` :

```bash
git clone https://github.com/SwannJulien/Booksnap.git ~/booksnap
cd ~/booksnap
cp .env.prod.example .env
nano .env                       # POSTGRES_PASSWORD : openssl rand -base64 24
chmod 600 .env

docker compose up -d --build    # .env fait pointer docker compose sur docker-compose.prod.yml
docker compose ps               # attendre que backend soit (healthy), ~1 min
```

Le premier démarrage du backend construit le schéma (Flyway). Il n'y a encore aucun
compte : le backend prévient dans ses logs qu'aucun administrateur n'existe, c'est
attendu. Charger ensuite le jeu de démo, puis redémarrer le backend :

```bash
server/scripts/reset-dev-db.sh --yes
docker compose restart backend
```

Caddy demande le certificat à son premier démarrage. Si le DNS ne pointait pas
encore vers l'instance, `docker compose logs caddy` le dit ; `docker compose restart
caddy` relance la demande.

## Réinitialisation horaire

`deploy/reset-demo.sh` recharge le jeu de démo, daté du jour, puis redémarre le
backend, ce qui ferme toutes les sessions (ADR 0014). La démo est indisponible
pendant le redémarrage, une trentaine de secondes. Il tourne chaque heure depuis la
crontab de `ubuntu` (`crontab -e`) :

```
0 * * * * /home/ubuntu/booksnap/deploy/reset-demo.sh 2>&1 | logger -t booksnap-reset
```

Ses passages se lisent avec `journalctl -t booksnap-reset`.

## Déploiement continu

`.github/workflows/deploy.yml` part quand la CI passe sur un push sur `main` (ou à la
main, depuis l'onglet Actions, sur `main`) :

1. Il construit les deux images et les pousse sur GHCR, étiquetées avec le SHA du
   commit et `latest`.
2. Il rejoint le tailnet avec une clé éphémère (`tag:ci`) et se connecte en SSH à
   l'instance avec la clé de déploiement. Dans `~/.ssh/authorized_keys`, cette clé a
   pour commande forcée `deploy/deploy.sh` : elle ne peut rien faire d'autre que
   déployer un SHA.
3. `deploy.sh` met le dépôt de l'instance sur ce commit, écrit le SHA dans
   `IMAGE_TAG` (`.env`), tire les images et relance la pile en attendant que tout
   soit `healthy`. Sinon il affiche les logs du backend et le workflow échoue.
4. Le workflow vérifie enfin que le site et `/api/v1/demo-mode` répondent.

`deploy.sh` et `reset-demo.sh` prennent le même verrou : ils ne se chevauchent pas.

### Ce qu'il faut côté GitHub

Environnement `demo` (Settings → Environments), limité à la branche `main` :

| Nom | Type | Contenu |
|---|---|---|
| `TS_OAUTH_CLIENT_ID`, `TS_OAUTH_SECRET` | secrets | client OAuth Tailscale, scope *Auth Keys* en écriture, tag `tag:ci` |
| `DEPLOY_SSH_KEY` | secret | clé privée de déploiement |
| `DEPLOY_KNOWN_HOSTS` | secret | `ssh-keyscan` de l'IP Tailscale de l'instance |
| `DEPLOY_HOST` | variable | IP Tailscale de l'instance (`100.x.y.z`) |

Les paquets `booksnap-backend` et `booksnap-frontend` sont publics sur GHCR :
l'instance les tire sans identifiants.

### Politique Tailscale

`tag:ci` n'atteint que le port 22 de l'instance, et l'instance n'atteint rien :

```json
"tagOwners": {
  "tag:ci":       ["autogroup:admin"],
  "tag:booksnap": ["autogroup:admin"]
},
"grants": [
  { "src": ["autogroup:member"], "dst": ["*"],            "ip": ["*"] },
  { "src": ["tag:ci"],           "dst": ["tag:booksnap"], "ip": ["tcp:22"] }
]
```

## Revenir en arrière

Relancer `deploy.sh` sur l'instance avec le SHA d'un commit précédent de `main` :

```bash
~/booksnap/deploy/deploy.sh <sha>
```

Les migrations Flyway ne se défont pas : revenir avant une migration demande une
base reconstruite.

## Diagnostiquer

```bash
docker compose ps
docker compose logs -f backend          # ou caddy, frontend, db
docker exec booksnap-backend wget -qO- localhost:8080/actuator/health
free -h; df -h /
```

Les logs Docker sont limités à 3 × 10 Mo par service.
