#!/usr/bin/env bash
# Starts the full YACHAQ local stack and waits until every service is healthy.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."

docker compose up -d --build --wait

echo
echo "YACHAQ local stack is healthy:"
echo "  Spring API:      http://localhost:55080/api/v1/health"
echo "  Django control:  http://localhost:55081/"
echo "  MCP endpoint:    http://localhost:55081/mcp"
echo "  PostgreSQL:      localhost:55432"
echo "  Redis:           localhost:55379"
echo "  Kafka:           localhost:55092"
echo "  Neo4j:           http://localhost:55474"
