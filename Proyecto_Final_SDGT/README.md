# Sistema Distribuido de Gestión de Tareas (SDGT)

**Estudiante:** Cristian Yanqui  
**Asignatura:** Principios de Sistemas de Software Distribuido (`1-SOF-5A`)  
**Docente:** Flavio Eduardo López Vasco  
**Universidad:** Universidad Internacional del Ecuador (UIDE)

---

## 1. Descripción General

**SDGT** es un sistema distribuido construido en **Java**, **Gradle**, **gRPC** y **Protocol Buffers** que permite gestionar tareas pendientes sobre un clúster replicado de servidores con descubrimiento dinámico, balanceo de carga **Round-Robin** y tolerancia a fallos automática.

El proyecto cumple íntegramente con la arquitectura y criterios de evaluación:

- **C1 — Implementación base gRPC y robustez:** comunicación binaria sobre HTTP/2 con Protocol Buffers y manejo controlado de desconexiones, excepciones, entradas inválidas y caída del servicio central `Registry`.
- **C2 — Registro y descubrimiento dinámico:** cada instancia de `TaskServer` se registra automáticamente en el `Registry` al iniciar; el cliente consulta dinámicamente al `Registry` antes de cada solicitud para obtener la lista actualizada de nodos activos.
- **C3 — Balanceo de carga Round-Robin:** distribución secuencial y verificable de las solicitudes entre todas las réplicas `TaskServer` disponibles.
- **C4 — Detección y tolerancia a fallos de nodo:** control estricto de tiempo de espera (*timeout* por RPC con `withDeadlineAfter`), detección de `DEADLINE_EXCEEDED` / `UNAVAILABLE` y reintento automático exitoso en una réplica alternativa sin interrumpir la operación.
- **C5 — Documentación y demostración:** guía técnica completa y video demostrativo en [`media/Demo_ProyectoSDGT_Cristian_Yanqui.mp4`](media/Demo_ProyectoSDGT_Cristian_Yanqui.mp4).

---

## 2. Arquitectura del Sistema

```text
                       +-----------------------------------+
                       |        Registry Service           |
                       |   registry.Server (:9002 gRPC)    |
                       |  register() / findServers()       |
                       +----------------+------------------+
                          ^             ^               ^
             findServers()|             | register()    |
          (antes de c/RPC)|             | (automático)  |
                          |             |               |
+-------------------------+----+        |   +-----------+----------------------+
|      Client Application      |        +---+ TaskServer node1 (localhost:8000)|
|      sdgt.client.Client      |            | data/tasks_node1_8000.json       |
|                              |   gRPC     +----------------+-----------------+
|  RoundRobinDispatcher:       +----------->|                | replicate()
|  - Discovery dinámico (C2)   |   Round-   |   +------------+-----------------+
|  - Ordenamiento + RR (C3)    +----------->|   | TaskServer node2 (:8001)     |
|  - Timeout + Failover (C4)   |   Robin    |   | data/tasks_node2_8001.json   |
|  - Fallback Registry (C1)    +----------->|   +------------+-----------------+
+------------------------------+            |                | replicate()
                                            |   +------------+-----------------+
                                            +-->| TaskServer node3 (:8002)     |
                                                | data/tasks_node3_8002.json   |
                                                +------------------------------+
```

### Componentes principales

1. **Registry Service (`registry.Server` en `lib/Registry.jar`):** directorio central que mantiene el registro vivo de los nodos `TaskServer` y los métodos gRPC que expone cada uno.
2. **TaskServer Node (`sdgt.node.Node`):** servidor gRPC replicable que expone los 6 servicios (21 métodos gRPC), persiste el estado en disco (`data/tasks_<nodo>.json` y `data/hometowns_<nodo>.json`), sincroniza su estado al arrancar y replica escrituras entre pares mediante `TaskManager/replicate`.
3. **Client Application (`sdgt.client.Client` + `sdgt.client.RoundRobinDispatcher`):** cliente de consola con modo interactivo y modo automático (`-Pauto=1`).

---

## 3. Implementación Técnica (C1, C2, C3 y C4)

### 3.1 Registro y Descubrimiento Dinámico (C2)
- Al iniciar con `-PregOn=true`, cada `Node` lanza `RegisterAgent` en segundo plano, el cual invoca `Registry.register(...)` anunciando su dirección (`host:port`) y sus 21 métodos gRPC mediante `RegistryAnswerImpl`.
- Si el `Registry` aún no está encendido, `RegisterAgent` no detiene el servidor: reintenta el registro cada 5 segundos hasta lograrlo y luego ejecuta `syncFromPeer()` para igualar las tareas existentes.
- En el cliente, `RoundRobinDispatcher.resolveTargets(serviceMethod)` consulta `Registry.findServers(serviceMethod)` **antes de cada llamada RPC**, obteniendo siempre la topología activa en tiempo real.

### 3.2 Balanceo de Carga Round-Robin (C3)
- Como `Registry.findServers(...)` devuelve los nodos en orden de tabla hash, `RoundRobinDispatcher` ordena determinísticamente la lista por `uri:port` antes de seleccionar el destino.
- Un contador atómico (`AtomicInteger rrCounter`) selecciona el índice `Math.floorMod(rrCounter.getAndIncrement(), total)` en cada solicitud, garantizando una rotación estricta (`node1 -> node2 -> node3 -> node1 -> ...`) visible en consola con trazas `[Round-Robin #N]`.

### 3.3 Detección de Fallos, Timeout y Failover Automático (C4)
- Cada llamada gRPC adjunta un límite de tiempo explícito mediante `.withDeadlineAfter(rpcTimeoutMs, TimeUnit.MILLISECONDS)` (por defecto `2500 ms`).
- Si el nodo seleccionado excede el timeout (`DEADLINE_EXCEEDED`) o se encuentra caído (`UNAVAILABLE`), `RoundRobinDispatcher.execute(...)` registra `[FALLO DETECTADO]`, evita bloquear al usuario y reintenta automáticamente en las réplicas restantes (`(startIdx + offset) % total`) hasta completar la solicitud (`[FAILOVER EXITOSO]`).
- Para evitar duplicados durante reintentos de escritura, `CreateTaskReq` y `TaskIdReq` incluyen un `requestId` único verificado por `TaskManagerImpl` (idempotencia).
- Cada escritura en `TaskManagerImpl` (`createTask`, `completeTask`, `deleteTask`) se replica a los demás nodos activos vía `TaskManager/replicate`, de modo que la caída de una réplica no provoca pérdida de tareas.

### 3.4 Robustez ante Fallas y Registry Caído (C1)
- Si `Registry.jar` depura un nodo recién caído y retorna temporalmente `Status.UNKNOWN`, `RoundRobinDispatcher.queryRegistryServers(...)` reintenta automáticamente la consulta (hasta 3 intentos) sin fallar.
- Si el `Registry` se apaga o es inalcanzable, el cliente activa un respaldo automático (`[Resiliencia C1]`) utilizando la última lista conocida en caché o el nodo directo configurado (`serviceHost:servicePort`), evitando cierres inesperados.

---

## 4. Contratos Protocol Buffers y Servicios Expuestos

Los 9 archivos `.proto` base de `src/main/proto/` se conservaron intactos sin modificaciones. Se añadió el servicio propio [`src/main/proto/services/task.proto`](src/main/proto/services/task.proto):

| Servicio | Archivo `.proto` | Métodos gRPC | Descripción |
| :--- | :--- | :--- | :--- |
| **`TaskManager`** *(Propio)* | `services/task.proto` | `createTask`, `listTasks`, `completeTask`, `deleteTask`, `replicate` | Gestión distribuida de tareas con prioridad, filtros (`all`/`pending`/`done`), campo `repeated Task`, idempotencia, persistencia JSON y replicación entre réplicas. |
| `Echo` *(Base)* | `services/echomessage.proto` | `parrot` | Devuelve el mensaje enviado por el cliente. |
| `Joke` *(Base)* | `services/joke.proto` | `getJoke`, `setJoke` | Consulta y agrega chistes en memoria de forma segura ante concurrencia. |
| `Timer` *(Extra 1)* | `services/timer.proto` | `start`, `check`, `close`, `list` | Gestiona temporizadores concurrentes identificados por nombre. |
| `Hometowns` *(Extra 2)* | `services/hometowns.proto` | `read`, `search`, `write` | Registra y busca ciudades de origen con persistencia en archivo JSON. |
| `RockPaperScissors` *(Extra 3)* | `services/rockpaperscissors.proto` | `play`, `leaderboard` | Juego interactivo contra el servidor con tabla de posiciones por jugador. |

---

## 5. Instrucciones de Compilación y Ejecución

### Requisitos previos
- **Java JDK 11 o superior** (verificado con JDK 17).
- No requiere instalación previa de Gradle: el proyecto incluye **Gradle Wrapper 8.14.3** (`gradlew.bat` en Windows y `./gradlew` en Linux/macOS).

### 5.1 Compilar el proyecto y generar código gRPC/Protobuf
**Windows (PowerShell):**
```powershell
.\gradlew.bat build --no-daemon
```
**Linux / macOS:**
```bash
./gradlew build --no-daemon
```

### 5.2 Escenario A — Clúster Distribuido Completo (Registry + 3 TaskServers + Round-Robin)
Abra **4 terminales** en la raíz del proyecto y ejecute en orden:

**Terminal 1 — Iniciar el Registry central (puerto gRPC `9002`):**
```powershell
.\gradlew.bat runRegistryServer
```

**Terminal 2 — Iniciar réplica `node1` (puerto `8000`):**
```powershell
.\gradlew.bat runNode -PnodeName=node1 -PservicePort=8000
```

**Terminal 3 — Iniciar réplica `node2` (puerto `8001`):**
```powershell
.\gradlew.bat runNode -PnodeName=node2 -PservicePort=8001
```

**Terminal 4 — Iniciar réplica `node3` (puerto `8002`):**
```powershell
.\gradlew.bat runNode -PnodeName=node3 -PservicePort=8002
```

**Terminal 5 — Ejecutar el Cliente en modo automático (`-Pauto=1`) o interactivo:**
```powershell
# Batería automática completa (verifica los 6 servicios, Discovery y Round-Robin 6/6/6)
.\gradlew.bat runClient -Pauto=1

# Menú interactivo en consola
.\gradlew.bat runClient
```

*(En Linux/macOS reemplace `.\gradlew.bat` por `./gradlew`. También están disponibles los alias `runRegistry` y `runClientJava`.)*

### 5.3 Escenario B — Verificación de Timeout (`DEADLINE_EXCEEDED`) y Failover Automático (C4)
Detenga `node2` (`Ctrl + C`) y reinícielo con latencia simulada de `4000 ms`, luego ejecute el cliente con timeout de `1500 ms`:

```powershell
# En la Terminal 3 (node2 lento):
.\gradlew.bat runNode -PnodeName=node2 -PservicePort=8001 -PsimulateDelayMs=4000

# En la Terminal 5 (cliente con timeout estricto de 1500 ms):
.\gradlew.bat runClient -Pauto=1 -PrpcTimeoutMs=1500
```
El cliente detectará `DEADLINE_EXCEEDED` cada vez que Round-Robin seleccione a `node2` y completará la solicitud automáticamente en `node3` sin interrupción.

### 5.4 Escenario C — Caída Abrupta de Nodo y Resiliencia ante Registry Caído
- **Caída de nodo:** cierre la terminal de `node2` y vuelva a ejecutar `.\gradlew.bat runClient -Pauto=1`. El clúster continúa respondiendo con `node1` y `node3` (reparto `9 / 9`) conservando todas las tareas replicadas.
- **Registry caído:** cierre la terminal del `Registry` y ejecute `.\gradlew.bat runClient -Pauto=1`. El cliente informa la indisponibilidad del `Registry` y opera mediante respaldo sin colapsar.

### 5.5 Escenario D — Modo Local sin Registry (`-PregOn=false`)
```powershell
# Terminal 1:
.\gradlew.bat runNode -PregOn=false -PservicePort=8010

# Terminal 2:
.\gradlew.bat runClient -PregOn=false -PservicePort=8010 -Pauto=1
```

---

## 6. Guía de Uso del Menú Interactivo

Al ejecutar `.\gradlew.bat runClient` (sin `-Pauto=1`), el cliente presenta el menú en consola:

1. **Crear tarea (`TaskManager/createTask`):** solicita título, descripción y prioridad (`ALTA`, `MEDIA`, `BAJA`).
2. **Listar tareas (`TaskManager/listTasks`):** permite filtrar por `all`, `pending` o `done`.
3. **Completar tarea (`TaskManager/completeTask`):** marca una tarea como completada indicando su ID (ej. `T-001`).
4. **Eliminar tarea (`TaskManager/deleteTask`):** elimina una tarea por su ID y replica el borrado.
5. **Prueba de ráfaga Round-Robin y Failover:** envía `N` consultas consecutivas mostrando la distribución por nodo y los reintentos exitosos.
6. **Servicio Echo:** envía un texto y muestra la respuesta junto con el nodo que la atendió.
7. **Servicio Joke:** permite consultar `N` chistes o registrar uno nuevo.
8. **Servicio Timer:** iniciar (`start`), consultar (`check`), cerrar (`close`) y listar (`list`) temporizadores.
9. **Servicio Hometowns:** leer, buscar por ciudad o registrar nuevas entradas persistentes.
10. **Servicio RockPaperScissors:** jugar una ronda (`ROCK`/`PAPER`/`SCISSORS`) o consultar el marcador (`leaderboard`).
11. **Consultar estado del Registry:** muestra en vivo los nodos activos y los 21 métodos gRPC registrados.
12. **Ejecutar batería automática completa:** ejecuta la misma verificación que `-Pauto=1`.
0. **Salir:** cierra los canales gRPC limpiamente.

---

## 7. Parámetros Configurables de Gradle

| Parámetro | Valor por defecto | Descripción |
| :--- | :--- | :--- |
| `-PregistryHost` | `localhost` | Host del servidor `Registry` |
| `-PgrpcPort` | `9002` | Puerto gRPC del `Registry` |
| `-PserviceHost` | `localhost` | Host del nodo `TaskServer` |
| `-PservicePort` | `8000` | Puerto gRPC del nodo `TaskServer` |
| `-PnodeName` | `node1` | Identificador legible del nodo |
| `-PregOn` | `true` | `true` usa `Registry`; `false` conecta en modo directo |
| `-Pauto` | `0` | `1` o `true` ejecuta la batería automática sin interacción |
| `-PrpcTimeoutMs` | `2500` | Tiempo máximo de espera por RPC antes de activar failover |
| `-PsimulateDelayMs` | `0` | Retardo artificial en el servidor para probar failover por timeout |

---

## 8. Video Demostrativo

El video demostrativo del clúster (arranque del `Registry`, 3 nodos `TaskServer`, descubrimiento dinámico, balanceo Round-Robin, replicación, detección de timeout con failover automático y tolerancia a fallos) se encuentra incluido en:

- [`media/Demo_ProyectoSDGT_Cristian_Yanqui.mp4`](media/Demo_ProyectoSDGT_Cristian_Yanqui.mp4)
