#!/usr/bin/env bash
set -euo pipefail

# Requires a running Compose PostgreSQL and administrative access as postgres.
# The password for training_service is set separately with psql's interactive \\password command.
docker compose exec -T postgres psql -v ON_ERROR_STOP=1 -U postgres -d postgres \
  < scripts/provision-training-db.sql
