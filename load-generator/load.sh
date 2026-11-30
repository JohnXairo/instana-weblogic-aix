#!/bin/ksh
# =============================================================================
# load.sh — Generador de carga para instana-lab en WebLogic / AIX
#
# Uso:
#   chmod +x load.sh
#   ./load.sh http://localhost:7001/instana-lab
#
# Propósito:
#   Generar tráfico continuo y sostenido al endpoint /call del FrontendServlet,
#   que a su vez realiza llamadas salientes via HttpURLConnection.
#   Esto activa el sensor UrlConnectionExit del Instana JavaTracer.
#
# Requisitos AIX: ksh, curl
# =============================================================================

set -u

# ---------------------------------------------------------------------------
# Configuración — ajustar según necesidad
# ---------------------------------------------------------------------------
BASE_URL="${1:-http://localhost:7001/instana-lab}"
CONCURRENCY=10          # Peticiones paralelas en background
TOTAL_REQUESTS=500      # Total de peticiones a enviar
DELAY_MS=50             # Delay artificial en el backend (milisegundos)
REPEAT=3                # Llamadas HttpURLConnection encadenadas por request
PAUSE_SEC=0             # Pausa entre lotes (0 = sin pausa)
LOG_FILE="/tmp/instana-load-$(date +%Y%m%d%H%M%S).log"
# ---------------------------------------------------------------------------

CALL_URL="${BASE_URL}/call?delay=${DELAY_MS}&repeat=${REPEAT}"
STATUS_URL="${BASE_URL}/status"

echo "======================================================" | tee -a "$LOG_FILE"
echo " Instana WebLogic Load Generator"                      | tee -a "$LOG_FILE"
echo " Base URL   : $BASE_URL"                               | tee -a "$LOG_FILE"
echo " Call URL   : $CALL_URL"                               | tee -a "$LOG_FILE"
echo " Concurrency: $CONCURRENCY"                            | tee -a "$LOG_FILE"
echo " Total reqs : $TOTAL_REQUESTS"                         | tee -a "$LOG_FILE"
echo " Delay ms   : $DELAY_MS"                               | tee -a "$LOG_FILE"
echo " Repeat     : $REPEAT"                                 | tee -a "$LOG_FILE"
echo " Log file   : $LOG_FILE"                               | tee -a "$LOG_FILE"
echo "======================================================" | tee -a "$LOG_FILE"

# Verificar que la app responde antes de empezar
echo ""
echo "[INFO] Verificando app en $STATUS_URL ..."
curl -sf --connect-timeout 5 "$STATUS_URL" -o /dev/null
if [ $? -ne 0 ]; then
  echo "[ERROR] La app no responde. Verificar que WebLogic esta corriendo." | tee -a "$LOG_FILE"
  exit 1
fi
echo "[INFO] App OK. Iniciando carga..."
echo ""

# Funcion para hacer un request y loguear resultado
do_request() {
  local seq="$1"
  local start_ts end_ts elapsed http_code

  start_ts=$(date +%s)
  http_code=$(curl -s -o /dev/null -w "%{http_code}" \
    --connect-timeout 10 --max-time 30 \
    "${CALL_URL}&reqseq=${seq}")
  end_ts=$(date +%s)
  elapsed=$(( end_ts - start_ts ))

  if [ "$http_code" = "200" ]; then
    echo "[OK]    seq=$seq  http=$http_code  time=${elapsed}s" | tee -a "$LOG_FILE"
  else
    echo "[ERROR] seq=$seq  http=$http_code  time=${elapsed}s" | tee -a "$LOG_FILE"
  fi
}

# ---------------------------------------------------------------------------
# Loop principal — lotes de $CONCURRENCY requests en paralelo
# ---------------------------------------------------------------------------
sent=0
lot=0

while [ "$sent" -lt "$TOTAL_REQUESTS" ]; do
  lot=$(( lot + 1 ))
  echo "--- Lote $lot (enviados $sent / $TOTAL_REQUESTS) ---" | tee -a "$LOG_FILE"

  pids=""
  i=0
  while [ $i -lt $CONCURRENCY ] && [ $sent -lt $TOTAL_REQUESTS ]; do
    sent=$(( sent + 1 ))
    do_request "$sent" &
    pids="$pids $!"
    i=$(( i + 1 ))
  done

  # Esperar todos los background jobs del lote
  for pid in $pids; do
    wait "$pid"
  done

  if [ "$PAUSE_SEC" -gt 0 ]; then
    sleep "$PAUSE_SEC"
  fi
done

echo ""
echo "======================================================" | tee -a "$LOG_FILE"
echo " Carga completada. Total enviado: $sent requests"       | tee -a "$LOG_FILE"
echo " Log guardado en: $LOG_FILE"                            | tee -a "$LOG_FILE"
echo "======================================================" | tee -a "$LOG_FILE"
