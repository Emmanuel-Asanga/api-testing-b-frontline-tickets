#!/usr/bin/env bash
# Runs the suite against a running API and builds the Allure report, even when tests fail.
# Used inside the test container and directly on a developer's machine.
#
#   API_COMMIT_SHA  required: the API commit being tested, shown in the report
#   API_BASE_URL    optional: default http://localhost:8081
set -uo pipefail
cd "$(dirname "$0")/.."

export API_BASE_URL="${API_BASE_URL:-http://localhost:8081}"
: "${API_COMMIT_SHA:?Set API_COMMIT_SHA to the commit of the API being tested}"

if [ -n "${MAVEN_CMD:-}" ]; then
  read -r -a maven <<< "$MAVEN_CMD"
else
  case "$(uname -s)" in
    *_NT*) maven=(./mvnw.cmd) ;; # Windows: Git Bash and MSYS2
    *) maven=(sh ./mvnw) ;;
  esac
fi
maven+=(--batch-mode --no-transfer-progress)
results=target/allure-results
report=target/allure-report

echo "API address: $API_BASE_URL"
echo "API commit:  $API_COMMIT_SHA"

# Wait up to two minutes for an endpoint that reads the database.
ready=false
for _ in $(seq 60); do
  if curl --silent --fail --max-time 5 --output /dev/null "$API_BASE_URL/api/events"; then
    ready=true
    break
  fi
  sleep 2
done
if [ "$ready" != true ]; then
  echo "ERROR: the API did not become ready at $API_BASE_URL" >&2
  exit 1
fi

# Remove output from earlier runs. The folders stay, because Docker mounts them.
mkdir -p "$results" "$report" target/surefire-reports
find "$results" "$report" target/surefire-reports -mindepth 1 -delete

# Allure makes attachments readable by their owner only. In Docker that owner is root, so without this
# the user who started the container, such as the pipeline, could not open them.
trap 'chmod -R a+rX "$results" "$report" target/surefire-reports' EXIT

printf 'API.commit=%s\nAPI.address=%s\n' "$API_COMMIT_SHA" "$API_BASE_URL" > "$results/environment.properties"

"${maven[@]}" test
test_status=$?

if ! ls "$results"/*-result.json > /dev/null 2>&1; then
  echo "ERROR: no test ran, so there is nothing to report. See the messages above" >&2
  [ "$test_status" -ne 0 ] && exit "$test_status"
  exit 1
fi

"${maven[@]}" allure:report
report_status=$?
[ "$report_status" -eq 0 ] && echo "Report: $report/index.html"

# A test failure decides the result; otherwise a missing report does.
[ "$test_status" -ne 0 ] && exit "$test_status"
exit "$report_status"
