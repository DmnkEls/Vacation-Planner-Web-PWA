#!/usr/bin/env bash
# Baut die App-Images und lädt sie in den kind-Cluster (das Chart nutzt die Tags :dev ohne Registry).
#   infra/scripts/kind-load-images.sh [cluster-name]
set -euo pipefail
cluster="${1:-vacation-planner}"
root="$(cd "$(dirname "$0")/../.." && pwd)"

docker build -t vacation-planner-backend:dev "$root/apps/backend"
docker build -t vacation-planner-frontend:dev "$root/apps/frontend"
kind load docker-image --name "$cluster" vacation-planner-backend:dev vacation-planner-frontend:dev
echo "Images geladen. Danach: kubectl apply -f infra/argocd/app.yaml -n argocd  →  http://localhost:8088"
