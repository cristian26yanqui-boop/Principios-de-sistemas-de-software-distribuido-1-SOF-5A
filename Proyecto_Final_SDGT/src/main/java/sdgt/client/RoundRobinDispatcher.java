package sdgt.client;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import service.Connection;
import service.FindServersReq;
import service.GetServicesReq;
import service.RegistryGrpc;
import service.ServerListRes;
import service.ServicesListRes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Despachador gRPC con Descubrimiento Dinamico (C2), Balanceo Round-Robin (C3)
 * y Tolerancia a Fallos con Timeout + Reintento Automatico en Replicas (C4),
 * ademas de resiliencia ante un Registry caido (C1).
 */
public class RoundRobinDispatcher implements AutoCloseable {

    @FunctionalInterface
    public interface RpcCall<T> {
        T invoke(ManagedChannel channel, long timeoutMs);
    }

    public static class ExecutionResult<T> {
        private final T response;
        private final String servedBy;
        private final int attempts;
        private final boolean failedOver;
        private final List<String> failedNodes;

        public ExecutionResult(T response, String servedBy, int attempts,
                               boolean failedOver, List<String> failedNodes) {
            this.response = response;
            this.servedBy = servedBy;
            this.attempts = attempts;
            this.failedOver = failedOver;
            this.failedNodes = failedNodes;
        }

        public T getResponse() { return response; }
        public String getServedBy() { return servedBy; }
        public int getAttempts() { return attempts; }
        public boolean isFailedOver() { return failedOver; }
        public List<String> getFailedNodes() { return failedNodes; }
    }

    public static class DispatchException extends RuntimeException {
        public DispatchException(String message) { super(message); }
        public DispatchException(String message, Throwable cause) { super(message, cause); }
    }

    private final boolean regOn;
    private final String registryHost;
    private final int registryPort;
    private final String directHost;
    private final int directPort;
    private final long rpcTimeoutMs;

    private final AtomicInteger rrCounter = new AtomicInteger(0);
    private final ConcurrentHashMap<String, ManagedChannel> channelPool = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, List<Connection>> lastKnownCache = new ConcurrentHashMap<>();

    public RoundRobinDispatcher(boolean regOn,
                                String registryHost, int registryPort,
                                String directHost, int directPort,
                                long rpcTimeoutMs) {
        this.regOn = regOn;
        this.registryHost = registryHost;
        this.registryPort = registryPort;
        this.directHost = directHost;
        this.directPort = directPort;
        this.rpcTimeoutMs = Math.max(300L, rpcTimeoutMs);
    }

    public boolean isRegOn() { return regOn; }
    public long getRpcTimeoutMs() { return rpcTimeoutMs; }

    /**
     * Ejecuta una llamada gRPC aplicando:
     * 1) Descubrimiento dinamico en el Registry antes de cada solicitud (C2).
     * 2) Seleccion secuencial Round-Robin determinista (C3).
     * 3) Timeout explicito y reintento automatico en replicas alternativas si un nodo falla (C4).
     */
    public <T> ExecutionResult<T> execute(String serviceMethod, RpcCall<T> call) {
        List<Connection> candidates = resolveTargets(serviceMethod);
        if (candidates.isEmpty()) {
            throw new DispatchException("No hay nodos TaskServer disponibles para " + serviceMethod + ".");
        }

        int total = candidates.size();
        int seq = rrCounter.getAndIncrement();
        int startIdx = Math.floorMod(seq, total);

        List<String> failedNodes = new ArrayList<>();
        StatusRuntimeException lastErr = null;

        for (int offset = 0; offset < total; offset++) {
            int idx = (startIdx + offset) % total;
            Connection target = candidates.get(idx);
            String label = formatNode(target);

            if (offset == 0) {
                System.out.println("[Round-Robin #" + (seq + 1) + "] Seleccionado -> " + label
                        + " (indice " + (idx + 1) + "/" + total + ") para " + serviceMethod);
            } else {
                System.out.println("[Failover intento " + (offset + 1) + "/" + total
                        + "] Reintentando en replica alternativa -> " + label);
            }

            ManagedChannel ch = getOrCreateChannel(target.getUri(), target.getPort());
            try {
                T res = call.invoke(ch, rpcTimeoutMs);
                if (offset > 0) {
                    System.out.println("[FAILOVER EXITOSO] Solicitud completada por " + label
                            + " tras fallo de " + failedNodes);
                }
                return new ExecutionResult<>(res, label, offset + 1, offset > 0, failedNodes);
            } catch (StatusRuntimeException e) {
                lastErr = e;
                Status.Code code = e.getStatus().getCode();
                String desc = e.getStatus().getDescription();
                String detail = code.name() + (desc != null && !desc.isEmpty() ? ": " + desc : "");
                failedNodes.add(label + " (" + code.name() + ")");
                System.err.println("[FALLO DETECTADO] Nodo " + label + " fallo con " + detail
                        + (offset + 1 < total
                        ? ". Redirigiendo automaticamente a otra replica..."
                        : ". No quedan mas replicas disponibles."));
                if (code == Status.Code.UNAVAILABLE) {
                    evictChannel(target.getUri(), target.getPort());
                }
            }
        }

        String summary = "Todos los nodos fallaron para " + serviceMethod + ": " + failedNodes;
        throw new DispatchException(summary, lastErr);
    }

    /** Consulta el Registry antes de cada solicitud (C2) o usa fallback robusto si el Registry cae (C1). */
    private List<Connection> resolveTargets(String serviceMethod) {
        if (!regOn) {
            return Collections.singletonList(directConnection());
        }

        List<Connection> discovered = queryRegistryServers(serviceMethod);
        if (discovered != null && !discovered.isEmpty()) {
            List<Connection> sorted = sortDeterministically(discovered);
            lastKnownCache.put(serviceMethod, sorted);
            System.out.println("[Discovery] Registry reporto " + sorted.size()
                    + " nodo(s) activos para " + serviceMethod + ": " + formatNodeList(sorted));
            return sorted;
        }

        if (discovered != null) {
            // El Registry respondio correctamente pero no hay nodos registrados para este metodo
            System.err.println("[Discovery] Registry activo pero sin nodos registrados para " + serviceMethod + ".");
            return Collections.emptyList();
        }

        // El Registry no respondio (caido / inaccesible): aplicamos resiliencia (C1)
        List<Connection> cached = lastKnownCache.get(serviceMethod);
        if (cached != null && !cached.isEmpty()) {
            System.err.println("[Resiliencia C1] Registry no disponible en "
                    + registryHost + ":" + registryPort
                    + ". Usando cache local de replicas: " + formatNodeList(cached));
            return cached;
        }

        System.err.println("[Resiliencia C1] Registry no disponible en "
                + registryHost + ":" + registryPort
                + " y sin cache previa. Usando nodo de respaldo directo "
                + directHost + ":" + directPort + ".");
        return Collections.singletonList(directConnection());
    }

    /**
     * Consulta Registry.findServers con reintento automatico (hasta 3 intentos) para absorber
     * de forma transparente el ConcurrentModificationException que Registry.jar dispara al purgar
     * un nodo recien caido durante checkAlive().
     * Retorna null si el Registry esta inalcanzable; lista (posiblemente vacia) si respondio.
     */
    private List<Connection> queryRegistryServers(String serviceMethod) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            ManagedChannel regChannel = ManagedChannelBuilder.forAddress(registryHost, registryPort)
                    .usePlaintext()
                    .build();
            try {
                RegistryGrpc.RegistryBlockingStub stub = RegistryGrpc.newBlockingStub(regChannel)
                        .withDeadlineAfter(2000, TimeUnit.MILLISECONDS);
                ServerListRes res = stub.findServers(FindServersReq.newBuilder()
                        .setServiceName(serviceMethod)
                        .build());
                if (!res.getIsSuccess()) {
                    return Collections.emptyList();
                }
                return deduplicate(res.getConnectionsList());
            } catch (StatusRuntimeException e) {
                Status.Code code = e.getStatus().getCode();
                if (code == Status.Code.UNKNOWN && attempt < 3) {
                    // Registry.jar purgo un nodo caido en checkAlive(); en el siguiente intento ya estara limpio
                    sleepQuietly(150);
                    continue;
                }
                if (attempt < 3 && (code == Status.Code.DEADLINE_EXCEEDED || code == Status.Code.UNAVAILABLE)) {
                    sleepQuietly(200);
                    continue;
                }
                return null;
            } catch (Exception e) {
                return null;
            } finally {
                shutdownChannel(regChannel);
            }
        }
        return null;
    }

    /** Lista todos los servicios descubiertos en el Registry (con resiliencia ante fallos). */
    public List<String> listSupportedServices() {
        if (!regOn) {
            return Collections.emptyList();
        }
        for (int attempt = 1; attempt <= 3; attempt++) {
            ManagedChannel regChannel = ManagedChannelBuilder.forAddress(registryHost, registryPort)
                    .usePlaintext()
                    .build();
            try {
                RegistryGrpc.RegistryBlockingStub stub = RegistryGrpc.newBlockingStub(regChannel)
                        .withDeadlineAfter(2000, TimeUnit.MILLISECONDS);
                ServicesListRes res = stub.getServices(GetServicesReq.newBuilder().build());
                if (!res.getIsSuccess()) {
                    return Collections.emptyList();
                }
                List<String> list = new ArrayList<>(res.getServicesList());
                Collections.sort(list);
                return list;
            } catch (StatusRuntimeException e) {
                if (e.getStatus().getCode() == Status.Code.UNKNOWN && attempt < 3) {
                    sleepQuietly(150);
                    continue;
                }
                return null;
            } catch (Exception e) {
                return null;
            } finally {
                shutdownChannel(regChannel);
            }
        }
        return null;
    }

    /** Lista los nodos TaskServer activos actualmente en el Registry. */
    public List<Connection> listActiveNodes(String serviceMethod) {
        if (!regOn) {
            return Collections.singletonList(directConnection());
        }
        List<Connection> list = queryRegistryServers(serviceMethod);
        return list == null ? null : sortDeterministically(list);
    }

    private Connection directConnection() {
        return Connection.newBuilder()
                .setProtocol("Grpc")
                .setUri(directHost)
                .setPort(directPort)
                .setDiscoveryPort(directPort)
                .setName("direct")
                .build();
    }

    private static List<Connection> deduplicate(List<Connection> input) {
        Map<String, Connection> byAddr = new LinkedHashMap<>();
        for (Connection c : input) {
            String key = c.getUri() + ":" + c.getPort();
            byAddr.putIfAbsent(key, c);
        }
        return new ArrayList<>(byAddr.values());
    }

    private static List<Connection> sortDeterministically(List<Connection> input) {
        List<Connection> copy = new ArrayList<>(input);
        copy.sort(Comparator.comparing(Connection::getUri)
                .thenComparingInt(Connection::getPort)
                .thenComparing(Connection::getName));
        return copy;
    }

    public static String formatNode(Connection c) {
        String name = (c.getName() == null || c.getName().isEmpty()) ? "node" : c.getName();
        return name + "(" + c.getUri() + ":" + c.getPort() + ")";
    }

    private static String formatNodeList(List<Connection> list) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(formatNode(list.get(i)));
        }
        return sb.append("]").toString();
    }

    private ManagedChannel getOrCreateChannel(String host, int port) {
        String key = host + ":" + port;
        return channelPool.compute(key, (k, existing) -> {
            if (existing != null && !existing.isShutdown() && !existing.isTerminated()) {
                return existing;
            }
            return ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
        });
    }

    private void evictChannel(String host, int port) {
        ManagedChannel ch = channelPool.remove(host + ":" + port);
        if (ch != null) {
            shutdownChannel(ch);
        }
    }

    private static void shutdownChannel(ManagedChannel ch) {
        try {
            ch.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        for (ManagedChannel ch : channelPool.values()) {
            shutdownChannel(ch);
        }
        channelPool.clear();
    }
}
