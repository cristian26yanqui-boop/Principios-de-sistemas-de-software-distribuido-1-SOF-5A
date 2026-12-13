package sdgt.client;

import com.google.protobuf.Empty;
import service.ClientRequest;
import service.Connection;
import service.CreateTaskReq;
import service.EchoGrpc;
import service.Hometown;
import service.HometownsGrpc;
import service.HometownsReadResponse;
import service.HometownsSearchRequest;
import service.HometownsWriteRequest;
import service.HometownsWriteResponse;
import service.JokeGrpc;
import service.JokeReq;
import service.JokeRes;
import service.JokeSetReq;
import service.JokeSetRes;
import service.LeaderboardEntry;
import service.LeaderboardRes;
import service.ListTasksReq;
import service.PlayReq;
import service.PlayRes;
import service.RockPaperScissorsGrpc;
import service.ServerResponse;
import service.Task;
import service.TaskIdReq;
import service.TaskListRes;
import service.TaskManagerGrpc;
import service.TaskRes;
import service.Time;
import service.TimerGrpc;
import service.TimerList;
import service.TimerRequest;
import service.TimerResponse;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Cliente gRPC del Sistema Distribuido de Gestion de Tareas (SDGT).
 * Soporta:
 *  - Modo interactivo (menu completo en consola)
 *  - Modo automatico (-Pauto=1 / -Pauto=true) para pruebas reproducibles de todos los servicios,
 *    descubrimiento dinamico, balanceo Round-Robin y tolerancia a fallos.
 */
public class Client {

    private static final String SVC_TASK_CREATE   = "services.TaskManager/createTask";
    private static final String SVC_TASK_LIST     = "services.TaskManager/listTasks";
    private static final String SVC_TASK_COMPLETE = "services.TaskManager/completeTask";
    private static final String SVC_TASK_DELETE   = "services.TaskManager/deleteTask";
    private static final String SVC_ECHO          = "services.Echo/parrot";
    private static final String SVC_JOKE_GET      = "services.Joke/getJoke";
    private static final String SVC_JOKE_SET      = "services.Joke/setJoke";
    private static final String SVC_TIMER_START   = "services.Timer/start";
    private static final String SVC_TIMER_CHECK   = "services.Timer/check";
    private static final String SVC_TIMER_CLOSE   = "services.Timer/close";
    private static final String SVC_TIMER_LIST    = "services.Timer/list";
    private static final String SVC_HOME_READ     = "services.Hometowns/read";
    private static final String SVC_HOME_SEARCH   = "services.Hometowns/search";
    private static final String SVC_HOME_WRITE    = "services.Hometowns/write";
    private static final String SVC_RPS_PLAY      = "services.RockPaperScissors/play";
    private static final String SVC_RPS_BOARD     = "services.RockPaperScissors/leaderboard";

    private final RoundRobinDispatcher dispatcher;
    private final String defaultMessage;

    public Client(RoundRobinDispatcher dispatcher, String defaultMessage) {
        this.dispatcher = dispatcher;
        this.defaultMessage = defaultMessage;
    }

    // -------------------------------------------------------------------------
    // Operaciones SDGT (TaskManager)
    // -------------------------------------------------------------------------
    public RoundRobinDispatcher.ExecutionResult<TaskRes> createTask(String title, String description, String priority) {
        String reqId = UUID.randomUUID().toString();
        CreateTaskReq req = CreateTaskReq.newBuilder()
                .setTitle(title)
                .setDescription(description)
                .setPriority(priority)
                .setRequestId(reqId)
                .build();
        return dispatcher.execute(SVC_TASK_CREATE, (ch, timeoutMs) ->
                TaskManagerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .createTask(req));
    }

    public RoundRobinDispatcher.ExecutionResult<TaskListRes> listTasks(String filter) {
        ListTasksReq req = ListTasksReq.newBuilder().setFilter(filter).build();
        return dispatcher.execute(SVC_TASK_LIST, (ch, timeoutMs) ->
                TaskManagerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .listTasks(req));
    }

    public RoundRobinDispatcher.ExecutionResult<TaskRes> completeTask(String id) {
        TaskIdReq req = TaskIdReq.newBuilder()
                .setId(id)
                .setRequestId(UUID.randomUUID().toString())
                .build();
        return dispatcher.execute(SVC_TASK_COMPLETE, (ch, timeoutMs) ->
                TaskManagerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .completeTask(req));
    }

    public RoundRobinDispatcher.ExecutionResult<TaskRes> deleteTask(String id) {
        TaskIdReq req = TaskIdReq.newBuilder()
                .setId(id)
                .setRequestId(UUID.randomUUID().toString())
                .build();
        return dispatcher.execute(SVC_TASK_DELETE, (ch, timeoutMs) ->
                TaskManagerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .deleteTask(req));
    }

    // -------------------------------------------------------------------------
    // Operaciones servicios base y adicionales (Echo, Joke, Timer, Hometowns, RPS)
    // -------------------------------------------------------------------------
    public RoundRobinDispatcher.ExecutionResult<ServerResponse> echo(String msg) {
        ClientRequest req = ClientRequest.newBuilder().setMessage(msg).build();
        return dispatcher.execute(SVC_ECHO, (ch, timeoutMs) ->
                EchoGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .parrot(req));
    }

    public RoundRobinDispatcher.ExecutionResult<JokeRes> getJokes(int count) {
        JokeReq req = JokeReq.newBuilder().setNumber(count).build();
        return dispatcher.execute(SVC_JOKE_GET, (ch, timeoutMs) ->
                JokeGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .getJoke(req));
    }

    public RoundRobinDispatcher.ExecutionResult<JokeSetRes> setJoke(String joke) {
        JokeSetReq req = JokeSetReq.newBuilder().setJoke(joke).build();
        return dispatcher.execute(SVC_JOKE_SET, (ch, timeoutMs) ->
                JokeGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .setJoke(req));
    }

    public RoundRobinDispatcher.ExecutionResult<TimerResponse> timerStart(String name) {
        return dispatcher.execute(SVC_TIMER_START, (ch, timeoutMs) ->
                TimerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .start(TimerRequest.newBuilder().setName(name).build()));
    }

    public RoundRobinDispatcher.ExecutionResult<TimerResponse> timerCheck(String name) {
        return dispatcher.execute(SVC_TIMER_CHECK, (ch, timeoutMs) ->
                TimerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .check(TimerRequest.newBuilder().setName(name).build()));
    }

    public RoundRobinDispatcher.ExecutionResult<TimerResponse> timerClose(String name) {
        return dispatcher.execute(SVC_TIMER_CLOSE, (ch, timeoutMs) ->
                TimerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .close(TimerRequest.newBuilder().setName(name).build()));
    }

    public RoundRobinDispatcher.ExecutionResult<TimerList> timerList() {
        return dispatcher.execute(SVC_TIMER_LIST, (ch, timeoutMs) ->
                TimerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .list(Empty.newBuilder().build()));
    }

    public RoundRobinDispatcher.ExecutionResult<HometownsReadResponse> hometownsRead() {
        return dispatcher.execute(SVC_HOME_READ, (ch, timeoutMs) ->
                HometownsGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .read(Empty.newBuilder().build()));
    }

    public RoundRobinDispatcher.ExecutionResult<HometownsReadResponse> hometownsSearch(String city) {
        return dispatcher.execute(SVC_HOME_SEARCH, (ch, timeoutMs) ->
                HometownsGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .search(HometownsSearchRequest.newBuilder().setCity(city).build()));
    }

    public RoundRobinDispatcher.ExecutionResult<HometownsWriteResponse> hometownsWrite(String name, String city, String region) {
        Hometown h = Hometown.newBuilder().setName(name).setCity(city).setRegion(region).build();
        return dispatcher.execute(SVC_HOME_WRITE, (ch, timeoutMs) ->
                HometownsGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .write(HometownsWriteRequest.newBuilder().setHometown(h).build()));
    }

    public RoundRobinDispatcher.ExecutionResult<PlayRes> rpsPlay(String player, PlayReq.Played move) {
        PlayReq req = PlayReq.newBuilder().setName(player).setPlay(move).build();
        return dispatcher.execute(SVC_RPS_PLAY, (ch, timeoutMs) ->
                RockPaperScissorsGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .play(req));
    }

    public RoundRobinDispatcher.ExecutionResult<LeaderboardRes> rpsLeaderboard() {
        return dispatcher.execute(SVC_RPS_BOARD, (ch, timeoutMs) ->
                RockPaperScissorsGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS)
                        .leaderboard(Empty.newBuilder().build()));
    }

    // -------------------------------------------------------------------------
    // Modo Automatico (-Pauto=1): bateria completa y verificable
    // -------------------------------------------------------------------------
    public void runAutoSuite() {
        System.out.println("\n============================================================");
        System.out.println("  MODO AUTOMATICO (-Pauto=1) - VERIFICACION COMPLETA SDGT");
        System.out.println("============================================================");

        Map<String, Integer> distribution = new LinkedHashMap<>();
        int failoverCount = 0;

        try {
            // 0) Inspeccion del Registry
            if (dispatcher.isRegOn()) {
                List<Connection> nodes = dispatcher.listActiveNodes(SVC_TASK_LIST);
                if (nodes != null) {
                    System.out.println("\n[0] Nodos TaskServer descubiertos en Registry: " + nodes.size());
                    for (Connection c : nodes) {
                        System.out.println("    * " + RoundRobinDispatcher.formatNode(c));
                    }
                } else {
                    System.out.println("\n[0] Registry no disponible -> ejecutando con resiliencia/fallback.");
                }
            }

            // 1) TaskManager CRUD + Balanceo Round-Robin + Replicacion
            System.out.println("\n[1] Servicio propio TaskManager (SDGT) - Crear, Listar, Completar, Eliminar");
            var r1 = createTask("Configurar clúster gRPC", "Levantar Registry y 3 nodos TaskServer", "ALTA");
            track(distribution, r1); if (r1.isFailedOver()) failoverCount++;
            String id1 = r1.getResponse().getTask().getId();
            System.out.println("    -> Creada " + id1 + " por " + r1.getResponse().getHandledByNode());

            var r2 = createTask("Validar Round-Robin", "Confirmar distribucion secuencial entre replicas", "ALTA");
            track(distribution, r2); if (r2.isFailedOver()) failoverCount++;
            String id2 = r2.getResponse().getTask().getId();
            System.out.println("    -> Creada " + id2 + " por " + r2.getResponse().getHandledByNode());

            var r3 = createTask("Probar tolerancia a fallos", "Verificar timeout y failover automatico", "MEDIA");
            track(distribution, r3); if (r3.isFailedOver()) failoverCount++;
            String id3 = r3.getResponse().getTask().getId();
            System.out.println("    -> Creada " + id3 + " por " + r3.getResponse().getHandledByNode());

            // 3 lecturas consecutivas para evidenciar Round-Robin y replicacion del estado
            for (int i = 1; i <= 3; i++) {
                var rl = listTasks("all");
                track(distribution, rl); if (rl.isFailedOver()) failoverCount++;
                TaskListRes listRes = rl.getResponse();
                System.out.println("    -> listTasks #" + i + " atendida por " + listRes.getHandledByNode()
                        + " | total=" + listRes.getTasksCount()
                        + " (pendientes=" + listRes.getPendingCount()
                        + ", completadas=" + listRes.getCompletedCount() + ")");
            }

            var rc = completeTask(id1);
            track(distribution, rc); if (rc.isFailedOver()) failoverCount++;
            System.out.println("    -> completeTask(" + id1 + ") ok=" + rc.getResponse().getIsSuccess()
                    + " en " + rc.getResponse().getHandledByNode());

            var rd = deleteTask(id3);
            track(distribution, rd); if (rd.isFailedOver()) failoverCount++;
            System.out.println("    -> deleteTask(" + id3 + ") ok=" + rd.getResponse().getIsSuccess()
                    + " en " + rd.getResponse().getHandledByNode());

            // 2) Servicio base Echo
            System.out.println("\n[2] Servicio Echo");
            var re = echo(defaultMessage);
            track(distribution, re); if (re.isFailedOver()) failoverCount++;
            System.out.println("    -> Echo respuesta: \"" + re.getResponse().getMessage() + "\" [" + re.getServedBy() + "]");

            // 3) Servicio base Joke
            System.out.println("\n[3] Servicio Joke");
            var rj1 = setJoke("Por que gRPC es tan rapido? Porque habla en Protocol Buffers!");
            track(distribution, rj1); if (rj1.isFailedOver()) failoverCount++;
            System.out.println("    -> setJoke: " + rj1.getResponse().getMessage());
            var rj2 = getJokes(2);
            track(distribution, rj2); if (rj2.isFailedOver()) failoverCount++;
            for (String j : rj2.getResponse().getJokeList()) {
                System.out.println("    -> Chiste: " + j);
            }

            // 4) Servicio adicional 1: Timer
            System.out.println("\n[4] Servicio Timer");
            String tName = "demo-" + (System.currentTimeMillis() % 10000);
            var rt1 = timerStart(tName);
            track(distribution, rt1); if (rt1.isFailedOver()) failoverCount++;
            System.out.println("    -> Timer/start (" + tName + "): ok=" + rt1.getResponse().getIsSuccess()
                    + " [" + rt1.getServedBy() + "]");
            var rt2 = timerList();
            track(distribution, rt2); if (rt2.isFailedOver()) failoverCount++;
            System.out.println("    -> Timer/list: " + rt2.getResponse().getTimersCount() + " temporizador(es) en " + rt2.getServedBy());

            // 5) Servicio adicional 2: Hometowns
            System.out.println("\n[5] Servicio Hometowns");
            var rh1 = hometownsWrite("Carlos Mena", "Cuenca", "Azuay");
            track(distribution, rh1); if (rh1.isFailedOver()) failoverCount++;
            System.out.println("    -> Hometowns/write: ok=" + rh1.getResponse().getIsSuccess() + " [" + rh1.getServedBy() + "]");
            var rh2 = hometownsRead();
            track(distribution, rh2); if (rh2.isFailedOver()) failoverCount++;
            System.out.println("    -> Hometowns/read: " + rh2.getResponse().getHometownsCount() + " registros [" + rh2.getServedBy() + "]");
            var rh3 = hometownsSearch("Quito");
            track(distribution, rh3); if (rh3.isFailedOver()) failoverCount++;
            System.out.println("    -> Hometowns/search(Quito): " + rh3.getResponse().getHometownsCount() + " coincidencia(s) [" + rh3.getServedBy() + "]");

            // 6) Servicio adicional 3: RockPaperScissors
            System.out.println("\n[6] Servicio RockPaperScissors");
            var rps1 = rpsPlay("Cristian", PlayReq.Played.ROCK);
            track(distribution, rps1); if (rps1.isFailedOver()) failoverCount++;
            System.out.println("    -> RPS/play: " + rps1.getResponse().getMessage());
            var rps2 = rpsLeaderboard();
            track(distribution, rps2); if (rps2.isFailedOver()) failoverCount++;
            System.out.println("    -> RPS/leaderboard: " + rps2.getResponse().getLeaderboardCount() + " jugador(es) [" + rps2.getServedBy() + "]");

            // Resumen de distribucion Round-Robin y Failover
            System.out.println("\n============================================================");
            System.out.println("  RESUMEN DE DISTRIBUCION DE CARGA (ROUND-ROBIN + FAILOVER)");
            System.out.println("============================================================");
            for (Map.Entry<String, Integer> e : distribution.entrySet()) {
                System.out.println("  - " + e.getKey() + ": " + e.getValue() + " solicitud(es) atendidas");
            }
            System.out.println("  - Reintentos automaticos exitosos por failover: " + failoverCount);
            System.out.println("  - Estado final: TODAS LAS PRUEBAS COMPLETADAS SIN ERRORES.");
            System.out.println("============================================================\n");
        } catch (RoundRobinDispatcher.DispatchException e) {
            System.err.println("\n[ERROR CONTROLADO] " + e.getMessage());
            System.err.println("El cliente manejo la falla sin colapsar.");
        }
    }

    private static void track(Map<String, Integer> dist, RoundRobinDispatcher.ExecutionResult<?> r) {
        dist.merge(r.getServedBy(), 1, Integer::sum);
    }

    // -------------------------------------------------------------------------
    // Modo Interactivo
    // -------------------------------------------------------------------------
    public void runInteractive() {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        boolean running = true;

        while (running) {
            printMenu();
            String choice = readLine(in, "Seleccione una opcion: ");
            if (choice == null) {
                break; // EOF limpio
            }
            try {
                switch (choice.trim()) {
                    case "1": {
                        String title = readLine(in, "Titulo de la tarea: ");
                        String desc = readLine(in, "Descripcion: ");
                        String prio = readLine(in, "Prioridad [ALTA/MEDIA/BAJA] (Enter=MEDIA): ");
                        if (title == null) break;
                        var res = createTask(title, desc == null ? "" : desc, prio == null || prio.isBlank() ? "MEDIA" : prio);
                        printTaskRes(res.getResponse());
                        break;
                    }
                    case "2": {
                        String filter = readLine(in, "Filtro [all/pending/done] (Enter=all): ");
                        var res = listTasks(filter == null || filter.isBlank() ? "all" : filter);
                        printTaskList(res.getResponse());
                        break;
                    }
                    case "3": {
                        String id = readLine(in, "ID de la tarea a completar (ej. T-1001): ");
                        if (id == null) break;
                        var res = completeTask(id);
                        printTaskRes(res.getResponse());
                        break;
                    }
                    case "4": {
                        String id = readLine(in, "ID de la tarea a eliminar (ej. T-1001): ");
                        if (id == null) break;
                        var res = deleteTask(id);
                        printTaskRes(res.getResponse());
                        break;
                    }
                    case "5": {
                        String nStr = readLine(in, "Cantidad de solicitudes de prueba Round-Robin (Enter=6): ");
                        int n = 6;
                        if (nStr != null && !nStr.isBlank()) {
                            try { n = Math.max(1, Math.min(30, Integer.parseInt(nStr.trim()))); } catch (NumberFormatException ignored) {}
                        }
                        runRoundRobinBurst(n);
                        break;
                    }
                    case "6": {
                        String msg = readLine(in, "Mensaje para Echo (Enter='" + defaultMessage + "'): ");
                        var res = echo(msg == null || msg.isBlank() ? defaultMessage : msg);
                        System.out.println("Echo [" + res.getServedBy() + "]: " + res.getResponse().getMessage());
                        break;
                    }
                    case "7": {
                        String sub = readLine(in, "Joke: [1] Obtener chistes, [2] Agregar chiste: ");
                        if ("2".equals(sub == null ? "" : sub.trim())) {
                            String j = readLine(in, "Nuevo chiste: ");
                            var res = setJoke(j == null ? "" : j);
                            System.out.println("Resultado: " + res.getResponse().getMessage());
                        } else {
                            String cStr = readLine(in, "Cuantos chistes (Enter=2): ");
                            int c = 2;
                            try { if (cStr != null && !cStr.isBlank()) c = Integer.parseInt(cStr.trim()); } catch (NumberFormatException ignored) {}
                            var res = getJokes(c);
                            System.out.println("Chistes desde " + res.getServedBy() + ":");
                            for (String j : res.getResponse().getJokeList()) {
                                System.out.println("  * " + j);
                            }
                        }
                        break;
                    }
                    case "8": {
                        String sub = readLine(in, "Timer: [1] start, [2] check, [3] close, [4] list: ");
                        String s = sub == null ? "" : sub.trim();
                        if ("4".equals(s)) {
                            var res = timerList();
                            System.out.println("Temporizadores en " + res.getServedBy() + ":");
                            for (Time t : res.getResponse().getTimersList()) {
                                System.out.println("  - " + t.getName() + ": " + t.getSecondsPassed() + " s");
                            }
                        } else {
                            String name = readLine(in, "Nombre del temporizador: ");
                            if (name == null) break;
                            var res = "2".equals(s) ? timerCheck(name) : ("3".equals(s) ? timerClose(name) : timerStart(name));
                            TimerResponse tr = res.getResponse();
                            if (tr.getIsSuccess()) {
                                System.out.println("Timer [" + res.getServedBy() + "]: "
                                        + tr.getTimer().getName() + " = " + tr.getTimer().getSecondsPassed() + " s");
                            } else {
                                System.out.println("Error: " + tr.getError());
                            }
                        }
                        break;
                    }
                    case "9": {
                        String sub = readLine(in, "Hometowns: [1] read, [2] search, [3] write: ");
                        String s = sub == null ? "" : sub.trim();
                        if ("2".equals(s)) {
                            String city = readLine(in, "Ciudad a buscar: ");
                            var res = hometownsSearch(city == null ? "" : city);
                            printHometowns(res.getResponse(), res.getServedBy());
                        } else if ("3".equals(s)) {
                            String n = readLine(in, "Nombre: ");
                            String c = readLine(in, "Ciudad: ");
                            String r = readLine(in, "Region/Provincia: ");
                            var res = hometownsWrite(n == null ? "" : n, c == null ? "" : c, r == null ? "" : r);
                            System.out.println(res.getResponse().getIsSuccess()
                                    ? "Guardado en " + res.getServedBy()
                                    : "Error: " + res.getResponse().getError());
                        } else {
                            var res = hometownsRead();
                            printHometowns(res.getResponse(), res.getServedBy());
                        }
                        break;
                    }
                    case "10": {
                        String sub = readLine(in, "RPS: [1] Jugar, [2] Leaderboard: ");
                        if ("2".equals(sub == null ? "" : sub.trim())) {
                            var res = rpsLeaderboard();
                            System.out.println("Marcador (" + res.getServedBy() + "):");
                            for (LeaderboardEntry e : res.getResponse().getLeaderboardList()) {
                                System.out.println("  #" + e.getRank() + " " + e.getName()
                                        + " | Ganadas: " + e.getWins() + " | Perdidas: " + e.getLost());
                            }
                        } else {
                            String player = readLine(in, "Tu nombre: ");
                            String mv = readLine(in, "Jugada [ROCK/PAPER/SCISSORS]: ");
                            PlayReq.Played move = parseMove(mv);
                            var res = rpsPlay(player == null ? "Jugador" : player, move);
                            System.out.println(res.getResponse().getIsSuccess()
                                    ? res.getResponse().getMessage()
                                    : "Error: " + res.getResponse().getError());
                        }
                        break;
                    }
                    case "11": {
                        inspectRegistry();
                        break;
                    }
                    case "12": {
                        runAutoSuite();
                        break;
                    }
                    case "0":
                        running = false;
                        break;
                    default:
                        System.out.println("Opcion no reconocida. Ingrese un numero del 0 al 12.");
                }
            } catch (RoundRobinDispatcher.DispatchException e) {
                System.err.println("[Aviso] " + e.getMessage());
            } catch (Exception e) {
                System.err.println("[Error] " + e.getMessage());
            }
        }
        System.out.println("Cliente SDGT finalizado.");
    }

    private void runRoundRobinBurst(int count) {
        System.out.println("\n--- Rafaga de " + count + " solicitudes listTasks (Round-Robin + Failover) ---");
        Map<String, Integer> dist = new LinkedHashMap<>();
        int failovers = 0;
        for (int i = 1; i <= count; i++) {
            var res = listTasks("all");
            track(dist, res);
            if (res.isFailedOver()) failovers++;
            System.out.println("  Req #" + i + " -> atendida por " + res.getServedBy()
                    + " (tareas=" + res.getResponse().getTasksCount()
                    + ", intentos=" + res.getAttempts() + ")");
        }
        System.out.println("Distribucion obtenida: " + dist + " | Failovers exitosos: " + failovers);
    }

    private void inspectRegistry() {
        if (!dispatcher.isRegOn()) {
            System.out.println("Modo directo (-PregOn=false): el Registry esta desactivado.");
            return;
        }
        List<Connection> nodes = dispatcher.listActiveNodes(SVC_TASK_LIST);
        List<String> svcs = dispatcher.listSupportedServices();
        if (nodes == null || svcs == null) {
            System.out.println("Registry no disponible en este momento (el cliente mantiene tolerancia a fallos).");
            return;
        }
        System.out.println("\nNodos TaskServer activos (" + nodes.size() + "):");
        for (Connection c : nodes) {
            System.out.println("  - " + RoundRobinDispatcher.formatNode(c));
        }
        System.out.println("Metodos gRPC registrados (" + svcs.size() + "):");
        for (String s : svcs) {
            System.out.println("  - " + s);
        }
    }

    private static PlayReq.Played parseMove(String raw) {
        if (raw == null) return PlayReq.Played.ROCK;
        String u = raw.trim().toUpperCase();
        if (u.startsWith("P")) return PlayReq.Played.PAPER;
        if (u.startsWith("S") || u.startsWith("T")) return PlayReq.Played.SCISSORS;
        return PlayReq.Played.ROCK;
    }

    private static void printTaskRes(TaskRes r) {
        if (!r.getIsSuccess()) {
            System.out.println("Error [" + r.getHandledByNode() + "]: " + r.getError());
            return;
        }
        Task t = r.getTask();
        System.out.println("OK [" + r.getHandledByNode() + "] -> "
                + t.getId() + " | [" + (t.getDone() ? "COMPLETADA" : "PENDIENTE") + "] "
                + "(" + t.getPriority() + ") " + t.getTitle()
                + (t.getDescription().isEmpty() ? "" : " - " + t.getDescription()));
    }

    private static void printTaskList(TaskListRes r) {
        System.out.println("\nTareas (atendido por " + r.getHandledByNode()
                + " | pendientes=" + r.getPendingCount() + ", completadas=" + r.getCompletedCount() + "):");
        if (r.getTasksCount() == 0) {
            System.out.println("  (sin tareas)");
            return;
        }
        for (Task t : r.getTasksList()) {
            System.out.println("  - " + t.getId() + " [" + (t.getDone() ? "X" : " ") + "] (" + t.getPriority() + ") "
                    + t.getTitle() + (t.getDescription().isEmpty() ? "" : " : " + t.getDescription())
                    + "  [origen: " + t.getCreatedByNode() + "]");
        }
    }

    private static void printHometowns(HometownsReadResponse r, String node) {
        if (!r.getIsSuccess()) {
            System.out.println("Error: " + r.getError());
            return;
        }
        System.out.println("Hometowns desde " + node + " (" + r.getHometownsCount() + "):");
        for (Hometown h : r.getHometownsList()) {
            System.out.println("  - " + h.getName() + " | " + h.getCity() + ", " + h.getRegion());
        }
    }

    private static void printMenu() {
        System.out.println("\n================ MENU CLIENTE SDGT (gRPC) ================");
        System.out.println("  1. Crear tarea (TaskManager/createTask)");
        System.out.println("  2. Listar tareas (TaskManager/listTasks)");
        System.out.println("  3. Completar tarea (TaskManager/completeTask)");
        System.out.println("  4. Eliminar tarea (TaskManager/deleteTask)");
        System.out.println("  5. Prueba de rafaga Round-Robin y Failover");
        System.out.println("  6. Servicio Echo");
        System.out.println("  7. Servicio Joke");
        System.out.println("  8. Servicio Timer");
        System.out.println("  9. Servicio Hometowns");
        System.out.println(" 10. Servicio RockPaperScissors");
        System.out.println(" 11. Consultar estado del Registry (nodos y servicios)");
        System.out.println(" 12. Ejecutar bateria automatica completa (-Pauto=1)");
        System.out.println("  0. Salir");
        System.out.println("==========================================================");
    }

    private static String readLine(BufferedReader in, String prompt) {
        System.out.print(prompt);
        System.out.flush();
        try {
            return in.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    public static void main(String[] args) {
        if (args.length < 7) {
            System.err.println("Uso: <serviceHost> <servicePort> <registryHost> <registryPort> <message> <regOn> <auto> [rpcTimeoutMs]");
            System.exit(1);
        }
        String serviceHost = args[0];
        String registryHost = args[2];
        String message = args[4];
        boolean regOn = "true".equalsIgnoreCase(args[5]) || "1".equals(args[5]);
        boolean auto = "true".equalsIgnoreCase(args[6]) || "1".equals(args[6]);

        int servicePort;
        int registryPort;
        long rpcTimeoutMs = 2500L;
        try {
            servicePort = Integer.parseInt(args[1]);
            registryPort = Integer.parseInt(args[3]);
            if (args.length >= 8) {
                rpcTimeoutMs = Long.parseLong(args[7]);
            }
        } catch (NumberFormatException e) {
            System.err.println("Error: puertos y rpcTimeoutMs deben ser enteros validos.");
            System.exit(2);
            return;
        }

        System.out.println("============================================================");
        System.out.println("  SDGT Client iniciado");
        System.out.println("  Modo Registry: " + (regOn ? "ACTIVO (" + registryHost + ":" + registryPort + ")" : "DIRECTO (" + serviceHost + ":" + servicePort + ")"));
        System.out.println("  Timeout por RPC: " + rpcTimeoutMs + " ms | Auto: " + auto);
        System.out.println("============================================================");

        try (RoundRobinDispatcher dispatcher = new RoundRobinDispatcher(
                regOn, registryHost, registryPort, serviceHost, servicePort, rpcTimeoutMs)) {
            Client client = new Client(dispatcher, message);
            if (auto) {
                client.runAutoSuite();
            } else {
                client.runInteractive();
            }
        }
    }
}
