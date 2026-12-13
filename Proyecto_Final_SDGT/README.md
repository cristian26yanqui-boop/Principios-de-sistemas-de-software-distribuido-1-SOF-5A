# Sistema Distribuido de Gestión de Tareas (SDGT)

**Estudiante:** Cristian Yanqui  
**Asignatura:** Principios de Sistemas de Software Distribuido (`1-SOF-5A`)  
**Docente:** Flavio Eduardo López Vasco  
**Universidad:** Universidad Internacional del Ecuador (UIDE)

## Descripción del proyecto

SDGT es una aplicación distribuida desarrollada en Java con Gradle, gRPC y Protocol Buffers para gestionar tareas pendientes sobre múltiples nodos replicados. El sistema incorpora registro y descubrimiento dinámico mediante un servidor central `Registry`, balanceo de carga **Round-Robin** en el cliente, replicación de tareas entre nodos y tolerancia a fallos mediante timeouts y reintentos automáticos.

## Arquitectura

```text
                       +-----------------------------------+
                       |        Registry Service           |
                       |   registry.Server (:9002 gRPC)    |
                       +----------------+------------------+
                          ^             ^               ^
             findServers()|             | register()    |
                          |             |               |
+-------------------------+----+        |   +-----------+----------------------+
|      Client Application      |        +---+ TaskServer node1 (localhost:8000)|
|  sdgt.client.Client          |            | data/tasks_node1_8000.json       |
|  RoundRobinDispatcher        |   gRPC     +----------------+-----------------+
|  - Consulta al Registry      +----------->|                | replicate()
|  - Balanceo Round-Robin      +----------->|   +------------+-----------------+
|  - Timeout y reintento       +----------->|   | TaskServer node2 (:8001)     |
+------------------------------+            |   +------------+-----------------+
                                            |                | replicate()
                                            |   +------------+-----------------+
                                            +-->| TaskServer node3 (:8002)     |
                                                +------------------------------+
```

### Funcionamiento principal

- **Registro y descubrimiento dinámico:** cada `TaskServer` (`sdgt.node.Node`) se registra automáticamente en el `Registry` al iniciar usando `RegisterAgent`. Si el `Registry` aún no está encendido, el nodo reintenta en segundo plano cada 5 segundos. Antes de cada solicitud, el cliente consulta `Registry.findServers(...)` para obtener los nodos activos.
- **Balanceo de carga Round-Robin:** `RoundRobinDispatcher` ordena de forma determinista los nodos devueltos por el `Registry` (`host:port`) y asigna las solicitudes en secuencia mediante un contador atómico (`node1 -> node2 -> node3 -> node1 ...`).
- **Tolerancia a fallos y replicación:** cada llamada gRPC tiene un límite de tiempo (`withDeadlineAfter`, 2500 ms por defecto). Si un nodo tarda demasiado (`DEADLINE_EXCEEDED`) o se desconecta (`UNAVAILABLE`), el cliente reintenta automáticamente en las demás réplicas disponibles. Las escrituras de `TaskManager` se replican entre nodos activos (`TaskManager/replicate`) y utilizan un `requestId` para evitar duplicados en reintentos. Si el `Registry` deja de responder, el cliente usa la caché de nodos conocidos o el nodo directo configurado sin cerrarse.

## Servicios gRPC incluidos

- **`TaskManager`** (`src/main/proto/services/task.proto`): `createTask`, `listTasks`, `completeTask`, `deleteTask` y `replicate` (con persistencia en JSON).
- **`Echo`** (`echomessage.proto`): `parrot`.
- **`Joke`** (`joke.proto`): `getJoke`, `setJoke`.
- **`Timer`** (`timer.proto`): `start`, `check`, `close`, `list`.
- **`Hometowns`** (`hometowns.proto`): `read`, `search`, `write` (con persistencia en JSON).
- **`RockPaperScissors`** (`rockpaperscissors.proto`): `play`, `leaderboard`.

## Requisitos

- Java JDK 11 o superior.
- Gradle Wrapper incluido en el proyecto (`gradlew.bat` en Windows, `./gradlew` en Linux/macOS).

## Compilación y ejecución

### Compilar
```powershell
.\gradlew.bat build --no-daemon
```
*(En Linux/macOS usar `./gradlew build --no-daemon`.)*

### 1. Clúster con Registry y 3 nodos TaskServer
Abrir una terminal por proceso en la raíz del proyecto:

```powershell
# Terminal 1 - Registry central (puerto gRPC 9002)
.\gradlew.bat runRegistryServer

# Terminal 2 - Nodo 1
.\gradlew.bat runNode -PnodeName=node1 -PservicePort=8000

# Terminal 3 - Nodo 2
.\gradlew.bat runNode -PnodeName=node2 -PservicePort=8001

# Terminal 4 - Nodo 3
.\gradlew.bat runNode -PnodeName=node3 -PservicePort=8002
```

### 2. Ejecutar el cliente
```powershell
# Modo automático (prueba todos los servicios y muestra el reparto Round-Robin)
.\gradlew.bat runClient -Pauto=1

# Modo interactivo (menú en consola)
.\gradlew.bat runClient
```

### 3. Probar detección de timeout y failover automático
Detener `node2` y reiniciarlo con latencia simulada de `4000 ms`, luego ejecutar el cliente con un timeout de `1500 ms`:

```powershell
# Terminal 3
.\gradlew.bat runNode -PnodeName=node2 -PservicePort=8001 -PsimulateDelayMs=4000

# Terminal 5
.\gradlew.bat runClient -Pauto=1 -PrpcTimeoutMs=1500
```

También se puede cerrar por completo el proceso de `node2` o del `Registry` y volver a ejecutar `.\gradlew.bat runClient -Pauto=1` para verificar la continuidad del servicio.

### 4. Modo local sin Registry
```powershell
# Terminal 1
.\gradlew.bat runNode -PregOn=false -PservicePort=8010

# Terminal 2
.\gradlew.bat runClient -PregOn=false -PservicePort=8010 -Pauto=1
```

## Guía de uso del menú interactivo

Al ejecutar `.\gradlew.bat runClient`, se muestran las siguientes opciones:
1. Crear tarea (`title`, `description`, `priority`: `ALTA`, `MEDIA` o `BAJA`).
2. Listar tareas (`all`, `pending` o `done`).
3. Completar tarea indicando su ID (por ejemplo, `T-001`).
4. Eliminar tarea indicando su ID.
5. Ejecutar una ráfaga de consultas para verificar Round-Robin y failover.
6. Probar `Echo`.
7. Probar `Joke` (obtener o agregar chistes).
8. Probar `Timer` (`start`, `check`, `close`, `list`).
9. Probar `Hometowns` (`read`, `search`, `write`).
10. Probar `RockPaperScissors` (`play`, `leaderboard`).
11. Consultar nodos y servicios registrados en el `Registry`.
12. Ejecutar la batería automática (`-Pauto=1`).
0. Salir.

## Parámetros de Gradle

| Parámetro | Por defecto | Uso |
| :--- | :--- | :--- |
| `-PregistryHost` | `localhost` | Host del Registry |
| `-PgrpcPort` | `9002` | Puerto gRPC del Registry |
| `-PserviceHost` | `localhost` | Host del TaskServer |
| `-PservicePort` | `8000` | Puerto gRPC del TaskServer |
| `-PnodeName` | `node1` | Nombre del nodo |
| `-PregOn` | `true` | Activa o desactiva el uso del Registry |
| `-Pauto` | `0` | `1` o `true` ejecuta el modo automático |
| `-PrpcTimeoutMs` | `2500` | Timeout por RPC en milisegundos |
| `-PsimulateDelayMs` | `0` | Latencia artificial en el nodo para pruebas de timeout |

## Video demostrativo

El video de ejecución del sistema está disponible en [`media/Demo_ProyectoSDGT_Cristian_Yanqui.mp4`](media/Demo_ProyectoSDGT_Cristian_Yanqui.mp4).
