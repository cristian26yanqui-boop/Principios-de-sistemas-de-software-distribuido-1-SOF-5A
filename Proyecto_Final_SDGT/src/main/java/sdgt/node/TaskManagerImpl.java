package sdgt.node;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.stub.StreamObserver;
import org.json.JSONArray;
import org.json.JSONObject;
import service.Connection;
import service.CreateTaskReq;
import service.ListTasksReq;
import service.ReplicateReq;
import service.Task;
import service.TaskIdReq;
import service.TaskListRes;
import service.TaskManagerGrpc;
import service.TaskRes;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Servicio principal del Proyecto Final SDGT (task.proto).
 * Gestiona tareas pendientes con idempotencia por requestId, persistencia atomica en JSON
 * y replicacion automatica entre todas las replicas TaskServer registradas en el Registry.
 */
public class TaskManagerImpl extends TaskManagerGrpc.TaskManagerImplBase {
    private final Node node;
    private final File storeFile;
    private final Map<String, Task> tasks = new LinkedHashMap<>();
    private final Map<String, String> requestIdToTaskId = new LinkedHashMap<>();
    private int nextSeq = 1;

    public TaskManagerImpl(Node node) {
        this.node = node;
        File dir = new File("data");
        dir.mkdirs();
        this.storeFile = new File(dir, "tasks_" + node.getSafeId() + ".json");
        loadFromDisk();
    }

    @Override
    public void createTask(CreateTaskReq req, StreamObserver<TaskRes> responseObserver) {
        node.maybeSimulateDelay("TaskManager/createTask");
        String title = req.getTitle() == null ? "" : req.getTitle().trim();
        String desc = req.getDescription() == null ? "" : req.getDescription().trim();
        String prio = normalizePriority(req.getPriority());
        String reqId = req.getRequestId() == null ? "" : req.getRequestId().trim();

        if (title.isEmpty()) {
            sendTaskRes(responseObserver, false, "El titulo de la tarea no puede estar vacio.", null);
            return;
        }

        Task created;
        boolean newlyCreated = false;
        synchronized (this) {
            if (!reqId.isEmpty() && requestIdToTaskId.containsKey(reqId)) {
                created = tasks.get(requestIdToTaskId.get(reqId));
            } else {
                String id = String.format("T-%03d", nextSeq++);
                while (tasks.containsKey(id)) {
                    id = String.format("T-%03d", nextSeq++);
                }
                created = Task.newBuilder()
                        .setId(id)
                        .setTitle(title)
                        .setDescription(desc)
                        .setPriority(prio)
                        .setDone(false)
                        .setCreatedAt(System.currentTimeMillis())
                        .setCreatedByNode(node.getNodeLabel())
                        .setRequestId(reqId)
                        .build();
                tasks.put(id, created);
                if (!reqId.isEmpty()) {
                    requestIdToTaskId.put(reqId, id);
                }
                saveToDisk();
                newlyCreated = true;
            }
        }

        System.out.println("[" + node.getNodeLabel() + "] TaskManager/createTask -> "
                + created.getId() + " \"" + created.getTitle() + "\" (" + created.getPriority() + ")");
        if (newlyCreated) {
            replicateToPeers(ReplicateReq.Op.UPSERT, created);
        }
        sendTaskRes(responseObserver, true, "", created);
    }

    @Override
    public void listTasks(ListTasksReq req, StreamObserver<TaskListRes> responseObserver) {
        node.maybeSimulateDelay("TaskManager/listTasks");
        String filter = req.getFilter() == null ? "all" : req.getFilter().trim().toLowerCase();
        if (filter.isEmpty()) filter = "all";

        List<Task> result = new ArrayList<>();
        int pending = 0;
        int completed = 0;
        synchronized (this) {
            for (Task t : tasks.values()) {
                if (t.getDone()) completed++; else pending++;
                if ("all".equals(filter)
                        || ("pending".equals(filter) && !t.getDone())
                        || ("done".equals(filter) && t.getDone())) {
                    result.add(t);
                }
            }
        }
        result.sort(Comparator.comparing(Task::getId));

        System.out.println("[" + node.getNodeLabel() + "] TaskManager/listTasks (filter=" + filter
                + ") -> " + result.size() + " tarea(s)");
        TaskListRes res = TaskListRes.newBuilder()
                .setIsSuccess(true)
                .addAllTasks(result)
                .setPendingCount(pending)
                .setCompletedCount(completed)
                .setHandledByNode(node.getNodeLabel())
                .build();
        responseObserver.onNext(res);
        responseObserver.onCompleted();
    }

    @Override
    public void completeTask(TaskIdReq req, StreamObserver<TaskRes> responseObserver) {
        node.maybeSimulateDelay("TaskManager/completeTask");
        String id = req.getId() == null ? "" : req.getId().trim().toUpperCase();
        if (id.isEmpty()) {
            sendTaskRes(responseObserver, false, "Debe indicar el ID de la tarea (ej. T-001).", null);
            return;
        }

        Task updated;
        synchronized (this) {
            Task existing = tasks.get(id);
            if (existing == null) {
                sendTaskRes(responseObserver, false, "No existe ninguna tarea con ID '" + id + "'.", null);
                return;
            }
            updated = existing.toBuilder().setDone(true).build();
            tasks.put(id, updated);
            saveToDisk();
        }

        System.out.println("[" + node.getNodeLabel() + "] TaskManager/completeTask -> " + id + " COMPLETADA");
        replicateToPeers(ReplicateReq.Op.UPSERT, updated);
        sendTaskRes(responseObserver, true, "", updated);
    }

    @Override
    public void deleteTask(TaskIdReq req, StreamObserver<TaskRes> responseObserver) {
        node.maybeSimulateDelay("TaskManager/deleteTask");
        String id = req.getId() == null ? "" : req.getId().trim().toUpperCase();
        if (id.isEmpty()) {
            sendTaskRes(responseObserver, false, "Debe indicar el ID de la tarea a eliminar.", null);
            return;
        }

        Task removed;
        synchronized (this) {
            removed = tasks.remove(id);
            if (removed == null) {
                sendTaskRes(responseObserver, false, "No existe ninguna tarea con ID '" + id + "'.", null);
                return;
            }
            if (!removed.getRequestId().isEmpty()) {
                requestIdToTaskId.remove(removed.getRequestId());
            }
            saveToDisk();
        }

        System.out.println("[" + node.getNodeLabel() + "] TaskManager/deleteTask -> " + id + " ELIMINADA");
        replicateToPeers(ReplicateReq.Op.DELETE, removed);
        sendTaskRes(responseObserver, true, "", removed);
    }

    @Override
    public void replicate(ReplicateReq req, StreamObserver<TaskRes> responseObserver) {
        Task t = req.getTask();
        synchronized (this) {
            if (req.getOp() == ReplicateReq.Op.UPSERT) {
                tasks.put(t.getId(), t);
                if (!t.getRequestId().isEmpty()) {
                    requestIdToTaskId.put(t.getRequestId(), t.getId());
                }
                bumpSeqFromId(t.getId());
            } else if (req.getOp() == ReplicateReq.Op.DELETE) {
                Task old = tasks.remove(t.getId());
                if (old != null && !old.getRequestId().isEmpty()) {
                    requestIdToTaskId.remove(old.getRequestId());
                }
            }
            saveToDisk();
        }
        System.out.println("[" + node.getNodeLabel() + "] Replicacion recibida: " + req.getOp() + " " + t.getId());
        sendTaskRes(responseObserver, true, "", t);
    }

    /** Al arrancar e incorporarse al cluster, sincroniza tareas existentes desde una replica activa. */
    public void syncFromPeer() {
        RegisterAgent reg = node.getRegisterAgent();
        if (reg == null) return;
        List<Connection> peers = reg.findPeerNodes("services.TaskManager/listTasks");
        for (Connection peer : peers) {
            ManagedChannel ch = ManagedChannelBuilder.forAddress(peer.getUri(), peer.getPort())
                    .usePlaintext()
                    .build();
            try {
                TaskManagerGrpc.TaskManagerBlockingStub stub = TaskManagerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(1500, TimeUnit.MILLISECONDS);
                TaskListRes res = stub.listTasks(ListTasksReq.newBuilder().setFilter("all").build());
                if (res.getIsSuccess() && res.getTasksCount() > 0) {
                    synchronized (this) {
                        for (Task t : res.getTasksList()) {
                            tasks.put(t.getId(), t);
                            if (!t.getRequestId().isEmpty()) {
                                requestIdToTaskId.put(t.getRequestId(), t.getId());
                            }
                            bumpSeqFromId(t.getId());
                        }
                        saveToDisk();
                    }
                    System.out.println("[" + node.getNodeLabel() + "] Sincronizadas "
                            + res.getTasksCount() + " tarea(s) desde " + peer.getName()
                            + " (" + peer.getUri() + ":" + peer.getPort() + ").");
                    return;
                }
            } catch (Exception ignored) {
                // intentar con el siguiente peer
            } finally {
                shutdownQuietly(ch);
            }
        }
    }

    private void replicateToPeers(ReplicateReq.Op op, Task task) {
        RegisterAgent reg = node.getRegisterAgent();
        if (reg == null) return;
        List<Connection> peers = reg.findPeerNodes("services.TaskManager/replicate");
        if (peers.isEmpty()) return;

        ReplicateReq rep = ReplicateReq.newBuilder().setOp(op).setTask(task).build();
        for (Connection peer : peers) {
            ManagedChannel ch = ManagedChannelBuilder.forAddress(peer.getUri(), peer.getPort())
                    .usePlaintext()
                    .build();
            try {
                TaskManagerGrpc.newBlockingStub(ch)
                        .withDeadlineAfter(1200, TimeUnit.MILLISECONDS)
                        .replicate(rep);
            } catch (Exception e) {
                System.err.println("[" + node.getNodeLabel() + "] Aviso: replica "
                        + peer.getName() + " (" + peer.getUri() + ":" + peer.getPort()
                        + ") no respondio durante replicacion (" + e.getMessage() + ").");
            } finally {
                shutdownQuietly(ch);
            }
        }
    }

    private void sendTaskRes(StreamObserver<TaskRes> obs, boolean ok, String error, Task task) {
        TaskRes.Builder b = TaskRes.newBuilder()
                .setIsSuccess(ok)
                .setError(error == null ? "" : error)
                .setHandledByNode(node.getNodeLabel());
        if (task != null) b.setTask(task);
        obs.onNext(b.build());
        obs.onCompleted();
    }

    private void bumpSeqFromId(String id) {
        if (id != null && id.startsWith("T-")) {
            try {
                int n = Integer.parseInt(id.substring(2));
                if (n >= nextSeq) nextSeq = n + 1;
            } catch (NumberFormatException ignored) {}
        }
    }

    private static String normalizePriority(String p) {
        if (p == null || p.trim().isEmpty()) return "MEDIA";
        String up = p.trim().toUpperCase();
        if (up.startsWith("A")) return "ALTA";
        if (up.startsWith("B")) return "BAJA";
        return "MEDIA";
    }

    private void loadFromDisk() {
        if (!storeFile.exists()) return;
        try {
            String raw = Files.readString(storeFile.toPath(), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Task t = Task.newBuilder()
                        .setId(o.optString("id", ""))
                        .setTitle(o.optString("title", ""))
                        .setDescription(o.optString("description", ""))
                        .setPriority(o.optString("priority", "MEDIA"))
                        .setDone(o.optBoolean("done", false))
                        .setCreatedAt(o.optLong("createdAt", 0L))
                        .setCreatedByNode(o.optString("createdByNode", ""))
                        .setRequestId(o.optString("requestId", ""))
                        .build();
                if (!t.getId().isEmpty()) {
                    tasks.put(t.getId(), t);
                    if (!t.getRequestId().isEmpty()) {
                        requestIdToTaskId.put(t.getRequestId(), t.getId());
                    }
                    bumpSeqFromId(t.getId());
                }
            }
        } catch (Exception e) {
            System.err.println("[" + node.getNodeLabel() + "] No se pudo cargar " + storeFile.getName() + ": " + e.getMessage());
        }
    }

    private void saveToDisk() {
        try {
            JSONArray arr = new JSONArray();
            for (Task t : tasks.values()) {
                arr.put(new JSONObject()
                        .put("id", t.getId())
                        .put("title", t.getTitle())
                        .put("description", t.getDescription())
                        .put("priority", t.getPriority())
                        .put("done", t.getDone())
                        .put("createdAt", t.getCreatedAt())
                        .put("createdByNode", t.getCreatedByNode())
                        .put("requestId", t.getRequestId()));
            }
            File tmp = new File(storeFile.getParentFile(), storeFile.getName() + ".tmp");
            Files.writeString(tmp.toPath(), arr.toString(2), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), storeFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[" + node.getNodeLabel() + "] Error guardando " + storeFile.getName() + ": " + e.getMessage());
        }
    }

    private static void shutdownQuietly(ManagedChannel ch) {
        try {
            ch.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
