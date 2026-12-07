#!/usr/bin/env bash
# Starts N.O.V.A. LearnAI in the codespace on port 8080. Runs on every start of the codespace.
# Log: /tmp/nova.log. Restart after a rebuild: bash .devcontainer/start.sh
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=$PWD
INFO="$ROOT/CODESPACE.md"

set -a
# shellcheck disable=SC1091
. .devcontainer/.secrets.env
set +a

jar=$(find be/target -maxdepth 1 -name '*.jar' ! -name '*original*' 2>/dev/null | head -n 1)
if [ -z "$jar" ] || [ ! -f frontend/dist/index.html ]; then
    bash .devcontainer/build.sh
    jar=$(find be/target -maxdepth 1 -name '*.jar' ! -name '*original*' | head -n 1)
fi

echo "== Waiting for MySQL"
for _ in $(seq 1 90); do
    if (echo > /dev/tcp/127.0.0.1/3306) 2>/dev/null; then break; fi
    sleep 2
done
if ! (echo > /dev/tcp/127.0.0.1/3306) 2>/dev/null; then
    echo "MySQL did not start. See the db container log (Command Palette: Codespaces: View Creation Log)." >&2
    exit 1
fi

if [ -n "${CODESPACE_NAME:-}" ]; then
    url="https://${CODESPACE_NAME}-8080.${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN:-app.github.dev}"
else
    url="http://localhost:8080"
fi

export DB_URL="jdbc:mysql://127.0.0.1:3306/capilearnai?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8"
export DB_USERNAME=capilearn_user
export FRONTEND_DIST="$ROOT/frontend/dist"
# The Codespaces proxy rewrites the Origin header of forwarded requests to http://localhost:8080.
export CORS_ALLOWED_ORIGINS="$url,http://localhost:8080"
if [ -n "${GROQ_API_KEY:-}" ]; then
    export AI_PROVIDER=openai OPENAI_BASE_URL=https://api.groq.com/openai/v1 OPENAI_API_KEY="$GROQ_API_KEY"
    export AI_MAX_MATERIAL_CHARS=12000
    ai="On (Groq)"
else
    export AI_PROVIDER=none
    ai="Off. To turn it on, add a free Groq key as the Codespaces secret GROQ_API_KEY (see below), then restart the codespace."
fi

pkill -f 'java .*be/target/.*\.jar' 2>/dev/null || true
echo "== Starting N.O.V.A. LearnAI"
setsid nohup java -Xmx1g -XX:+UseSerialGC -jar "$jar" > /tmp/nova.log 2>&1 < /dev/null &

ok=no
for _ in $(seq 1 90); do
    if curl -fs -o /dev/null http://127.0.0.1:8080/api/health; then ok=yes; break; fi
    sleep 2
done

# Try to make the site public so anyone with the link can open it (falls back to manual steps).
public=no
if [ "$ok" = yes ] && [ -n "${CODESPACE_NAME:-}" ] && command -v gh > /dev/null; then
    if gh codespace ports visibility 8080:public -c "$CODESPACE_NAME" > /dev/null 2>&1; then public=yes; fi
fi

{
    echo "# N.O.V.A. LearnAI is running in this codespace"
    echo
    if [ "$ok" = yes ]; then
        echo "**Site address:** $url"
    else
        echo "**The server did not start.** See the log: \`tail -n 80 /tmp/nova.log\`"
    fi
    echo
    if [ "$public" = yes ]; then
        echo "The address is **public**: anyone with the link can open it while this codespace is running."
    else
        echo "To let other people open it: open the **Ports** tab (bottom panel), right-click port **8080** →"
        echo "**Port Visibility** → **Public**. Until then only you (signed in to GitHub) can open it."
    fi
    echo
    echo "**Teacher sign-up code:** \`$TEACHER_SIGNUP_CODE\` (needed to register a teacher account)"
    echo
    echo "**AI:** $ai"
    echo
    echo "## Good to know"
    echo "- This is a fresh, empty database: register a teacher, create a course, then register students."
    echo "- The site runs only while the codespace runs. It stops after a period without activity in this editor"
    echo "  (30 minutes by default; up to 4 hours in GitHub Settings → Codespaces → Default idle timeout)."
    echo "  Free accounts get about 60 hours a month on this machine size. Stop it when you are done:"
    echo "  github.com/codespaces → … → Stop codespace."
    echo "- Groq key: create one free at https://console.groq.com/keys, then add it in GitHub Settings →"
    echo "  Codespaces → Secrets as **GROQ_API_KEY** with access to this repository."
    echo "- After changing code: \`bash .devcontainer/build.sh && bash .devcontainer/start.sh\`"
} > "$INFO"

cat "$INFO"
[ "$ok" = yes ]
