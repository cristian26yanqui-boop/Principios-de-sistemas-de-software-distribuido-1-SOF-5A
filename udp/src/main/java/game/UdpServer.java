package game;

import org.json.JSONException;
import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.nio.charset.StandardCharsets;

/**
 * Servidor UDP reducido: el cliente envia su nombre en JSON y el servidor responde
 * con una imagen (avatar PNG en Base64) asociada al nombre. Sin estado entre peticiones.
 */
public class UdpServer {
    public static void main(String[] args) throws Exception {
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido '" + args[0] + "', uso el " + port);
            }
        }
        for (int i = 0; i < Protocol.AVATARS; i++) {
            if (!ImageStore.exists("avatar_" + i + ".png")) {
                throw new IllegalStateException("Falta imagen: avatar_" + i + ".png");
            }
        }

        try (DatagramSocket socket = new DatagramSocket(port)) {
            System.out.println("Servidor UDP escuchando en el puerto " + port
                    + " (imágenes: " + ImageStore.dir().getCanonicalPath() + ")");
            while (true) {
                byte[] buf = new byte[Protocol.MAX_REQUEST];
                DatagramPacket req = new DatagramPacket(buf, buf.length);
                socket.receive(req);
                JSONObject reply;
                try {
                    reply = handle(req);
                } catch (Exception e) {      // nunca se cae por una peticion invalida
                    reply = Protocol.error("", "INTERNAL", "Error interno del servidor");
                    System.err.println("Error atendiendo " + req.getSocketAddress() + ": " + e);
                }
                byte[] data = reply.toString().getBytes(StandardCharsets.UTF_8);
                if (data.length > Protocol.MAX_DATAGRAM) {
                    data = Protocol.error("", "TOO_LARGE", "La respuesta excede el tamaño máximo de datagrama")
                            .toString().getBytes(StandardCharsets.UTF_8);
                }
                socket.send(new DatagramPacket(data, data.length, req.getSocketAddress()));
                System.out.println("-> " + req.getSocketAddress() + " " + reply.optString("type")
                        + " (" + data.length + " bytes)");
            }
        }
    }

    static JSONObject handle(DatagramPacket req) throws Exception {
        if (req.getLength() >= Protocol.MAX_REQUEST) {
            return Protocol.error("", "REQUEST_TOO_LARGE", "Máximo " + (Protocol.MAX_REQUEST - 1) + " bytes");
        }
        String text = new String(req.getData(), 0, req.getLength(), StandardCharsets.UTF_8);
        JSONObject m;
        try {
            m = new JSONObject(text);
        } catch (JSONException e) {
            return Protocol.error("", "BAD_FORMAT", "La petición no es JSON válido");
        }
        String reqId = m.optString("requestId", "");
        if (!(m.opt("type") instanceof String)) {
            return Protocol.error(reqId, "MISSING_TYPE", "Falta el campo 'type'");
        }
        if (!Protocol.HELLO.equals(m.getString("type"))) {
            return Protocol.error(reqId, "UNKNOWN_COMMAND",
                    "Solo se admite {\"type\":\"hello\",\"payload\":{\"name\":\"...\"}}");
        }
        JSONObject payload = Protocol.payloadOf(m);
        String name = payload.optString("name", "").trim();
        if (!Protocol.validName(name)) {
            return Protocol.error(reqId, "INVALID_NAME", "Nombre de 1 a " + Protocol.MAX_NAME
                    + " caracteres (letras, números, espacio, _ . -)");
        }
        int idx = Math.floorMod(name.toLowerCase().hashCode(), Protocol.AVATARS);
        String file = "avatar_" + idx + ".png";
        return Protocol.message(Protocol.IMAGE, reqId, new JSONObject()
                .put("name", name)
                .put("message", "¡Hola " + name + "!")
                .put("imageName", file)
                .put("image", ImageStore.base64(file)));
    }
}
