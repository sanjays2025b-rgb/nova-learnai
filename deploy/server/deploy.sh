#!/usr/bin/env bash
# Installs or updates N.O.V.A. LearnAI on an Ubuntu server (made for Oracle Cloud's Always Free machines).
# "Publish to server.bat" on the teacher's computer uploads a release to /opt/nova/app and runs this script.
# Safe to run again: it only installs what is missing, asks the setup questions once (or with --reconfigure),
# and keeps the settings and secrets in /etc/nova/nova.env (readable by root only).
set -euo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONF_DIR=/etc/nova
ENV_FILE=$CONF_DIR/nova.env
CADDYFILE=$CONF_DIR/Caddyfile
BACKUP_DIR=/var/backups/nova
IMPORT_FILE=/opt/nova/import.sql
RECONFIGURE=false
[ "${1:-}" = "--reconfigure" ] && RECONFIGURE=true

say()  { printf '\n\033[1;36m== %s\033[0m\n' "$*"; }
info() { printf '%s\n' "$*"; }
warn() { printf '\033[1;33m%s\033[0m\n' "$*"; }
die()  { printf '\n\033[1;31m%s\033[0m\n' "$*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "Run this with sudo."
# shellcheck disable=SC1091
. /etc/os-release
[ "${ID:-}" = "ubuntu" ] || die "This script is made for Ubuntu (this server runs ${PRETTY_NAME:-something else})."
compose() { docker compose --project-directory "$APP_DIR" -f "$APP_DIR/docker-compose.yml" --env-file "$ENV_FILE" "$@"; }

# ------------------------------------------------------------------ 1. Docker
if ! command -v docker >/dev/null 2>&1 || ! docker compose version >/dev/null 2>&1; then
    say "Installing Docker (a few minutes, once)"
    export DEBIAN_FRONTEND=noninteractive
    apt-get update -y
    apt-get install -y ca-certificates curl openssl
    if ! apt-get install -y docker.io docker-compose-v2; then
        warn "Ubuntu's Docker packages were not available; using Docker's official install script."
        curl -fsSL https://get.docker.com -o /tmp/get-docker.sh
        sh /tmp/get-docker.sh
        rm -f /tmp/get-docker.sh
    fi
fi
systemctl enable --now docker >/dev/null
command -v openssl >/dev/null || apt-get install -y openssl

# ------------------------------------------------------------------ 2. Firewall (Oracle's Ubuntu images block 80/443)
RULES=/etc/iptables/rules.v4
for proto_port in tcp:80 tcp:443 udp:443; do
    proto=${proto_port%%:*}; port=${proto_port##*:}
    if ! iptables -C INPUT -p "$proto" --dport "$port" -j ACCEPT 2>/dev/null; then
        iptables -I INPUT 1 -p "$proto" --dport "$port" -j ACCEPT
    fi
done
# Keep the rules after a restart. Only these lines are added, so Docker's own rules are not saved by mistake.
if [ -f "$RULES" ] && ! grep -q 'nova-web' "$RULES"; then
    sed -i '0,/^-A INPUT/s//-A INPUT -p tcp -m multiport --dports 80,443 -m comment --comment nova-web -j ACCEPT\n-A INPUT -p udp --dport 443 -m comment --comment nova-web -j ACCEPT\n&/' "$RULES"
fi

# ------------------------------------------------------------------ 3. Memory: add swap on small machines
MEM_MB=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo)
if [ "$MEM_MB" -lt 3000 ] && ! swapon --show | grep -q .; then
    say "Adding 2 GB of swap (this machine has ${MEM_MB} MB of memory)"
    fallocate -l 2G /swapfile || dd if=/dev/zero of=/swapfile bs=1M count=2048
    chmod 600 /swapfile
    mkswap /swapfile >/dev/null
    swapon /swapfile
    grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

# ------------------------------------------------------------------ 4. Settings (asked once)
random_hex() { openssl rand -hex "$1"; }
teacher_code() {
    local alphabet=ABCDEFGHJKMNPQRSTUVWXYZ23456789 code="" i
    for i in 1 2 3 4 5 6 7 8; do
        code+=${alphabet:$(( $(od -An -N2 -tu2 /dev/urandom) % ${#alphabet} )):1}
        [ "$i" -eq 4 ] && code+="-"
    done
    printf '%s' "$code"
}
public_ip() {
    curl -fsS --max-time 10 https://checkip.amazonaws.com 2>/dev/null | tr -d '[:space:]' \
        || curl -fsS --max-time 10 https://api.ipify.org 2>/dev/null
}
# Sends a request with a secret header without putting the secret on a command line (visible to other users).
curl_with_bearer() {
    local key=$1 url=$2 header
    header=$(mktemp)
    chmod 600 "$header"
    printf 'Authorization: Bearer %s\n' "$key" > "$header"
    curl -sS --max-time 20 -o /dev/null -w '%{http_code}' -H @"$header" "$url" || true
    rm -f "$header"
}
set_var() { # set_var NAME VALUE: writes or replaces one line in the settings file
    local name=$1 value=$2 tmp
    tmp=$(mktemp)
    grep -v "^${name}=" "$ENV_FILE" > "$tmp" || true
    printf '%s=%s\n' "$name" "$value" >> "$tmp"
    install -m 600 -o root -g root "$tmp" "$ENV_FILE"
    rm -f "$tmp"
}

mkdir -p "$CONF_DIR"
chmod 700 "$CONF_DIR"
if [ ! -f "$ENV_FILE" ] || $RECONFIGURE; then
    say "Setting up (answers are saved in $ENV_FILE, readable only by root)"
    [ -f "$ENV_FILE" ] || install -m 600 -o root -g root /dev/null "$ENV_FILE"
    # shellcheck disable=SC1090
    . "$ENV_FILE"
    [ -n "${DB_PASSWORD:-}" ]         || set_var DB_PASSWORD "$(random_hex 24)"
    [ -n "${DB_ROOT_PASSWORD:-}" ]    || set_var DB_ROOT_PASSWORD "$(random_hex 24)"
    [ -n "${JWT_SECRET:-}" ]          || set_var JWT_SECRET "$(random_hex 48)"
    [ -n "${TEACHER_SIGNUP_CODE:-}" ] || set_var TEACHER_SIGNUP_CODE "$(teacher_code)"

    info ""
    info "1) The AI: N.O.V.A. LearnAI uses Groq's free plan. Create a key at https://console.groq.com/keys"
    while true; do
        read -rsp "   Paste your Groq API key (starts with gsk_; it stays hidden while you paste): " key; echo
        key=$(printf '%s' "$key" | tr -d '[:space:]')
        if [ -z "$key" ] && [ -n "${OPENAI_API_KEY:-}" ]; then key=$OPENAI_API_KEY; info "   Keeping the saved key."; fi
        [ -n "$key" ] || { warn "   A key is needed for the AI. (Press Ctrl+C to stop.)"; continue; }
        code=$(curl_with_bearer "$key" https://api.groq.com/openai/v1/models)
        case "$code" in
            200) info "   Key works."; break ;;
            401|403) warn "   Groq rejected that key. Copy it again from console.groq.com/keys." ;;
            *) warn "   Could not check the key with Groq (HTTP $code). Saving it anyway."; break ;;
        esac
    done
    set_var OPENAI_API_KEY "$key"
    set_var AI_PROVIDER openai

    info ""
    info "2) The web address. Free option: a DuckDNS name (https://www.duckdns.org: sign in, add a name,"
    info "   and copy the token at the top of the page). Or leave it empty to use this server's IP address."
    read -rp "   DuckDNS name (just the name, e.g. novalearn), or Enter for the IP address: " duck
    duck=$(printf '%s' "$duck" | tr '[:upper:]' '[:lower:]' | sed 's/\.duckdns\.org$//; s/[^a-z0-9-]//g')
    IP=$(public_ip || true)
    [ -n "$IP" ] || die "Could not find this server's public IP address. Check its internet connection."
    if [ -n "$duck" ]; then
        read -rsp "   DuckDNS token (hidden): " token; echo
        token=$(printf '%s' "$token" | tr -d '[:space:]')
        cfg=$(mktemp); chmod 600 "$cfg"
        printf 'url = "https://www.duckdns.org/update?domains=%s&token=%s&ip=%s"\n' "$duck" "$token" "$IP" > "$cfg"
        answer=$(curl -fsS --max-time 20 -K "$cfg" || true)
        rm -f "$cfg"
        [ "$answer" = "OK" ] || die "DuckDNS did not accept the name or token (it answered '${answer:-nothing}'). Check both and run: sudo bash $APP_DIR/server/deploy.sh --reconfigure"
        set_var SITE_HOST "$duck.duckdns.org"
        set_var DUCKDNS_TOKEN "$token"
    else
        set_var SITE_HOST "$IP"
        set_var DUCKDNS_TOKEN ""
    fi
    read -rp "   Email for certificate notices (optional, Enter to skip): " email
    set_var ACME_EMAIL "$(printf '%s' "$email" | tr -d '[:space:]')"
fi
# shellcheck disable=SC1090
. "$ENV_FILE"
set_var SITE_URL "https://$SITE_HOST"
# Memory for Java and MySQL, from the machine's size.
if [ "$MEM_MB" -lt 2000 ]; then set_var JAVA_OPTS "-Xmx384m -XX:+UseSerialGC"; set_var DB_BUFFER_POOL 64M
elif [ "$MEM_MB" -lt 6000 ]; then set_var JAVA_OPTS "-Xmx768m"; set_var DB_BUFFER_POOL 256M
else set_var JAVA_OPTS "-Xms2g -Xmx2g"; set_var DB_BUFFER_POOL 1G; fi
# shellcheck disable=SC1090
. "$ENV_FILE"

# ------------------------------------------------------------------ 5. HTTPS (Caddy gets and renews the certificate)
{
    printf '{\n'
    [ -n "${ACME_EMAIL:-}" ] && printf '\temail %s\n' "$ACME_EMAIL"
    # Browsers don't name an IP address when they connect, so tell Caddy which certificate to use then.
    [[ "$SITE_HOST" =~ ^[0-9.]+$ ]] && printf '\tdefault_sni %s\n' "$SITE_HOST"
    printf '}\n\n'
    if [[ "$SITE_HOST" =~ ^[0-9.]+$ ]]; then
        # A plain IP address: Let's Encrypt issues these only as short-lived (6-day) certificates; Caddy renews them.
        printf '%s {\n\ttls {\n\t\tissuer acme {\n\t\t\tprofile shortlived\n\t\t}\n\t}\n' "$SITE_HOST"
    else
        printf '%s {\n' "$SITE_HOST"
    fi
    cat <<'CADDY'
	# Compress pages and files, but never the chat stream (it must arrive as it is written).
	encode zstd gzip {
		match {
			header Content-Type text/html*
			header Content-Type text/css*
			header Content-Type text/javascript*
			header Content-Type application/javascript*
			header Content-Type application/json*
			header Content-Type application/wasm*
			header Content-Type image/svg+xml*
		}
	}
	reverse_proxy app:8080 {
		flush_interval -1
	}
	header {
		Strict-Transport-Security "max-age=31536000"
		X-Content-Type-Options nosniff
		Referrer-Policy strict-origin-when-cross-origin
		-Server
	}
}
CADDY
} > "$CADDYFILE.new"
mv "$CADDYFILE.new" "$CADDYFILE"
chmod 644 "$CADDYFILE"

# ------------------------------------------------------------------ 6. Start (and bring over the laptop's data once)
say "Starting N.O.V.A. LearnAI"
cd "$APP_DIR"
compose build --pull
compose up -d db
info "Waiting for the database..."
for _ in $(seq 1 90); do
    [ "$(docker inspect -f '{{.State.Health.Status}}' "$(compose ps -q db)" 2>/dev/null)" = "healthy" ] && break
    sleep 2
done
# shellcheck disable=SC2016  # $MYSQL_ROOT_PASSWORD is expanded inside the database container
db_sql() { compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N capilearnai'; }
if [ -f "$IMPORT_FILE" ]; then
    tables=$(echo "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='capilearnai';" | db_sql)
    if [ "$tables" = "0" ]; then
        say "Copying your courses, accounts and marks from the laptop"
        db_sql < "$IMPORT_FILE"
        info "Done."
    else
        warn "The server already has data, so the laptop's copy was NOT imported (nothing was overwritten)."
    fi
    rm -f "$IMPORT_FILE"
fi
compose up -d --remove-orphans

info "Waiting for the site to answer (the first start also gets the HTTPS certificate)..."
ok=false
for _ in $(seq 1 60); do
    if curl -fsS --max-time 5 --resolve "$SITE_HOST:443:127.0.0.1" "https://$SITE_HOST/api/health" >/dev/null 2>&1; then
        ok=true; break
    fi
    sleep 5
done

# ------------------------------------------------------------------ 7. Nightly backups
install -d -m 700 "$BACKUP_DIR"
cat > /etc/cron.d/nova-backup <<CRON
# N.O.V.A. LearnAI: back up the database every night at 02:30 (server time); keeps 14.
30 2 * * * root /bin/bash $APP_DIR/server/backup.sh >> /var/log/nova-backup.log 2>&1
CRON
chmod 644 /etc/cron.d/nova-backup
docker image prune -f >/dev/null 2>&1 || true

if $ok; then
    printf '\n\033[1;32m  ================================================================\n'
    printf '   N.O.V.A. LearnAI is online at:  %s\n' "$SITE_URL"
    printf '   Teacher sign-up code:           %s\n' "$TEACHER_SIGNUP_CODE"
    printf '  ================================================================\033[0m\n'
else
    warn "The site did not answer over HTTPS yet. Most often this means ports 80 and 443 are still closed in"
    warn "Oracle's Security List (Networking > Virtual cloud networks > your network > Security Lists > Add Ingress Rules)."
    warn "Recent messages from the HTTPS service:"
    compose logs --tail 25 caddy || true
    exit 1
fi
