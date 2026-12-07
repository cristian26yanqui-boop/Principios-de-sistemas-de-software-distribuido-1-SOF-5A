# Aprendizaje Autónomo 2 — Juego Cliente-Servidor con TCP/UDP y Protocolo JSON

**Estudiante:** Cristian Yanqui  
**Asignatura:** Principios de Sistemas de Software Distribuido (5.º semestre · Ingeniería · UIDE)  
**Evaluación:** Unidades 2 y 3 (Protocolos de comunicación, sockets TCP/UDP y algoritmos distribuidos)  
**Video de demostración (HD 720p · 02:42 · subtítulos en español latino):** [Ver en GitHub](https://github.com/cristian26yanqui-boop/Principios-de-sistemas-de-software-distribuido-1-SOF-5A/blob/main/docs/Demo_Autonomo2_Cristian_Yanqui.mp4) · [Descarga directa (.mp4)](https://github.com/cristian26yanqui-boop/Principios-de-sistemas-de-software-distribuido-1-SOF-5A/raw/main/docs/Demo_Autonomo2_Cristian_Yanqui.mp4)

Aplicación cliente-servidor en Java donde el jugador debe adivinar **qué personaje de una película dijo la frase** mostrada en una imagen dentro de un tiempo límite.

- **`tcp/`** — Implementación completa sobre **TCP** con protocolo propio en **JSON**, interfaz gráfica Swing, 6 personajes × 4 pistas, temporizador de 1 minuto, puntuación, marcador persistente (`leaderboard.json`), idempotencia por `requestId` y reinicio de partida.
- **`udp/`** — Implementación reducida sobre **UDP** donde el cliente envía su nombre en JSON y el servidor responde con una imagen (avatar PNG en Base64).
- **`img/`** — Imágenes PNG del juego (24 pistas de personajes, `win.png`, `lose.png` y 5 avatares para UDP). Regenerables con `tools/make_images.ps1`.
- **`docs/uml.png`** — Diagrama UML principal de clases en formato imagen (además de los diagramas Mermaid incluidos en este documento).
- **`docs/Demo_Autonomo2_Cristian_Yanqui.mp4`** — Screencast demostrativo en vivo entre dos computadoras en red (Laptop A cliente ↔ Laptop B servidor en puerto `8080`).

> **Nota sobre el código base (`Starter-2-1.zip`):** El archivo anexo en Canvas corresponde a otras actividades (`activity1` de lista de cadenas y `activity2` con Protobuf y arte ASCII) y no incluye las clases GUI mencionadas en el enunciado (`ClientGui`, `PicturePanel`, `OutputPanel`, `GridMaker`) ni la carpeta `img/`. Conforme a lo indicado por el docente en la sesión de la Semana 4, se desarrolló una implementación propia y completa en Java + Swing + Gradle respetando el 100 % de los requisitos funcionales, técnicos y de rúbrica.

---

## 1. Checklist de requisitos cumplidos

| Requisito de la consigna | Estado | Evidencia en el proyecto |
| :--- | :---: | :--- |
| Cliente y servidor programados por ambos lados | ✅ | `tcp/src/main/java/game/`, `udp/src/main/java/game/` |
| Comunicación TCP con protocolo propio en JSON | ✅ | `Protocol.java`, `ClientHandler.java`, `Client.java` |
| Conjunto de personajes con **4 frases (pistas)** e imagen asociada | ✅ | `Characters.java` (6 personajes × 4 pistas), `img/<id>_1..4.png` |
| Cliente muestra imagen y frase en interfaz gráfica | ✅ | `Client.java` (Swing con panel de imagen, marcador y controles) |
| Comandos `guess`, `more`, `next` | ✅ | `ClientHandler.playOne()` |
| Temporizador: **1 minuto** para adivinar **3 frases distintas** | ✅ | `Game.java` (`LIMIT_MS = 60_000`, `TARGET = 3`) |
| Imagen de **felicitaciones** al ganar y **derrota** al vencer el tiempo | ✅ | `img/win.png`, `img/lose.png` |
| Pregunta si desea continuar; si responde «No», cierra esa conexión y el servidor sigue aceptando clientes | ✅ | `ask_continue` / `continue` (`value: true\|false`); `Server.java` en bucle infinito con `ExecutorService` |
| Versión **UDP** reducida (cliente envía nombre → servidor responde imagen) | ✅ | `udp/src/main/java/game/UdpServer.java` y `UdpClient.java` |
| Dos carpetas separadas `tcp/` y `udp/` | ✅ | `tcp/` y `udp/` con sus propios `build.gradle` y Gradle Wrapper |
| Ejecutable con **Gradle** y parámetros por defecto **`localhost:8080`** | ✅ | Tareas `runServer` y `runClient` (defecto: `localhost`, `8080`) |
| Protocolo JSON con encabezados, `payload` y manejo explícito de errores | ✅ | Sección 4 (incluye `type`, `version`, `requestId`, `payload` y 11 códigos de error) |
| Sistema de puntuación coherente (más intentos = menos puntos) | ✅ | Sección 3 (`max(1, 10 − 2·pistasExtra − fallos)`) |
| Marcador (leaderboard) visible al inicio y final de la partida | ✅ | Panel lateral «Marcador (Top 5)» en la GUI, actualizado en `welcome` y `end` |
| Marcador **persistente** (puntos extra) | ✅ | `Leaderboard.java` → archivo atómico `tcp/leaderboard.json` |
| Robustez, manejo de errores, límites de tamaño y timeouts | ✅ | Sección 5 |
| Documentación `README.md` con checklist, instrucciones, UML y protocolo | ✅ | Este archivo + `docs/uml.png` |
| Video de demostración (screencast, preferiblemente servidor remoto) | ✅ | [docs/Demo_Autonomo2_Cristian_Yanqui.mp4](docs/Demo_Autonomo2_Cristian_Yanqui.mp4) (ejecución remota real entre dos computadoras; ver sección 7) |

---

## 2. Instrucciones de compilación y ejecución (Gradle)

**Requisitos:** **JDK 11 o superior** (ej. OpenJDK / Temurin 17).  
Cada módulo incluye **Gradle Wrapper** (`gradlew.bat` en Windows y `./gradlew` en Linux/macOS), por lo que **no hace falta instalar Gradle globalmente** (aunque también funciona con `gradle` si ya está instalado).

### 2.1. Versión TCP (juego completo)

Abre **dos terminales** en la carpeta `tcp/`:

```bash
# Terminal 1 — Servidor TCP (escucha por defecto en localhost:8080)
cd tcp
./gradlew runServer          # En Windows PowerShell/CMD: .\gradlew.bat runServer

# Terminal 2 — Cliente TCP con GUI (conecta por defecto a localhost:8080)
cd tcp
./gradlew runClient          # En Windows PowerShell/CMD: .\gradlew.bat runClient
```

Con parámetros personalizados (por ejemplo, para conectarse a un servidor remoto):

```bash
# En el servidor remoto (otra PC en red / VM / AWS EC2)
./gradlew runServer -Pport=8080

# En el cliente local (Linux / macOS / CMD)
./gradlew runClient -Phost=<IP_DEL_SERVIDOR> -Pport=8080

# Nota para Windows PowerShell (entrecomillar -P cuando el host lleva puntos):
.\gradlew.bat runClient "-Phost=192.168.110.194" "-Pport=8080"
```

### 2.2. Versión UDP (intercambio nombre → imagen)

> Detén primero el servidor TCP si ambos van a usar el puerto `8080` en la misma máquina, o pasa `-Pport=8081`.

```bash
# Terminal 1 — Servidor UDP (por defecto puerto 8080)
cd udp
./gradlew runServer          # Windows: .\gradlew.bat runServer

# Terminal 2 — Cliente UDP con GUI (por defecto localhost:8080)
cd udp
./gradlew runClient          # Windows: .\gradlew.bat runClient
```

Con host/puerto personalizados:

```bash
./gradlew runClient -Phost=<IP_DEL_SERVIDOR> -Pport=8080
# En Windows PowerShell:
.\gradlew.bat runClient "-Phost=192.168.110.194" "-Pport=8080"
```

### 2.3. Solo compilar / verificar con Gradle

```bash
cd tcp && ./gradlew build
cd ../udp && ./gradlew build
```

> **Notas operativas:**
> - Ejecuta los comandos desde `tcp/` o `udp/`; ambos servidores buscan automáticamente las imágenes en `../img` (o en `img/`, o en `-Dimg.dir=<ruta>`).
> - El marcador persistente se guarda automáticamente en `tcp/leaderboard.json` mediante escritura atómica (`.tmp` + reemplazo).

---

## 3. Mecánica del juego y sistema de puntuación

1. **Inicio:** Al conectarse, el cliente envía `hello` con su nombre. El servidor responde `welcome` (incluyendo el Top 5 del marcador persistente) y de inmediato envía el primer mensaje `round` (`event: "start"`) con la primera imagen/frase.
2. **Objetivo:** Adivinar **3 personajes distintos** dentro de **60 segundos** (el servidor es la única autoridad del reloj).
3. **Catálogo:** 6 personajes de películas (*Darth Vader, Yoda, Terminator, Forrest Gump, Buzz Lightyear, Dory*), cada uno con **4 frases (pistas)** y una imagen PNG asociada por pista.
4. **Comandos durante la partida:**
   - `guess`: envía el nombre del personaje. La comparación normaliza mayúsculas, tildes, puntuación y espacios extra (acepta variantes como `Vader` / `Darth Vader`, `T-800` / `Terminator`, etc.).
   - `more`: entrega la siguiente pista del mismo personaje (hasta 4). Si ya se agotaron las 4 pistas, responde `error` con código `NO_MORE_CLUES`.
   - `next`: cambia a otro personaje no resuelto (sin otorgar puntos).
5. **Fórmula de puntuación (más intentos/pistas = menos puntos):**
   $$\text{puntos} = \max\bigl(1,\; 10 - 2 \cdot (\text{pistaActual} - 1) - \text{fallosEnPersonaje}\bigr)$$
   - Acierto en la pista 1 sin fallos: **10 pts** (máximo de partida: **30 pts**).
   - Acierto en la pista 2 con 1 fallo previo: $10 - 2(1) - 1 = 7\text{ pts}$.
   - Acierto en la pista 4 con 3 fallos previos: $\max(1,\; 10 - 6 - 3) = 1\text{ pt}$.
6. **Fin de partida y continuación:**
   - Si alcanza 3 aciertos antes de los 60 s: `end` con `result: "win"` e imagen `win.png`.
   - Si se agota el minuto: `end` con `result: "lose"` e imagen `lose.png` revelando el personaje actual.
   - El puntaje se guarda en `leaderboard.json` y se envía el Top 5 actualizado.
   - El servidor envía `ask_continue`: si el jugador responde `true`, inicia una nueva partida; si responde `false` (o `quit`), envía `bye`, cierra únicamente esa conexión y continúa escuchando nuevos clientes.

---

## 4. Documentación del Protocolo JSON

### 4.1. Enmarcado (Framing) y estructura general (TCP)

Como **TCP entrega un flujo continuo de bytes sin límites de mensaje**, cada mensaje se serializa como un **objeto JSON compacto en una sola línea UTF-8 terminada en `\n`** (framing por delimitador). El servidor limita las líneas entrantes a `8192` caracteres para evitar agotamiento de memoria.

Todos los mensajes (peticiones y respuestas) comparten el mismo **sobre (encabezados + `payload`)**:

```json
{
  "type": "<tipo_de_mensaje>",
  "version": 1,
  "requestId": "r1",
  "payload": { ... }
}
```

- **`type`** *(encabezado obligatorio, string)*: identifica la operación o tipo de evento.
- **`version`** *(encabezado, int)*: versión del protocolo (`1`).
- **`requestId`** *(encabezado opcional, string)*: identificador correlativo de solicitud; el servidor lo devuelve en la respuesta y lo usa para **idempotencia** dentro de la partida (un reintento con el mismo `requestId` no duplica puntos ni avanza dos veces de pista/personaje).
- **`payload`** *(objeto JSON)*: datos específicos del mensaje.

### 4.2. Mensajes Cliente → Servidor (TCP)

| `type` | Campos dentro de `payload` | Descripción |
| :--- | :--- | :--- |
| `hello` | `name` (string, 1–20 caracteres: letras, números, espacio, `_ . -`) | Registro inicial obligatorio del jugador. |
| `guess` | `answer` (string, 1–100 caracteres) | Envía un intento de respuesta (nombre del personaje). |
| `more` | `{}` (vacío) | Solicita otra pista del mismo personaje (máx. 4). |
| `next` | `{}` (vacío) | Pasa a otro personaje sin sumar puntos. |
| `continue` | `value` (boolean) | Respuesta a `ask_continue` (`true` = nueva partida, `false` = cerrar). |
| `quit` | `{}` (vacío) | Solicita cerrar la sesión inmediatamente. |

### 4.3. Mensajes Servidor → Cliente (TCP)

| `type` | Campos dentro de `payload` | Descripción |
| :--- | :--- | :--- |
| `welcome` | `message`, `target`, `timeLimitMs`, `leaderboard[]` | Confirma el registro y envía el marcador inicial (Top 5). |
| `round` | `event` (`start`\|`correct`\|`wrong`\|`more`\|`next`), `message`, `clue`, `totalClues`, `phrase`, `solved`, `target`, `score`, `timeLeftMs`, `image` *(Base64 PNG; omitida en `wrong` para ahorrar ancho de banda)* | Actualización del estado de la partida. |
| `end` | `result` (`win`\|`lose`), `message`, `solved`, `target`, `score`, `image` *(Base64 de `win.png` o `lose.png`)*, `leaderboard[]` | Resultado final de la partida y marcador actualizado. |
| `ask_continue` | `message` | Consulta si el jugador desea iniciar otra partida. |
| `bye` | `message` | Confirma el cierre ordenado antes de cerrar el socket del cliente. |
| `error` | `code`, `message` | Informa un error recuperable **sin cerrar la conexión**. |

Formato de cada elemento en `leaderboard[]`: `{"name": "Cristian", "score": 28, "date": "2026-12-06 18:10"}`.

### 4.4. Códigos de error explícitos (`type: "error"`)

| `payload.code` | Causa |
| :--- | :--- |
| `BAD_FORMAT` | La línea recibida no es un JSON sintácticamente válido. |
| `MISSING_TYPE` | El objeto JSON no incluye un campo `type` de tipo texto. |
| `MESSAGE_TOO_LONG` | El mensaje supera los 8192 caracteres permitidos. |
| `HELLO_REQUIRED` | Se envió un comando de juego antes de completar `hello`. |
| `INVALID_NAME` | El nombre está vacío, excede 20 caracteres o contiene símbolos prohibidos. |
| `ALREADY_REGISTERED` | El cliente volvió a enviar `hello` estando ya registrado. |
| `EMPTY_ANSWER` | Se envió `guess` con `answer` vacío o solo espacios. |
| `ANSWER_TOO_LONG` | `answer` supera los 100 caracteres. |
| `NO_MORE_CLUES` | Se envió `more` cuando ya se mostraron las 4 pistas del personaje. |
| `UNKNOWN_COMMAND` | El valor de `type` no corresponde a ningún comando del protocolo. |
| `EXPECTED_CONTINUE` | Tras `ask_continue` se envió un comando distinto de `continue` o `quit`. |

### 4.5. Ejemplos completos de intercambio JSON (TCP)

```jsonc
// 1. Conexión inicial
// C -> S
{"type":"hello","version":1,"requestId":"r1","payload":{"name":"Cristian"}}
// S -> C
{"type":"welcome","version":1,"requestId":"r1","payload":{"message":"¡Hola Cristian! Adivina 3 personajes en 60 segundos.","target":3,"timeLimitMs":60000,"leaderboard":[{"name":"Ana","score":28,"date":"2026-12-06 18:05"}]}}
// S -> C (inicio de partida; imagen Base64 abreviada)
{"type":"round","version":1,"payload":{"event":"start","message":"Nueva partida. ¿Quién dijo esta frase?","clue":1,"totalClues":4,"phrase":"Yo soy tu padre.","solved":0,"target":3,"score":0,"timeLeftMs":60000,"image":"iVBORw0KGgo..."}}

// 2. Comando more (otra pista) y respuesta correcta
// C -> S
{"type":"more","version":1,"requestId":"r2","payload":{}}
// S -> C
{"type":"round","version":1,"requestId":"r2","payload":{"event":"more","message":"Otra pista del mismo personaje (2/4).","clue":2,"totalClues":4,"phrase":"Encuentro tu falta de fe perturbadora.","solved":0,"target":3,"score":0,"timeLeftMs":55200,"image":"iVBORw0KGgo..."}}
// C -> S
{"type":"guess","version":1,"requestId":"r3","payload":{"answer":"Darth Vader"}}
// S -> C
{"type":"round","version":1,"requestId":"r3","payload":{"event":"correct","message":"¡Correcto! +8 puntos. Siguiente personaje.","clue":1,"totalClues":4,"phrase":"Sigue nadando, sigue nadando.","solved":1,"target":3,"score":8,"timeLeftMs":51100,"image":"iVBORw0KGgo..."}}

// 3. Respuesta incorrecta (sin reenviar imagen)
// C -> S
{"type":"guess","version":1,"requestId":"r4","payload":{"answer":"Shrek"}}
// S -> C
{"type":"round","version":1,"requestId":"r4","payload":{"event":"wrong","message":"Incorrecto, intenta de nuevo (o pide 'more' / 'next').","clue":1,"totalClues":4,"phrase":"Sigue nadando, sigue nadando.","solved":1,"target":3,"score":8,"timeLeftMs":47500}}

// 4. Ejemplos de mensajes de ERROR
// C -> S (JSON mal formado)
{"type":"guess","payload":{"answer":
// S -> C
{"type":"error","version":1,"payload":{"code":"BAD_FORMAT","message":"El mensaje no es JSON válido"}}

// C -> S (comando inexistente)
{"type":"volar","version":1,"requestId":"r5","payload":{}}
// S -> C
{"type":"error","version":1,"requestId":"r5","payload":{"code":"UNKNOWN_COMMAND","message":"Comando desconocido: volar"}}

// C -> S (pedir una 5.a pista)
{"type":"more","version":1,"requestId":"r6","payload":{}}
// S -> C
{"type":"error","version":1,"requestId":"r6","payload":{"code":"NO_MORE_CLUES","message":"Ya viste las 4 pistas de este personaje"}}

// 5. Fin de partida (victoria o derrota) y cierre
// S -> C
{"type":"end","version":1,"requestId":"r7","payload":{"result":"win","message":"¡Felicitaciones, ganaste la partida!","solved":3,"target":3,"score":28,"image":"iVBORw0KGgo...","leaderboard":[{"name":"Cristian","score":28,"date":"2026-12-06 18:10"}]}}
{"type":"ask_continue","version":1,"payload":{"message":"¿Deseas seguir jugando? Envía {\"type\":\"continue\",\"payload\":{\"value\":true|false}}"}}
// C -> S
{"type":"continue","version":1,"requestId":"r8","payload":{"value":false}}
// S -> C (cierra este socket; el servidor sigue aceptando nuevos clientes)
{"type":"bye","version":1,"requestId":"r8","payload":{"message":"¡Gracias por jugar!"}}
```

### 4.6. Protocolo JSON en la versión UDP (reducida)

Intercambio sin estado: **1 datagrama de petición → 1 datagrama de respuesta** (máx. petición 1024 bytes, máx. respuesta 65000 bytes). Las imágenes de avatar pesan ~3 KB en PNG (~4 KB en Base64), por lo que caben holgadamente en un solo datagrama UDP sin fragmentación extrema.

```jsonc
// C -> S
{"type":"hello","version":1,"requestId":"u1","payload":{"name":"Cristian"}}

// S -> C (avatar determinista segun hash del nombre mod 5)
{"type":"image","version":1,"requestId":"u1","payload":{"name":"Cristian","message":"¡Hola Cristian!","imageName":"avatar_3.png","image":"iVBORw0KGgo..."}}

// S -> C (error: BAD_FORMAT, MISSING_TYPE, UNKNOWN_COMMAND, INVALID_NAME, REQUEST_TOO_LARGE, TOO_LARGE, INTERNAL)
{"type":"error","version":1,"requestId":"u2","payload":{"code":"INVALID_NAME","message":"Nombre de 1 a 20 caracteres (letras, números, espacio, _ . -)"}}
```

Como UDP no garantiza entrega ni orden, `UdpClient` configura un timeout de **3 s** y realiza hasta **3 reintentos** antes de notificar error al usuario.

---

## 5. Robustez, concurrencia y manejo de errores

- **Aislamiento entre clientes:** `Server` utiliza un `ExecutorService` (un hilo por conexión); si un cliente falla o cierra el socket abruptamente (`EOFException`/`IOException`), únicamente termina su hilo y el servidor sigue aceptando nuevas conexiones.
- **Control estricto del tiempo:** El servidor calcula `SO_TIMEOUT` dinámicamente a partir de `deadline - System.currentTimeMillis()`. Si el jugador queda inactivo hasta agotarse los 60 s, el socket despierta con `SocketTimeoutException` y envía `end (lose)` + `lose.png`.
- **Timeouts de seguridad en otras fases:** 30 s en `hello` y 120 s esperando respuesta a `ask_continue`.
- **Idempotencia por `requestId`:** Si se reenvía el mismo `requestId` dentro de una partida, el servidor devuelve la respuesta en caché sin alterar nuevamente el puntaje ni el estado.
- **Validación de entrada y límites:** Rechaza JSON mal formado, mensajes > 8192 caracteres, respuestas vacías o > 100 caracteres, nombres inválidos y comandos fuera de estado (`HELLO_REQUIRED`, `EXPECTED_CONTINUE`).
- **Persistencia segura:** `Leaderboard` sincroniza los accesos concurrentes (`synchronized`) y guarda `leaderboard.json` mediante archivo temporal y `Files.move(..., REPLACE_EXISTING)`.
- **Verificación al arrancar:** Tanto `Server` como `UdpServer` comprueban que todas las imágenes necesarias existan antes de abrir el socket.
- **GUI no bloqueante:** En ambos clientes Swing, toda la E/S de red corre fuera del Event Dispatch Thread (hilo lector dedicado en TCP, `SwingWorker` en UDP), y el diálogo de continuar usa botones integrados que no tapan la imagen de victoria/derrota.

---

## 6. Diagrama UML principal

![Diagrama UML Principal](docs/uml.png)

### 6.1. Diagrama de clases (Mermaid — versión TCP)

```mermaid
classDiagram
    class Server {
        +main(args)
    }
    class ClientHandler {
        -Socket socket
        -Leaderboard leaderboard
        -String name
        +run()
        -handshake() boolean
        -playOne() boolean
        -finish(Game, String, boolean) boolean
        -next(long deadlineMs) JSONObject
        -readLine() String
        -send(JSONObject)
    }
    class Game {
        +TARGET : int = 3
        +LIMIT_MS : long = 60000
        +guess(String) boolean
        +more() boolean
        +next()
        +timeLeftMs() long
        +expired() boolean
        +won() boolean
    }
    class Characters {
        +ALL : List~Character~
        +CLUES : int = 4
        +matches(Character, String) boolean
        +normalize(String) String
    }
    class Character {
        +id : String
        +display : String
        +names : List~String~
        +phrases : List~String~
        +imageFile(int) String
    }
    class Leaderboard {
        -File file
        +add(String, int)
        +top(int) JSONArray
        -save()
    }
    class ImageStore {
        +base64(String) String
        +exists(String) boolean
    }
    class Protocol {
        <<constants>>
        +DEFAULT_PORT : int = 8080
        +message(type, reqId, payload) JSONObject
        +error(reqId, code, msg) JSONObject
        +validName(String) boolean
    }
    class Client {
        <<Swing JFrame>>
        -readLoop()
        -handle(JSONObject)
        -send(String, JSONObject)
    }
    Server --> ClientHandler : crea hilo por cliente
    ClientHandler --> Game
    ClientHandler --> Leaderboard
    ClientHandler --> ImageStore
    ClientHandler ..> Protocol
    Game --> Characters
    Characters *-- Character
    Client ..> Protocol
    Client <..> ClientHandler : TCP :8080 (JSON + \n)
```

### 6.2. Diagrama de secuencia — Flujo TCP

```mermaid
sequenceDiagram
    participant C as Client (Swing GUI)
    participant S as ClientHandler (Servidor TCP :8080)
    C->>S: hello {requestId, payload: {name}}
    S-->>C: welcome {payload: {leaderboard}}
    S-->>C: round(start) {payload: {image, phrase, timeLeftMs}}
    loop Mientras queden < 3 aciertos y tiempo > 0
        C->>S: guess / more / next {requestId, payload}
        S-->>C: round(correct | wrong | more | next) o error
    end
    S-->>C: end {payload: {result: win|lose, image, score, leaderboard}}
    S-->>C: ask_continue
    C->>S: continue {payload: {value}}
    alt value == true
        S-->>C: round(start) (nueva partida)
    else value == false
        S-->>C: bye
        Note over S: Cierra socket de este cliente; el servidor sigue disponible
    end
```

### 6.3. Diagrama de secuencia — Flujo UDP

```mermaid
sequenceDiagram
    participant C as UdpClient (Swing GUI)
    participant S as UdpServer (:8080)
    C->>S: Datagrama JSON {type: hello, requestId, payload: {name}}
    alt Respuesta recibida (< 3 s)
        S-->>C: Datagrama JSON {type: image, payload: {imageName, image(Base64)}}
    else Timeout (3 s)
        C->>S: Reintento (hasta 3 intentos)
    end
```

---

## 7. Video de demostración (ejecución remota real)

- **Archivo en el repositorio:** [`docs/Demo_Autonomo2_Cristian_Yanqui.mp4`](docs/Demo_Autonomo2_Cristian_Yanqui.mp4)
- **Enlace directo en GitHub:** [Ver / Descargar video (MP4 · 1280×720 · 02:42 · subtítulos en español latino)](https://github.com/cristian26yanqui-boop/Principios-de-sistemas-de-software-distribuido-1-SOF-5A/blob/main/docs/Demo_Autonomo2_Cristian_Yanqui.mp4) · [Descarga directa (Raw)](https://github.com/cristian26yanqui-boop/Principios-de-sistemas-de-software-distribuido-1-SOF-5A/raw/main/docs/Demo_Autonomo2_Cristian_Yanqui.mp4)
- **Topología demostrada en vivo:** **Laptop A** (cliente Swing/Gradle, IP `192.168.110.17`) ↔ **Laptop B** (servidores TCP y UDP en vivo, IP `192.168.110.194:8080`, puertos habilitados en firewall).

| Segmento | Contenido demostrado en vivo |
| :--- | :--- |
| `00:00 – 00:22` | Portada, estructura del proyecto en GitHub (`tcp/`, `udp/`, `img/`, `docs/uml.png`, `README.md`) y diagrama UML. |
| `00:22 – 00:41` | Verificación real de red (`ipconfig` de Laptop A) y comandos Gradle para conexión remota hacia Laptop B (`192.168.110.194:8080`). |
| `00:41 – 01:18` | **Partida 1 TCP (Victoria real):** validación de respuesta vacía, 4 pistas con `more` + error explícito `[error NO_MORE_CLUES]`, `next`, intento fallido (`Shrek`), 3 aciertos (*Forrest Gump*, *Buzz Lightyear*, *Darth Vader*), imagen `win.png` (**¡FELICITACIONES!**, 29 pts) y marcador Top 5. |
| `01:18 – 01:45` | **Partida 2 TCP (Derrota real por tiempo):** clic en *Sí, jugar otra partida*, revisión del protocolo JSON y fórmula de puntuación mientras corre el temporizador de 60 s en Laptop B, alerta roja en los últimos 10 s e imagen `lose.png` (**DERROTA**, revelando *Yoda*). |
| `01:45 – 02:07` | **Cierre ordenado + Persistencia:** clic en *No, salir* (`continue: false` → `bye`), conexión inmediata de un segundo cliente real (*Ana*) demostrando servidor siempre disponible y persistencia en `leaderboard.json`. |
| `02:07 – 02:27` | **Versión reducida UDP (`192.168.110.194:8080`):** envío de `Cristian` (`avatar_3.png`) y `Ana` (`avatar_4.png`) con respuesta PNG en Base64 dentro de un datagrama UDP (timeout 3 s, 3 reintentos). |
| `02:27 – 02:42` | Resumen final de verificación de los 12/12 puntos de la rúbrica. |

---

## 8. Estructura de archivos entregados

```text
autonomo2/
├── README.md
├── .gitignore
├── docs/
│   ├── uml.png                                # Diagrama UML principal (imagen)
│   └── Demo_Autonomo2_Cristian_Yanqui.mp4     # Video de demostración (HD 720p, subtítulos)
├── img/                                       # 24 imágenes de pistas + win.png + lose.png + 5 avatares UDP
├── tools/
│   ├── phrases.json               # Catálogo fuente de frases
│   ├── make_images.ps1            # Regenera todas las imágenes en img/
│   └── make_uml.ps1               # Regenera docs/uml.png
├── tcp/
│   ├── build.gradle · settings.gradle
│   ├── gradlew · gradlew.bat · gradle/wrapper/
│   └── src/main/java/game/        # Server, ClientHandler, Client, Game, Characters, Leaderboard, ImageStore, Protocol
└── udp/
    ├── build.gradle · settings.gradle
    ├── gradlew · gradlew.bat · gradle/wrapper/
    └── src/main/java/game/        # UdpServer, UdpClient, ImageStore, Protocol
```
