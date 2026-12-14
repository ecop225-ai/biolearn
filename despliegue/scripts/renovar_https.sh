#!/usr/bin/env bash
# BioLearn · Renovar el certificado HTTPS (Let's Encrypt lo emite por 90 días; renueva si faltan menos de 30)
# Uso:  bash scripts/renovar_https.sh  · lo ejecuta cada día el cron que deja scripts/programar_renovacion.sh
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose run --rm certbot renew --webroot -w /var/www/certbot
docker compose exec apache httpd -k graceful
echo "$(date '+%Y-%m-%d %H:%M') · Certificado revisado."
