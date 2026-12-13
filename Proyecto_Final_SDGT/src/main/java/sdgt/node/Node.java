package sdgt.node;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerMethodDefinition;
import io.grpc.ServerServiceDefinition;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Nodo TaskServer gRPC del Sistema Distribuido de Gestion de Tareas (SDGT).
 * Expone TaskManager (servicio propio SDGT) mas Echo, Joke, Timer, Hometowns y RockPaperScissors,
 * y se registra automaticamente en el Registry central cuando regOn=true.
 */
public class Node {
    private final String serviceHost;
    private final int servicePort;
    private final String nodeName;
    private final long simulateDelayMs;
    private Server server;
    private RegisterAgent registerAgent;
    private TaskManagerImpl taskManager;

    public Node(String serviceHost, int servicePort, String nodeName, long simulateDelayMs) {
        this.serviceHost = serviceHost;
        this.servicePort = servicePort;
        this.nodeName = nodeName;
        this.simulateDelayMs = Math.max(0L, simulateDelayMs);
    }

    public String getNodeLabel() {
        return nodeName + "@" + serviceHost + ":" + servicePort;
    }

    public String getSafeId() {
        return (nodeName + "_" + servicePort).replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    public RegisterAgent getRegisterAgent() {
        return registerAgent;
    }

    /** Retardo opcional para probar la deteccion de timeout (DEADLINE_EXCEEDED) en el Cliente. */
    public void maybeSimulateDelay(String method) {
        if (simulateDelayMs > 0) {
            System.out.println("[" + getNodeLabel() + "] Simulando latencia de "
                    + simulateDelayMs + " ms en " + method + "...");
            try {
                Thread.sleep(simulateDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public void start(String registryHost, int registryPort, boolean regOn) throws IOException {
        List<String> services = new ArrayList<>();
        this.taskManager = new TaskManagerImpl(this);

        this.server = ServerBuilder.forPort(servicePort)
                .addService(taskManager)
                .addService(new EchoImpl(this))
                .addService(new JokeImpl(this))
                .addService(new TimerImpl(this))
                .addService(new HometownsImpl(this))
                .addService(new RockPaperScissorsImpl(this))
                .addService(new RegistryAnswerImpl(services))
                .build()
                .start();

        for (ServerServiceDefinition svc : server.getServices()) {
            for (ServerMethodDefinition<?, ?> method : svc.getMethods()) {
                services.add(method.getMethodDescriptor().getFullMethodName());
            }
        }

        System.out.println("============================================================");
        System.out.println("  SDGT TaskServer iniciado: " + getNodeLabel());
        System.out.println("  Servicios expuestos (" + services.size() + " metodos gRPC):");
        for (String s : services) {
            System.out.println("    - " + s);
        }
        if (simulateDelayMs > 0) {
            System.out.println("  [MODO PRUEBA] Latencia simulada activa: " + simulateDelayMs + " ms");
        }
        System.out.println("============================================================");

        if (regOn) {
            this.registerAgent = new RegisterAgent(
                    registryHost, registryPort, serviceHost, servicePort, nodeName,
                    () -> taskManager.syncFromPeer());
            this.registerAgent.start();
        } else {
            System.out.println("[" + getNodeLabel() + "] Modo local sin Registry (-PregOn=false).");
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.err.println("\n[" + getNodeLabel() + "] Apagando servidor gRPC...");
            stop();
            System.err.println("[" + getNodeLabel() + "] Servidor detenido correctamente.");
        }));
    }

    public void stop() {
        if (registerAgent != null) {
            registerAgent.shutdown();
        }
        if (server != null) {
            try {
                server.shutdown().awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                server.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    public void blockUntilShutdown() throws InterruptedException {
        if (server != null) {
            server.awaitTermination();
        }
    }

    public static void main(String[] args) {
        if (args.length < 6) {
            System.err.println("Uso: <regHost> <regPort> <serviceHost> <servicePort> <nodeName> <regOn> [simulateDelayMs]");
            System.exit(1);
        }
        String regHost = args[0];
        String svcHost = args[2];
        String name = args[4];
        boolean regOn = "true".equalsIgnoreCase(args[5]) || "1".equals(args[5]);
        int regPort;
        int svcPort;
        long delayMs = 0L;
        try {
            regPort = Integer.parseInt(args[1]);
            svcPort = Integer.parseInt(args[3]);
            if (args.length >= 7) {
                delayMs = Long.parseLong(args[6]);
            }
        } catch (NumberFormatException e) {
            System.err.println("Error: puertos y simulateDelayMs deben ser enteros validos.");
            System.exit(2);
            return;
        }

        Node node = new Node(svcHost, svcPort, name, delayMs);
        try {
            node.start(regHost, regPort, regOn);
            node.blockUntilShutdown();
        } catch (IOException e) {
            System.err.println("[" + node.getNodeLabel() + "] No se pudo iniciar el servidor en puerto "
                    + svcPort + ": " + e.getMessage());
            System.exit(3);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
