#!/usr/bin/env bash
# Waits until the wanted version of the application answers and is healthy.
#
# Usage: wait_for_version.sh <application URL> <commit SHA> [seconds]
#
# While a new version starts, the previous one still answers the health check. So the health alone
# says nothing about the deployment: the version must be the one that was sent.
set -euo pipefail

url="${1%/}"
version="$2"
limit="${3:-900}"

deadline=$((SECONDS + limit))
while true; do
  # A version without the endpoint redirects to the login page: that is an answer of the old one.
  live=$(curl --silent --max-time 30 "$url/actuator/info" | jq -r '.app.version? // empty' 2>/dev/null) || live=""
  if [ "$live" = "$version" ] \
    && curl --silent --max-time 30 "$url/actuator/health" | grep -q '"status":"UP"'; then
    echo "Version $version is live and healthy."
    exit 0
  fi
  if [ "$SECONDS" -ge "$deadline" ]; then
    echo "::error::Version $version is not live after $limit seconds; the application answers with version '${live:-unknown}'."
    exit 1
  fi
  sleep 10
done
