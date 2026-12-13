#!/usr/bin/env bash
set -euo pipefail
set +x

if [[ -z "${USER_DB_PASSWORD:-}" ]]; then
  IFS= read -rsp 'Contraseña de user-service: ' USER_DB_PASSWORD
  printf '\n'
  export USER_DB_PASSWORD
fi
if [[ ! "$USER_DB_PASSWORD" =~ ^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$ ]]; then
  echo 'USER_DB_PASSWORD debe ser un UUID.' >&2
  exit 1
fi

{
  printf '\\set user_password %s\n' "$USER_DB_PASSWORD"
  cat scripts/provision-user-db.sql
} | docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U postgres -d postgres
