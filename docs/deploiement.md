# Déploiement de la démo publique

La démo tourne sur une instance Lightsail (Paris, Ubuntu 24.04, 2 Go de RAM + 2 Go
de swap, Docker), à l'adresse `https://booksnap.swannjn.fr`. Le sous-domaine est un
enregistrement `A` vers l'IP statique, dans la zone DNS de `swannjn.fr` chez
Scaleway. Le firewall Lightsail n'ouvre que 80, 443 et 22 (depuis une seule IP).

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

## Réinitialiser la démo

Même commande que ci-dessus : `reset-dev-db.sh --yes` recharge le jeu de démo, daté
du jour, et le redémarrage du backend ferme toutes les sessions (ADR 0014).

## Mettre à jour à la main

```bash
cd ~/booksnap && git pull
docker compose up -d --build
```

Les migrations Flyway s'appliquent au démarrage du backend.

## Diagnostiquer

```bash
docker compose ps
docker compose logs -f backend          # ou caddy, frontend, db
docker exec booksnap-backend wget -qO- localhost:8080/actuator/health
free -h; df -h /
```

Les logs Docker sont limités à 3 × 10 Mo par service.
