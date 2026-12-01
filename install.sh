#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

fail() {
  printf 'Error: %s\n' "$1" >&2
  exit 1
}

for command_name in docker openssl; do
  command -v "$command_name" >/dev/null 2>&1 || fail "$command_name is required."
done

docker info >/dev/null 2>&1 || fail "Docker is not running. Start Docker and try again."
docker compose version >/dev/null 2>&1 || fail "Docker Compose v2 is required."

dotenv_quote() {
  local value="$1"
  value="${value//\\/\\\\}"
  value="${value//\'/\\\'}"
  printf "'%s'" "$value"
}

if [[ ! -e .env ]]; then
  [[ -t 0 ]] || fail "No .env file exists; run this installer in an interactive terminal."

  printf 'Creating .env for Backhaulin.\n'
  read -r -p "Administrator username [admin]: " admin_username
  admin_username="${admin_username:-admin}"

  while true; do
    IFS= read -r -s -p "Administrator password (12-72 UTF-8 bytes): " admin_password
    printf '\n'
    IFS= read -r -s -p "Confirm administrator password: " admin_password_confirm
    printf '\n'
    [[ "$admin_password" == "$admin_password_confirm" ]] || {
      printf 'Passwords do not match. Try again.\n' >&2
      continue
    }
    password_bytes="$(printf '%s' "$admin_password" | wc -c | tr -d '[:space:]')"
    if (( password_bytes >= 12 && password_bytes <= 72 )); then
      break
    fi
    printf 'Password must be between 12 and 72 UTF-8 bytes. Try again.\n' >&2
  done

  read -r -p "Application port [8080]: " app_port
  app_port="${app_port:-8080}"
  [[ "$app_port" =~ ^[0-9]+$ ]] || fail "Application port must be a number from 1 to 65535."
  app_port_number=$((10#$app_port))
  (( app_port_number >= 1 && app_port_number <= 65535 )) ||
    fail "Application port must be a number from 1 to 65535."
  app_port="$app_port_number"

  database_password="$(openssl rand -hex 24)" ||
    fail "Could not generate a database password."
  (umask 077
    {
      printf 'DATABASE_PASSWORD=%s\n' "$(dotenv_quote "$database_password")"
      printf 'BACKHAULIN_ADMIN_USERNAME=%s\n' "$(dotenv_quote "$admin_username")"
      printf 'BACKHAULIN_ADMIN_PASSWORD=%s\n' "$(dotenv_quote "$admin_password")"
      printf 'BACKHAULIN_PORT=%s\n' "$app_port"
    } > .env
  ) || fail "Could not create .env."
  printf 'Created .env with permissions restricted to your user.\n'
else
  printf 'Using existing .env; it will not be overwritten.\n'
fi

docker compose config --quiet || fail "Docker Compose configuration is invalid."
docker compose up --build -d

if [[ -n "${app_port:-}" ]]; then
  printf '\nBackhaulin is starting. Open http://localhost:%s/.\n' "$app_port"
else
  printf '\nBackhaulin is starting. Open http://localhost:<BACKHAULIN_PORT>/ (default: 8080).\n'
fi
printf 'View startup logs with: docker compose logs -f app\n'
