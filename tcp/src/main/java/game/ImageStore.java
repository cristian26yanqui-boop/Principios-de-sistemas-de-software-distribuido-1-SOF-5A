package game;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Carga imagenes desde la carpeta img/ y las entrega codificadas en Base64. */
public final class ImageStore {
    private ImageStore() {}

    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();
    private static File dir;

    public static synchronized File dir() {
        if (dir == null) {
            List<File> candidates = new ArrayList<>();
            String prop = System.getProperty("img.dir");
            if (prop != null) candidates.add(new File(prop));
            candidates.add(new File("../img"));
            candidates.add(new File("img"));
            for (File f : candidates) {
                if (f.isDirectory()) { dir = f; break; }
            }
            if (dir == null) {
                throw new IllegalStateException("No se encontro la carpeta img/ (probe ../img e img). "
                        + "Use -Dimg.dir=<ruta>.");
            }
        }
        return dir;
    }

    public static String base64(String fileName) throws IOException {
        String v = CACHE.get(fileName);
        if (v == null) {
            byte[] b = Files.readAllBytes(new File(dir(), fileName).toPath());
            v = Base64.getEncoder().encodeToString(b);
            CACHE.put(fileName, v);
        }
        return v;
    }

    public static boolean exists(String fileName) {
        return new File(dir(), fileName).isFile();
    }
}
