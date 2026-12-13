package sdgt.node;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import service.Connection;
import service.FindServersReq;
import service.RegisterReq;
import service.RegistryGrpc;
import service.ServerListRes;
import service.ServicesListRes;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Agente de registro automatico del TaskServer en el Registry central.
 * Es resiliente ante un Registry caido o iniciado mas tarde: reintenta en segundo plano
 * sin interrumpir la ejecucion del servidor gRPC.
 */
public class RegisterAgent extends Thread {
    private final String registryHost;
    private final int registryPort;
    private final String serviceHost;
    private final int servicePort;
    private final String nodeName;
    private final Runnable onFirstRegistered;
    private volatile boolean running = true;
    private volatile boolean registered = false;

    public RegisterAgent(String registryHost, int registryPort,
                         String serviceHost, int servicePort,
                         String nodeName, Runnable onFirstRegistered) {
        super("register-agent-" + nodeName);
        setDaemon(true);
        this.registryHost = registryHost;
        this.registryPort = registryPort;
        this.serviceHost = serviceHost;
        this.servicePort = servicePort;
        this.nodeName = nodeName;
        this.onFirstRegistered = onFirstRegistered;
    }

    public void shutdown() {
        running = false;
        interrupt();
    }

    @Override
    public void run() {
        try {
            Thread.sleep(700); // dar tiempo a que el servidor gRPC local quede escuchando
        } catch (InterruptedException e) {
            return;
        }
        boolean syncedOnce = false;
        boolean warnedOffline = false;

        while (running) {
            if (!registered) {
                if (tryRegister()) {
                    registered = true;
                    warnedOffline = false;
                    if (!syncedOnce && onFirstRegistered != null) {
                        syncedOnce = true;
                        onFirstRegistered.run();
                    }
                } else if (!warnedOffline) {
                    warnedOffline = true;
                    System.err.println("[" + nodeName + "] Registry no disponible en "
                            + registryHost + ":" + registryPort
                            + ". El nodo sigue operativo y reintentara registrarse cada 5 s.");
                }
            }
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private boolean tryRegister() {
        ManagedChannel channel = ManagedChannelBuilder.forAddress(registryHost, registryPort)
                .usePlaintext()
                .build();
        try {
            RegistryGrpc.RegistryBlockingStub stub = RegistryGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(2500, TimeUnit.MILLISECONDS);
            Connection conn = Connection.newBuilder()
                    .setProtocol("Grpc")
                    .setUri(serviceHost)
                    .setPort(servicePort)
                    .setDiscoveryPort(servicePort)
                    .setName(nodeName)
                    .build();
            ServicesListRes res = stub.register(RegisterReq.newBuilder().setConnection(conn).build());
            if (res.getIsSuccess()) {
                System.out.println("[" + nodeName + "] Registrado exitosamente en Registry ("
                        + registryHost + ":" + registryPort + ") con " + res.getServicesCount() + " metodos.");
                return true;
            }
            System.err.println("[" + nodeName + "] Registry rechazo el registro: " + res.getError());
            return false;
        } catch (Exception e) {
            return false;
        } finally {
            shutdownChannel(channel);
        }
    }

    /**
     * Consulta al Registry los demas nodos TaskServer activos (excluyendose a si mismo)
     * para replicar el estado de tareas o sincronizar al arrancar.
     */
    public List<Connection> findPeerNodes(String serviceMethod) {
        List<Connection> peers = new ArrayList<>();
        for (int attempt = 1; attempt <= 2; attempt++) {
            ManagedChannel channel = ManagedChannelBuilder.forAddress(registryHost, registryPort)
                    .usePlaintext()
                    .build();
            try {
                RegistryGrpc.RegistryBlockingStub stub = RegistryGrpc.newBlockingStub(channel)
                        .withDeadlineAfter(1800, TimeUnit.MILLISECONDS);
                ServerListRes res = stub.findServers(FindServersReq.newBuilder()
                        .setServiceName(serviceMethod)
                        .build());
                if (res.getIsSuccess()) {
                    for (Connection c : res.getConnectionsList()) {
                        if (!(c.getUri().equalsIgnoreCase(serviceHost) && c.getPort() == servicePort)) {
                            peers.add(c);
                        }
                    }
                }
                return peers;
            } catch (Exception e) {
                // Reintento 1 vez por si Registry.jar disparo ConcurrentModificationException al purgar un nodo caido
                if (attempt == 2) {
                    return peers;
                }
            } finally {
                shutdownChannel(channel);
            }
        }
        return peers;
    }

    private static void shutdownChannel(ManagedChannel ch) {
        try {
            ch.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
