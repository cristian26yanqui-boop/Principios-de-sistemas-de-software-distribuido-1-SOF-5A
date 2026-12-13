package sdgt.node;

import com.google.protobuf.Empty;
import io.grpc.stub.StreamObserver;
import service.Time;
import service.TimerGrpc;
import service.TimerList;
import service.TimerRequest;
import service.TimerResponse;

import java.util.LinkedHashMap;
import java.util.Map;

/** Servicio Timer (timer.proto): temporizadores concurrentes con nombre en el servidor. */
public class TimerImpl extends TimerGrpc.TimerImplBase {
    private final Node node;
    private final Map<String, Long> timers = new LinkedHashMap<>();

    public TimerImpl(Node node) {
        this.node = node;
    }

    @Override
    public synchronized void start(TimerRequest req, StreamObserver<TimerResponse> responseObserver) {
        node.maybeSimulateDelay("Timer/start");
        String name = clean(req.getName());
        System.out.println("[" + node.getNodeLabel() + "] Timer/start -> " + name);
        TimerResponse.Builder res = TimerResponse.newBuilder();
        if (name.isEmpty()) {
            res.setIsSuccess(false).setError("El nombre del temporizador no puede estar vacio.");
        } else if (timers.containsKey(name)) {
            res.setIsSuccess(false).setError("Ya existe un temporizador activo con el nombre '" + name + "'.");
        } else {
            timers.put(name, System.nanoTime());
            res.setIsSuccess(true).setTimer(Time.newBuilder().setName(name).setSecondsPassed(0.0).build());
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }

    @Override
    public synchronized void check(TimerRequest req, StreamObserver<TimerResponse> responseObserver) {
        node.maybeSimulateDelay("Timer/check");
        String name = clean(req.getName());
        System.out.println("[" + node.getNodeLabel() + "] Timer/check -> " + name);
        TimerResponse.Builder res = TimerResponse.newBuilder();
        Long started = timers.get(name);
        if (started == null) {
            res.setIsSuccess(false).setError("No existe un temporizador llamado '" + name + "'.");
        } else {
            double sec = elapsedSec(started);
            res.setIsSuccess(true).setTimer(Time.newBuilder().setName(name).setSecondsPassed(sec).build());
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }

    @Override
    public synchronized void close(TimerRequest req, StreamObserver<TimerResponse> responseObserver) {
        node.maybeSimulateDelay("Timer/close");
        String name = clean(req.getName());
        System.out.println("[" + node.getNodeLabel() + "] Timer/close -> " + name);
        TimerResponse.Builder res = TimerResponse.newBuilder();
        Long started = timers.remove(name);
        if (started == null) {
            res.setIsSuccess(false).setError("No existe un temporizador llamado '" + name + "'.");
        } else {
            double sec = elapsedSec(started);
            res.setIsSuccess(true).setTimer(Time.newBuilder().setName(name).setSecondsPassed(sec).build());
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }

    @Override
    public synchronized void list(Empty req, StreamObserver<TimerList> responseObserver) {
        node.maybeSimulateDelay("Timer/list");
        System.out.println("[" + node.getNodeLabel() + "] Timer/list");
        TimerList.Builder res = TimerList.newBuilder();
        for (Map.Entry<String, Long> e : timers.entrySet()) {
            res.addTimers(Time.newBuilder()
                    .setName(e.getKey())
                    .setSecondsPassed(elapsedSec(e.getValue()))
                    .build());
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }

    private static double elapsedSec(long startNano) {
        return Math.round(((System.nanoTime() - startNano) / 1_000_000_000.0) * 100.0) / 100.0;
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }
}
