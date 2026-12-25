# Deploying LaunchKit

Every push to `main` tests the code, runs both images behind the real Nginx site with a real Postgres, and
pushes them to GHCR. Once `DEPLOY_ENABLED` is `true` it also starts them on the server, waits for
`/api/health`, and rolls back if it doesn't come up.

## One-time setup

### 1. Database

Open `psql` in the shared Postgres container as its administrator:

```bash
docker exec -it <postgres-container> psql -U <administrator>
```

```sql
CREATE ROLE launchkit LOGIN;
\password launchkit
CREATE DATABASE launchkit OWNER launchkit;
REVOKE CONNECT ON DATABASE launchkit FROM PUBLIC;
SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = 'launchkit';
```

The last line must answer `f | f`. LaunchKit refuses to start otherwise. It creates its own tables.

### 2. Folder and settings

No output from the second command means the ports are free:

```bash
sudo mkdir -p /opt/apps/launchkit && sudo chown "$USER" /opt/apps/launchkit
```

```bash
ss -ltn | grep -E ':(8082|8092)\b'
```

Copy `.env.example` to `/opt/apps/launchkit/.env`, fill it in, and keep it private:

```bash
chmod 600 /opt/apps/launchkit/.env
```

### 3. Nginx and Cloudflare

Copy `nginx/launchkit.ikechi.dev.conf` to `/etc/nginx/sites-available/launchkit.ikechi.dev`, then:

```bash
sudo ln -s /etc/nginx/sites-available/launchkit.ikechi.dev /etc/nginx/sites-enabled/launchkit.ikechi.dev
```

```bash
sudo nginx -t && sudo systemctl reload nginx
```

In Cloudflare, add a proxied DNS record for `launchkit`, and a cache rule that bypasses `/api/*`.

### 4. Stripe

In test mode, add a webhook for `https://launchkit.ikechi.dev/api/v1/stripe/webhook` with the events
`customer.subscription.created`, `customer.subscription.updated` and `customer.subscription.deleted`. Its
signing secret goes into `.env` as `STRIPE_WEBHOOK_SECRET`.

### 5. GitHub

Under Settings → Secrets and variables → Actions, add the **secrets** `SSH_HOST`, `SSH_USER`, `SSH_KEY` and
`SSH_KNOWN_HOSTS`. After the first push has built the images, make the packages `launchkit-backend` and
`launchkit-frontend` public, unless the server is already logged in to GHCR with access to them.

### 6. Turn it on

Add the **variable** `DEPLOY_ENABLED` with the value `true`, then run the CI/CD workflow again. This also
starts the scheduled check of the live site.

## Operating

```bash
cd /opt/apps/launchkit
cat .current-tag .previous-tag     # what is running, what a rollback returns to
./deploy.sh --rollback             # manual rollback
docker compose logs -f backend
```
