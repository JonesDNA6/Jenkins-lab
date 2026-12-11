#!/usr/bin/env bash
# Validación estática del repositorio (sin construir imágenes).
# Requisitos: docker (para shellcheck, yq y groovy).
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "[validate] bash -n scripts/agent-entrypoint.sh"
bash -n "$REPO_ROOT/scripts/agent-entrypoint.sh"

echo "[validate] shellcheck scripts/agent-entrypoint.sh"
tr -d '\r' < "$REPO_ROOT/scripts/agent-entrypoint.sh" | docker run --rm -i koalaman/shellcheck:latest -

echo "[validate] yq docker-compose.yml"
docker run --rm -i mikefarah/yq:latest e - < "$REPO_ROOT/docker-compose.yml" > /dev/null

echo "[validate] yq jenkins-controller/casc/jenkins.yaml"
docker run --rm -i mikefarah/yq:latest e - < "$REPO_ROOT/jenkins-controller/casc/jenkins.yaml" > /dev/null

echo "[validate] groovy sintaxis pipelines"
docker run --rm -i groovy:latest groovy -e "new GroovyShell().parse(new File('/dev/stdin'))" < "$REPO_ROOT/first_pipeline.groovy"
docker run --rm -i groovy:latest groovy -e "new GroovyShell().parse(new File('/dev/stdin'))" < "$REPO_ROOT/node_pipeline.groovy"
docker run --rm -i groovy:latest groovy -e "new GroovyShell().parse(new File('/dev/stdin'))" < "$REPO_ROOT/docker_pipeline.groovy"

echo "[validate] docker compose config --quiet"
JENKINS_ADMIN_PASSWORD="${JENKINS_ADMIN_PASSWORD:-dummy}" docker compose config --quiet

echo "[validate] OK: todas las validaciones pasaron"
