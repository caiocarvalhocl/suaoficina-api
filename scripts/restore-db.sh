#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 || ! -f "$1" || ! -s "$1" ]]; then
    printf 'Usage: %s <backup-file>\n' "$0" >&2
    exit 1
fi
archive="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
cd "$(dirname "${BASH_SOURCE[0]}")/.."

database=$(docker compose exec -T postgres printenv POSTGRES_DB)
printf 'Type the database name (%s) to confirm restoration: ' "$database"
read -r confirmation
if [[ -z "$database" || "$confirmation" != "$database" ]]; then
    printf 'Restoration cancelled.\n' >&2
    exit 1
fi

POSTGRES_USER=$(docker compose exec -T postgres printenv POSTGRES_USER)
docker compose exec -T postgres pg_restore -U "$POSTGRES_USER" -d "$database" --clean --if-exists --single-transaction --exit-on-error < "$archive"
