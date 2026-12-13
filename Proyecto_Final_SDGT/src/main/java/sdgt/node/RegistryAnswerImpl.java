package sdgt.node;

import io.grpc.stub.StreamObserver;
import service.GetServicesReq;
import service.RegistryGrpc;
import service.ServicesListRes;

import java.util.List;

/**
 * Responde a las consultas GetServices del Registry central (usado tanto al registrar
 * el nodo como durante el chequeo de salud checkAlive del Registry).
 */
public class RegistryAnswerImpl extends RegistryGrpc.RegistryImplBase {
    private final List<String> services;

    public RegistryAnswerImpl(List<String> services) {
        this.services = services;
    }

    @Override
    public void getServices(GetServicesReq req, StreamObserver<ServicesListRes> responseObserver) {
        ServicesListRes response = ServicesListRes.newBuilder()
                .setIsSuccess(true)
                .addAllServices(services)
                .build();
        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }
}
