#!/usr/bin/env bash
# BioLearn · Programar la renovación automática del certificado HTTPS (se ejecuta una sola vez en el servidor)
# Let's Encrypt emite el certificado por 90 días. Desde el 15/03/2027 ningún certificado podrá durar más de 100 días
# y desde 2029 no más de 47, así que la renovación debe ser automática. Este script agrega al cron del usuario una
# tarea diaria (3:17 a. m.) que ejecuta scripts/renovar_https.sh; certbot solo renueva si faltan menos de 30 días.
# Uso (en el servidor, dentro de despliegue/):  bash scripts/programar_renovacion.sh
set -euo pipefail
cd "$(dirname "$0")/.."
DIR=$(pwd)
LINEA="17 3 * * * cd $DIR && bash scripts/renovar_https.sh >> $DIR/renovacion_https.log 2>&1"
if crontab -l 2>/dev/null | grep -Fq "scripts/renovar_https.sh"; then
  echo "La renovación automática ya estaba programada:"
else
  ( crontab -l 2>/dev/null; echo "$LINEA" ) | crontab -
  echo "Renovación automática programada:"
fi
crontab -l | grep -F "scripts/renovar_https.sh"
echo "El resultado de cada día queda en $DIR/renovacion_https.log"
