#!/usr/bin/env bash
# Nightly database backup for N.O.V.A. LearnAI (installed as /etc/cron.d/nova-backup by deploy.sh).
# Keeps the 14 newest backups in /var/backups/nova. To restore one, see README.md (Free public server).
set -euo pipefail
APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKUP_DIR=/var/backups/nova
install -d -m 700 "$BACKUP_DIR"
out="$BACKUP_DIR/nova-$(date +%Y-%m-%d-%H%M).sql.gz"
# shellcheck disable=SC2016  # $MYSQL_ROOT_PASSWORD is expanded inside the database container
docker compose --project-directory "$APP_DIR" -f "$APP_DIR/docker-compose.yml" --env-file /etc/nova/nova.env \
    exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --no-tablespaces --default-character-set=utf8mb4 capilearnai' \
    | gzip > "$out.partial"
mv "$out.partial" "$out"
chmod 600 "$out"
# shellcheck disable=SC2012  # the names are our own (nova-DATE.sql.gz)
ls -1t "$BACKUP_DIR"/nova-*.sql.gz | tail -n +15 | xargs -r rm -f
echo "$(date '+%F %T') backed up to $out"
