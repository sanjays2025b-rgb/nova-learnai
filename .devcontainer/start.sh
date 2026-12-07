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
if [ -n "${GEMINI_API_KEY:-}" ]; then
    # Google Gemini through its OpenAI-compatible API. Flash-Lite first: on the free tier the bigger Flash models are
    # often overloaded (503) or very slow, while Flash-Lite answers in seconds. The newest Flash is the last fallback.
    base=https://generativelanguage.googleapis.com/v1beta/openai
    listed=$(curl -fs -H "Authorization: Bearer $GEMINI_API_KEY" "$base/models" \
        | grep -o '"id": *"[^"]*"' | sed 's/.*"\([^"]*\)"$/\1/' || true)
    lite=$(printf '%s\n' "$listed" | grep -E '^(models/)?gemini-[0-9.]+-flash-lite$' | sort -Vr | head -n 1 || true)
    lite_latest=$(printf '%s\n' "$listed" | grep -E '^(models/)?gemini-flash-lite-latest$' | head -n 1 || true)
    flash=$(printf '%s\n' "$listed" | grep -E '^(models/)?gemini-[0-9.]+-flash$' | sort -Vr | head -n 1 || true)
    models=$(printf '%s\n%s\n%s\n' "$lite" "$lite_latest" "$flash" | grep . | paste -sd, - || true)
    if [ -z "$models" ]; then
        models=$(printf '%s\n' "$listed" | grep -i flash | grep -viE 'image|tts|audio|live|embed' | head -n 3 | paste -sd, - || true)
    fi
    export AI_PROVIDER=openai OPENAI_BASE_URL="$base" OPENAI_API_KEY="$GEMINI_API_KEY" OPENAI_MODELS="${models:-gemini-flash-lite-latest}"
    export AI_MAX_MATERIAL_CHARS=12000
    ai="On (Google Gemini: $OPENAI_MODELS)"
elif [ -n "${GROQ_API_KEY:-}" ]; then
    export AI_PROVIDER=openai OPENAI_BASE_URL=https://api.groq.com/openai/v1 OPENAI_API_KEY="$GROQ_API_KEY"
    export AI_MAX_MATERIAL_CHARS=12000
    ai="On (Groq)"
else
    export AI_PROVIDER=none
    ai="Off. To turn it on, add a free Gemini or Groq key as a Codespaces secret (see below), then restart the codespace."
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
    echo "- AI key (free, pick one): Gemini at https://aistudio.google.com/apikey saved as **GEMINI_API_KEY**, or Groq at"
    echo "  https://console.groq.com/keys saved as **GROQ_API_KEY**, in GitHub Settings → Codespaces → Secrets with access"
    echo "  to this repository. Then restart the codespace."
    echo "- After changing code: \`bash .devcontainer/build.sh && bash .devcontainer/start.sh\`"
} > "$INFO"

cat "$INFO"
[ "$ok" = yes ]
