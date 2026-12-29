#!/usr/bin/env bash
set -euo pipefail

python - <<'PY'
import os
import time

import psycopg
from psycopg import sql

host = os.environ.get("DB_HOST", "localhost")
port = os.environ.get("DB_PORT", "55432")
user = os.environ.get("DB_USERNAME", "yachaq")
password = os.environ.get("DB_PASSWORD", "yachaq")
dbname = os.environ.get("CONTROL_DB_NAME", "yachaq_control")

last_error = None
for attempt in range(60):
    try:
        with psycopg.connect(
            host=host,
            port=port,
            user=user,
            password=password,
            dbname="postgres",
            autocommit=True,
        ) as conn:
            with conn.cursor() as cur:
                cur.execute("SELECT 1 FROM pg_database WHERE datname = %s", (dbname,))
                if cur.fetchone() is None:
                    cur.execute(sql.SQL("CREATE DATABASE {}").format(sql.Identifier(dbname)))
        last_error = None
        break
    except Exception as error:  # database may still be starting
        last_error = error
        time.sleep(2)

if last_error is not None:
    raise last_error
PY

python manage.py migrate --noinput
exec uvicorn yachaq_control.asgi:application --host 0.0.0.0 --port 8000
