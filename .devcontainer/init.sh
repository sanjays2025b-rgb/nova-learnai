#!/usr/bin/env bash
# Runs before the codespace containers start. Creates random passwords once and keeps them in
# .devcontainer/.secrets.env (ignored by Git), so nothing secret is stored in the repository.
set -euo pipefail
cd "$(dirname "$0")"
[ -f .secrets.env ] && exit 0
rand() { LC_ALL=C tr -dc "$1" < /dev/urandom | head -c "$2" || true; }
db_password=$(rand 'A-Za-z0-9' 32)
jwt_secret=$(rand 'A-Za-z0-9' 64)
code=$(rand 'A-HJ-NP-Z2-9' 8)
umask 077
cat > .secrets.env <<SECRETS
MYSQL_PASSWORD=$db_password
DB_PASSWORD=$db_password
JWT_SECRET=$jwt_secret
TEACHER_SIGNUP_CODE=${code:0:4}-${code:4:4}
SECRETS
echo "Created .devcontainer/.secrets.env with new random passwords."
