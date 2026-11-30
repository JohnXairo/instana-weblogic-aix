# instana-weblogic-aix

Aplicación de prueba **Java EE (WAR)** para **WebLogic 14.0.0 en AIX 7.3**.

Objetivo: reproducir y comparar el comportamiento del sensor `UrlConnectionExit` del **Instana JavaTracer** con el parámetro habilitado y deshabilitado.

---

## Estructura del proyecto

```
instana-weblogic-aix/
├── pom.xml                          # Build Maven (Java 8, WAR)
├── src/main/
│   ├── java/com/instana/lab/servlet/
│   │   ├── FrontendServlet.java      # Hace llamadas HTTP salientes (activa UrlConnectionExit)
│   │   ├── BackendServlet.java       # Endpoint destino local
│   │   └── StatusServlet.java        # Health-check / info del JVM
│   └── webapp/WEB-INF/
│       ├── web.xml                   # Descriptor estándar Java EE
│       └── weblogic.xml              # Descriptor WebLogic (context-root, prefer-web-inf-classes)
└── load-generator/
    ├── load.sh                       # Generador de carga para AIX (ksh/bash)
    └── load-parallel.sh              # Versión con carga paralela masiva
```

---

## Requisitos

| Componente | Versión |
|---|---|
| WebLogic | 14.0.0 |
| Java (JDK) | 8 (incluido con WLS 14) |
| AIX | 7.3 |
| Maven (compilación) | 3.6+ (puede ser en cualquier máquina) |
| Instana Agent | Último disponible para AIX |

---

## Build

```sh
# En cualquier máquina con Maven 3.6+ y JDK 8
mvn clean package -DskipTests
# Genera: target/instana-lab.war
```

---

## Despliegue en WebLogic 14

### Opción A — Consola Web (más simple)
1. Abrir `http://<host>:7001/console`
2. **Deployments → Install → Upload** → seleccionar `instana-lab.war`
3. Elegir servidor objetivo (AdminServer o Managed Server)
4. Dejar context-root como `/instana-lab` (definido en `weblogic.xml`)
5. Activar cambios → Start

### Opción B — WLST (línea de comandos en AIX)
```sh
# Copiar el WAR al servidor AIX
scp target/instana-lab.war aix-host:/u01/apps/

# Desplegar con WLST
$DOMAIN_HOME/bin/setDomainEnv.sh
java weblogic.Deployer \
  -adminurl t3://localhost:7001 \
  -username weblogic -password <password> \
  -deploy -name instana-lab \
  -source /u01/apps/instana-lab.war \
  -targets AdminServer
```

---

## Endpoints disponibles

| Endpoint | Descripción |
|---|---|
| `GET /instana-lab/call` | Realiza llamada HTTP saliente (activa `UrlConnectionExit`) |
| `GET /instana-lab/call?target=URL&delay=MS&repeat=N` | Llamada a URL arbitraria, con delay y repeticiones |
| `GET /instana-lab/backend` | Endpoint destino interno (retorna JSON simulado) |
| `GET /instana-lab/backend?delay=MS&fail=true` | Forzar latencia o error 500 |
| `GET /instana-lab/status` | Health-check + info JVM + uptime |

---

## Prueba del parámetro UrlConnectionExit

### 1. Habilitar UrlConnectionExit

Editar la configuración del agente Instana en AIX (`/opt/instana/agent/etc/instana/configuration.yaml`):

```yaml
# configuration.yaml
com.instana.plugin.javatrace:
  instrumentation:
    sdk:
      UrlConnectionExit: true
```

O bien vía variable de entorno al arrancar WebLogic:
```sh
export JAVA_OPTIONS="${JAVA_OPTIONS} -Dcom.instana.javatracer.UrlConnectionExit=true"
```

### 2. Deshabilitar UrlConnectionExit

```yaml
com.instana.plugin.javatrace:
  instrumentation:
    sdk:
      UrlConnectionExit: false
```

Reiniciar WebLogic después de cada cambio.

### 3. Ejecutar las pruebas de carga

Con el agente corriendo, ejecutar el generador de carga y observar en Instana:
- **Con `UrlConnectionExit: true`**: Se generan spans de salida (`EXIT`) para cada `HttpURLConnection.connect()` → visible en el mapa de dependencias y trazas.
- **Con `UrlConnectionExit: false`**: Las llamadas salientes **no** generan spans `EXIT` → el trace queda incompleto.

```sh
# En el servidor AIX (ksh o bash)
chmod +x load-generator/load.sh
./load-generator/load.sh http://localhost:7001/instana-lab

# Para carga masiva paralela (default: 2 minutos, 20 workers)
chmod +x load-generator/load-parallel.sh
./load-generator/load-parallel.sh http://localhost:7001/instana-lab 180
```

---

## Generador de carga

Ver [`load-generator/load.sh`](load-generator/load.sh) y [`load-generator/load-parallel.sh`](load-generator/load-parallel.sh).

Variables configurables al inicio de cada script:

| Variable | Default | Descripción |
|---|---|---|
| `BASE_URL` | arg $1 | URL base de la app |
| `CONCURRENCY` | 10 | Peticiones paralelas por lote |
| `TOTAL_REQUESTS` | 500 | Total de peticiones (load.sh) |
| `WORKERS` | 20 | Workers continuos (load-parallel.sh) |
| `DURATION_SEC` | 120 | Duración en segundos (load-parallel.sh) |
| `DELAY_MS` | 50 | Delay artificial en backend (ms) |
| `REPEAT` | 3 | Llamadas HttpURLConnection encadenadas por request |

---

## Logs útiles

```sh
# Log del agente Instana
tail -f /opt/instana/agent/data/log/agent.log | grep -i urlconnection

# Log de WebLogic
tail -f $DOMAIN_HOME/servers/AdminServer/logs/AdminServer.log
```
