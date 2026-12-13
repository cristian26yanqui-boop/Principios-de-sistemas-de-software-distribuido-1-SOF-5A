package sdgt.node;

import com.google.protobuf.Empty;
import io.grpc.stub.StreamObserver;
import org.json.JSONArray;
import org.json.JSONObject;
import service.Hometown;
import service.HometownsGrpc;
import service.HometownsReadResponse;
import service.HometownsSearchRequest;
import service.HometownsWriteRequest;
import service.HometownsWriteResponse;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Servicio Hometowns (hometowns.proto) con persistencia en archivo JSON. */
public class HometownsImpl extends HometownsGrpc.HometownsImplBase {
    private final Node node;
    private final File storeFile;
    private final List<Hometown> entries = new ArrayList<>();

    public HometownsImpl(Node node) {
        this.node = node;
        File dir = new File("data");
        dir.mkdirs();
        this.storeFile = new File(dir, "hometowns_" + node.getSafeId() + ".json");
        load();
    }

    @Override
    public synchronized void read(Empty req, StreamObserver<HometownsReadResponse> responseObserver) {
        node.maybeSimulateDelay("Hometowns/read");
        System.out.println("[" + node.getNodeLabel() + "] Hometowns/read -> " + entries.size() + " registros");
        HometownsReadResponse res = HometownsReadResponse.newBuilder()
                .setIsSuccess(true)
                .addAllHometowns(entries)
                .build();
        responseObserver.onNext(res);
        responseObserver.onCompleted();
    }

    @Override
    public synchronized void search(HometownsSearchRequest req, StreamObserver<HometownsReadResponse> responseObserver) {
        node.maybeSimulateDelay("Hometowns/search");
        String city = req.getCity() == null ? "" : req.getCity().trim();
        System.out.println("[" + node.getNodeLabel() + "] Hometowns/search -> city=" + city);
        HometownsReadResponse.Builder res = HometownsReadResponse.newBuilder();
        if (city.isEmpty()) {
            res.setIsSuccess(false).setError("Debe ingresar una ciudad para buscar.");
        } else {
            List<Hometown> found = new ArrayList<>();
            for (Hometown h : entries) {
                if (h.getCity().equalsIgnoreCase(city)) {
                    found.add(h);
                }
            }
            res.setIsSuccess(true).addAllHometowns(found);
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }

    @Override
    public synchronized void write(HometownsWriteRequest req, StreamObserver<HometownsWriteResponse> responseObserver) {
        node.maybeSimulateDelay("Hometowns/write");
        Hometown h = req.getHometown();
        String name = h.getName().trim();
        String city = h.getCity().trim();
        String region = h.getRegion().trim();
        System.out.println("[" + node.getNodeLabel() + "] Hometowns/write -> " + name + " (" + city + ", " + region + ")");

        HometownsWriteResponse.Builder res = HometownsWriteResponse.newBuilder();
        if (name.isEmpty() || city.isEmpty() || region.isEmpty()) {
            res.setIsSuccess(false).setError("Nombre, ciudad y region son obligatorios.");
        } else {
            Hometown clean = Hometown.newBuilder().setName(name).setCity(city).setRegion(region).build();
            entries.add(clean);
            save();
            res.setIsSuccess(true);
        }
        responseObserver.onNext(res.build());
        responseObserver.onCompleted();
    }

    private void load() {
        if (!storeFile.exists()) {
            entries.add(Hometown.newBuilder().setName("Cristian Yanqui").setCity("Quito").setRegion("Pichincha").build());
            entries.add(Hometown.newBuilder().setName("Ana Torres").setCity("Guayaquil").setRegion("Guayas").build());
            save();
            return;
        }
        try {
            String raw = Files.readString(storeFile.toPath(), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                entries.add(Hometown.newBuilder()
                        .setName(o.optString("name", ""))
                        .setCity(o.optString("city", ""))
                        .setRegion(o.optString("region", ""))
                        .build());
            }
        } catch (Exception e) {
            System.err.println("[" + node.getNodeLabel() + "] No se pudo leer " + storeFile.getName() + ": " + e.getMessage());
        }
    }

    private void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Hometown h : entries) {
                arr.put(new JSONObject()
                        .put("name", h.getName())
                        .put("city", h.getCity())
                        .put("region", h.getRegion()));
            }
            File tmp = new File(storeFile.getParentFile(), storeFile.getName() + ".tmp");
            Files.writeString(tmp.toPath(), arr.toString(2), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), storeFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[" + node.getNodeLabel() + "] Error guardando " + storeFile.getName() + ": " + e.getMessage());
        }
    }
}
