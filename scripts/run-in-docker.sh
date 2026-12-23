#!/usr/bin/env bash
# Starts a disposable PostgreSQL and API, runs the suite, saves the logs and removes everything.
# Developers and the pipeline both use this script.
#
#   API_REPO_PATH  optional: the API repository, default ../spring-web-b-frontline-tickets
#   API_PORT       optional: local port for the API while it runs, default 8081
set -euo pipefail
cd "$(dirname "$0")/.."

if ! docker compose version > /dev/null 2>&1; then
  echo "ERROR: Docker with Compose was not found. Install or start Docker, or see 'Run without Docker' in README.md" >&2
  exit 1
fi

export API_REPO_PATH="${API_REPO_PATH:-../spring-web-b-frontline-tickets}"

API_COMMIT_SHA="$(git -C "$API_REPO_PATH" rev-parse HEAD)"
if [ -n "$(git -C "$API_REPO_PATH" status --porcelain)" ]; then
  API_COMMIT_SHA="$API_COMMIT_SHA-with-uncommitted-changes"
fi
export API_COMMIT_SHA

# The database lives only for this run, so its password does too.
DB_PASSWORD="$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')"
export DB_PASSWORD

cleanup() {
  status=$?
  docker compose logs --no-color api > target/logs/api.log 2>&1 || true
  docker compose logs --no-color postgres > target/logs/postgres.log 2>&1 || true
  docker compose --profile tests down --volumes --remove-orphans || true
  exit "$status"
}

mkdir -p target/allure-results target/allure-report target/surefire-reports target/logs
trap cleanup EXIT

# Build everything first, so a build problem shows before anything is started.
docker compose --profile tests build
docker compose up --detach --wait --wait-timeout 180 api
docker compose run --rm tests
