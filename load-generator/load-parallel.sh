#!/bin/ksh
# =============================================================================
# load-parallel.sh — Generador de carga MASIVA para instana-lab
#
# Uso:
#   chmod +x load-parallel.sh
#   ./load-parallel.sh http://localhost:7001/instana-lab [duracion_segundos]
#
# Descripción:
#   Genera carga continua durante N segundos usando múltiples workers paralelos.
#   Diseñado para saturar el sensor UrlConnectionExit con alto volumen de spans
#   de salida y observar diferencias con el parámetro habilitado/deshabilitado.
#
#   Tipos de tráfico generado:
#     1. Calls normales al /call (activan HttpURLConnection -> UrlConnectionExit)
#     2. Calls con delay alto (latencia simulada)
#     3. Calls con fail=true (errores 500 — prueba de error tracing)
#
# Requisitos AIX: ksh, curl
# =============================================================================

set -u

BASE_URL="${1:-http://localhost:7001/instana-lab}"
DURATION_SEC="${2:-120}"   # Duracion total en segundos (default: 2 minutos)
WORKERS=20                 # Workers paralelos simultaneos
MAX_REPEAT=5               # Max calls encadenadas por request
MAX_DELAY=200              # Max delay ms para llamadas lentas
LOG_FILE="/tmp/instana-parallel-$(date +%Y%m%d%H%M%S).log"

START_TIME=$(date +%s)
END_TIME=$(( START_TIME + DURATION_SEC ))

echo "============================================================" | tee -a "$LOG_FILE"
echo " Instana PARALLEL Load Generator"                           | tee -a "$LOG_FILE"
echo " Base URL  : $BASE_URL"                                     | tee -a "$LOG_FILE"
echo " Duration  : ${DURATION_SEC}s"                              | tee -a "$LOG_FILE"
echo " Workers   : $WORKERS"                                      | tee -a "$LOG_FILE"
echo " Start     : $(date)"                                       | tee -a "$LOG_FILE"
echo " Log       : $LOG_FILE"                                     | tee -a "$LOG_FILE"
echo "============================================================" | tee -a "$LOG_FILE"

# Verificar app disponible
curl -sf --connect-timeout 5 "${BASE_URL}/status" -o /dev/null || {
  echo "[ERROR] App no disponible en ${BASE_URL}/status" | tee -a "$LOG_FILE"
  exit 1
}
echo "[INFO] App UP. Arrancando $WORKERS workers por ${DURATION_SEC}s..." | tee -a "$LOG_FILE"

# ---------------------------------------------------------------------------
# Funcion worker: loop continuo hasta alcanzar END_TIME
# ---------------------------------------------------------------------------
worker() {
  local worker_id="$1"
  local now seq repeat delay url http_code mod
  seq=0

  while true; do
    now=$(date +%s)
    [ "$now" -ge "$END_TIME" ] && break

    seq=$(( seq + 1 ))
    mod=$(( seq % 10 ))

    # Variar el tipo de llamada para simular trafico real
    if [ "$mod" -eq 0 ]; then
      # 10% — llamada con error simulado en backend
      url="${BASE_URL}/call?delay=0&repeat=1&target=${BASE_URL}/backend%3Ffail%3Dtrue"
    elif [ "$mod" -le 2 ]; then
      # 20% — llamada lenta
      delay=$(( (seq % MAX_DELAY) + 100 ))
      repeat=$(( (seq % 3) + 1 ))
      url="${BASE_URL}/call?delay=${delay}&repeat=${repeat}"
    else
      # 70% — llamada normal con repeat variable
      repeat=$(( (seq % MAX_REPEAT) + 1 ))
      delay=$(( seq % 50 ))
      url="${BASE_URL}/call?delay=${delay}&repeat=${repeat}"
    fi

    http_code=$(curl -s -o /dev/null -w "%{http_code}" \
      --connect-timeout 10 --max-time 30 "$url" 2>/dev/null)

    echo "[W${worker_id}] seq=${seq} http=${http_code} url=${url}" >> "$LOG_FILE"
  done

  echo "[W${worker_id}] Finalizado tras $seq requests" | tee -a "$LOG_FILE"
}

# ---------------------------------------------------------------------------
# Lanzar todos los workers en background
# ---------------------------------------------------------------------------
pids=""
w=1
while [ "$w" -le "$WORKERS" ]; do
  worker "$w" &
  pids="$pids $!"
  w=$(( w + 1 ))
done

echo "[INFO] $WORKERS workers activos. Esperando fin (${DURATION_SEC}s)..." | tee -a "$LOG_FILE"

# Esperar todos los workers
for pid in $pids; do
  wait "$pid"
done

ACTUAL_END=$(date +%s)
TOTAL_SEC=$(( ACTUAL_END - START_TIME ))
TOTAL_REQS=$(grep -c 'W[0-9]' "$LOG_FILE" 2>/dev/null || echo "?")

echo ""
echo "============================================================" | tee -a "$LOG_FILE"
echo " Prueba finalizada"                                         | tee -a "$LOG_FILE"
echo " Duracion real : ${TOTAL_SEC}s"                             | tee -a "$LOG_FILE"
echo " Total requests: $TOTAL_REQS"                               | tee -a "$LOG_FILE"
echo " Log            : $LOG_FILE"                                | tee -a "$LOG_FILE"
echo "============================================================" | tee -a "$LOG_FILE"
