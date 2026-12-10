#!/usr/bin/env bash
set -euo pipefail

: "${JENKINS_URL:?JENKINS_URL is required}"
: "${JENKINS_AGENT_NAME:?JENKINS_AGENT_NAME is required}"
: "${JENKINS_ADMIN_USER:?JENKINS_ADMIN_USER is required}"
: "${JENKINS_ADMIN_PASSWORD:?JENKINS_ADMIN_PASSWORD is required}"

JENKINS_WEB_SOCKET="${JENKINS_WEB_SOCKET:-false}"
JENKINS_AGENT_WORKDIR="${JENKINS_AGENT_WORKDIR:-/home/jenkins/agent}"
JENKINS_URL_VAL="${JENKINS_URL}"
JENKINS_AGENT_NAME_VAL="${JENKINS_AGENT_NAME}"

echo "[agent-bootstrap] Waiting for Jenkins at ${JENKINS_URL_VAL}..."
until curl -fsS -u "${JENKINS_ADMIN_USER}:${JENKINS_ADMIN_PASSWORD}" "${JENKINS_URL_VAL}/whoAmI/api/json" >/dev/null 2>&1; do
  sleep 5
done

echo "[agent-bootstrap] Waiting for node ${JENKINS_AGENT_NAME_VAL} to be registered..."
secret=""
for _ in $(seq 1 120); do
  secret=$(curl -fsS -u "${JENKINS_ADMIN_USER}:${JENKINS_ADMIN_PASSWORD}" "${JENKINS_URL_VAL}/computer/${JENKINS_AGENT_NAME_VAL}/jenkins-agent.jnlp" 2>/dev/null | sed -n 's/.*<application-desc><argument>\([a-z0-9]*\).*/\1/p' | head -n1 || true)
  if [ -n "$secret" ]; then
    break
  fi
  sleep 5
done

if [ -z "$secret" ]; then
  echo "[agent-bootstrap] ERROR: could not retrieve secret for ${JENKINS_AGENT_NAME_VAL}" >&2
  exit 1
fi

echo "[agent-bootstrap] Starting agent ${JENKINS_AGENT_NAME_VAL} (webSocket=${JENKINS_WEB_SOCKET})"

unset JENKINS_URL JENKINS_SECRET JENKINS_AGENT_NAME

if [ "${JENKINS_WEB_SOCKET}" = "true" ]; then
  exec /usr/local/bin/jenkins-agent -url "${JENKINS_URL_VAL}" -webSocket -workDir "${JENKINS_AGENT_WORKDIR}" -secret "$secret" -name "${JENKINS_AGENT_NAME_VAL}"
else
  exec /usr/local/bin/jenkins-agent -url "${JENKINS_URL_VAL}" -workDir "${JENKINS_AGENT_WORKDIR}" -secret "$secret" -name "${JENKINS_AGENT_NAME_VAL}"
fi
