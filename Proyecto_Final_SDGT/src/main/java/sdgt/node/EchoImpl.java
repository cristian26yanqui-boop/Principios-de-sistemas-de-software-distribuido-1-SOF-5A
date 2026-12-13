package sdgt.node;

import io.grpc.stub.StreamObserver;
import service.ClientRequest;
import service.EchoGrpc;
import service.ServerResponse;

/** Servicio base Echo (echomessage.proto). */
public class EchoImpl extends EchoGrpc.EchoImplBase {
    private final Node node;

    public EchoImpl(Node node) {
        this.node = node;
    }

    @Override
    public void parrot(ClientRequest req, StreamObserver<ServerResponse> responseObserver) {
        node.maybeSimulateDelay("Echo/parrot");
        String msg = req.getMessage();
        System.out.println("[" + node.getNodeLabel() + "] Echo/parrot -> \"" + msg + "\"");
        ServerResponse response = ServerResponse.newBuilder()
                .setMessage(msg == null ? "" : msg)
                .build();
        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }
}
