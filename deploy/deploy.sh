#!/usr/bin/env bash
# Usage:
#   ./deploy.sh <image-tag>   pull and start that tag, remember the previous one
#   ./deploy.sh --rollback    go back to the previously deployed tag
set -euo pipefail
cd "$(dirname "$0")"

current_file=.current-tag
previous_file=.previous-tag

if [[ "${1:-}" == "--rollback" ]]; then
  if [[ ! -s "$previous_file" ]]; then
    echo "No previous tag recorded; nothing to roll back to." >&2
    exit 1
  fi
  tag=$(cat "$previous_file")
  echo "Rolling back to $tag"
  export IMAGE_TAG="$tag"
  docker compose pull
  docker compose up -d --remove-orphans
  echo "$tag" > "$current_file"
  rm -f "$previous_file"
  exit 0
fi

tag="${1:?usage: deploy.sh <image-tag> | --rollback}"

if [[ -s "$current_file" && "$(cat "$current_file")" != "$tag" ]]; then
  cp "$current_file" "$previous_file"
fi

echo "Deploying $tag"
export IMAGE_TAG="$tag"
docker compose pull
docker compose up -d --remove-orphans
echo "$tag" > "$current_file"

# Keep disk use in check: drop images no container uses, older than a week.
docker image prune -af --filter "until=168h" --filter "label!=keep" > /dev/null || true
