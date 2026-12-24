#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

compose_environment=$(docker compose config --environment)
while IFS='=' read -r name value; do
    case "$name" in
        BACKUP_DIR) BACKUP_DIR=${BACKUP_DIR:-$value} ;;
        BACKUP_KEEP) BACKUP_KEEP=${BACKUP_KEEP:-$value} ;;
    esac
done <<< "$compose_environment"
unset compose_environment

backup_dir=${BACKUP_DIR:-./backups}
keep=${BACKUP_KEEP:-14}
if [[ ! "$keep" =~ ^[1-9][0-9]*$ ]]; then
    printf 'BACKUP_KEEP must be a positive integer.\n' >&2
    exit 1
fi

umask 077
mkdir -p -- "$backup_dir"
timestamp=$(date -u +%Y%m%dT%H%M%S%NZ)
archive="$backup_dir/suaoficina-$timestamp.dump"
temporary=$(mktemp "$backup_dir/.suaoficina-XXXXXX")
trap 'rm -f -- "$temporary"' EXIT
POSTGRES_USER=$(docker compose exec -T postgres printenv POSTGRES_USER)
POSTGRES_DB=$(docker compose exec -T postgres printenv POSTGRES_DB)
docker compose exec -T postgres pg_dump -U "$POSTGRES_USER" -Fc "$POSTGRES_DB" > "$temporary"
test -s "$temporary"
mv -- "$temporary" "$archive"

export LC_ALL=C
shopt -s nullglob
archives=("$backup_dir"/suaoficina-*.dump)
count=${#archives[@]}
if (( count > keep )); then
    excess=$((count - keep))
    for ((index=0; index<excess; index++)); do
        rm -- "${archives[index]}"
    done
fi
printf '%s\n' "$archive"
