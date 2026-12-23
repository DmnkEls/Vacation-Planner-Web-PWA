#!/usr/bin/env bash
# Zieht den API-Vertrag in einem Pull Request automatisch nach:
# apps/backend/openapi.json (vom Integrationstest mit OPENAPI_UPDATE=true geschrieben) und die daraus
# erzeugten Frontend-Typen apps/frontend/src/api/schema.d.ts. Weichen sie vom Stand im Branch ab,
# landet ein Commit auf dem PR-Branch. Auf main prüft die CI weiterhin streng (kein Nachziehen).
# Der Frontend-Job hat im selben Lauf schon gegen genau diesen Vertrag gebaut und getestet. Die Läufe,
# die GitHub für den Bot-Commit anlegt, warten auf eine Freigabe; sie freizugeben ist nicht nötig.
# Kein Skip-Vermerk für GitHub Actions in die Commit-Nachricht: Beim Squash-Merge landet sie im
# Commit auf main, und dann liefen dort weder CI noch „Images veröffentlichen“.
# Aufruf aus dem Repo-Wurzelverzeichnis; HEAD_REF ist der Name des PR-Branches.
set -euo pipefail

: "${HEAD_REF:?HEAD_REF fehlt}"
SPEC=apps/backend/openapi.json
TYPES=apps/frontend/src/api/schema.d.ts
VERSION=$(node -p "require('./apps/frontend/package.json').devDependencies['openapi-typescript'].replace(/^[^0-9]*/, '')")

npx --yes "openapi-typescript@${VERSION}" "$SPEC" -o "$TYPES"

if git diff --quiet -- "$SPEC" "$TYPES"; then
  echo "API-Vertrag und Typen sind aktuell."
  exit 0
fi

tmp=$(mktemp -d)
cp "$SPEC" "$tmp/openapi.json"
cp "$TYPES" "$tmp/schema.d.ts"

git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"

for attempt in 1 2 3; do
  git fetch --quiet origin "$HEAD_REF"
  git checkout --quiet -B "$HEAD_REF" "origin/$HEAD_REF"
  cp "$tmp/openapi.json" "$SPEC"
  cp "$tmp/schema.d.ts" "$TYPES"
  if git diff --quiet -- "$SPEC" "$TYPES"; then
    echo "Der Branch enthält den Stand schon."
    exit 0
  fi
  git add "$SPEC" "$TYPES"
  git commit --quiet -m "chore(api): OpenAPI-Vertrag und Frontend-Typen automatisch aktualisiert"
  if git push --quiet origin "HEAD:$HEAD_REF"; then
    echo "::notice::API-Vertrag und Typen wurden auf $HEAD_REF nachgezogen."
    exit 0
  fi
  echo "Push abgelehnt (Versuch $attempt), neuer Versuch …"
  sleep 3
done
echo "::error::API-Vertrag konnte nicht nachgezogen werden."
exit 1
