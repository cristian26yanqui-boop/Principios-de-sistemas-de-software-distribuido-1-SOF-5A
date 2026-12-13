package sdgt.node;

import io.grpc.stub.StreamObserver;
import service.JokeGrpc;
import service.JokeReq;
import service.JokeRes;
import service.JokeSetReq;
import service.JokeSetRes;

import java.util.ArrayList;
import java.util.List;

/** Servicio base Joke (joke.proto) mejorado: seguro ante hilos y sin agotar la lista. */
public class JokeImpl extends JokeGrpc.JokeImplBase {
    private final Node node;
    private final List<String> jokes = new ArrayList<>();
    private int cursor = 0;

    public JokeImpl(Node node) {
        this.node = node;
        jokes.add("How do you get a squirrel to like you? Act like a nut.");
        jokes.add("I don't trust stairs. They're always up to something.");
        jokes.add("What do you call someone with no body and no nose? Nobody knows.");
        jokes.add("Did you hear the rumor about butter? Well, I'm not going to spread it!");
        jokes.add("Why do programmers prefer dark mode? Because light attracts bugs.");
    }

    @Override
    public synchronized void getJoke(JokeReq req, StreamObserver<JokeRes> responseObserver) {
        node.maybeSimulateDelay("Joke/getJoke");
        int requested = Math.max(1, Math.min(req.getNumber(), 20));
        System.out.println("[" + node.getNodeLabel() + "] Joke/getJoke -> count=" + requested);
        JokeRes.Builder builder = JokeRes.newBuilder();
        if (jokes.isEmpty()) {
            builder.addJoke("No hay chistes disponibles.");
        } else {
            int count = Math.min(requested, jokes.size());
            for (int i = 0; i < count; i++) {
                builder.addJoke(jokes.get(cursor % jokes.size()));
                cursor = (cursor + 1) % jokes.size();
            }
        }
        responseObserver.onNext(builder.build());
        responseObserver.onCompleted();
    }

    @Override
    public synchronized void setJoke(JokeSetReq req, StreamObserver<JokeSetRes> responseObserver) {
        node.maybeSimulateDelay("Joke/setJoke");
        String text = req.getJoke() == null ? "" : req.getJoke().trim();
        System.out.println("[" + node.getNodeLabel() + "] Joke/setJoke -> \"" + text + "\"");
        JokeSetRes.Builder res = JokeSetRes.newBuilder();
        if (text.isEmpty()) {
            res.setOk(false).setMessage("El chiste no puede estar vacio.");
        } else {
            jokes.add(text);
            res.setOk(true).setMessage("Chiste guardado en " + node.getNodeLabel() + " (total: " + jokes.size() + ").");
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }
}
