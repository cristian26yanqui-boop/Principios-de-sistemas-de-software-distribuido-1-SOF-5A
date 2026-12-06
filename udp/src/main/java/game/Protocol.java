package game;

import org.json.JSONObject;

/**
 * Protocolo JSON sobre UDP (version reducida):
 * 1 datagrama JSON de peticion -> 1 datagrama JSON de respuesta.
 * Estructura: {"type": "...", "version": 1, "requestId": "...", "payload": { ... }}
 */
public final class Protocol {
    private Protocol() {}

    public static final int DEFAULT_PORT = 8080;
    public static final int VERSION = 1;
    public static final int MAX_REQUEST = 1024;        // tamano maximo de la peticion
    public static final int MAX_DATAGRAM = 65000;      // tope seguro de la respuesta (limite UDP 65507)
    public static final int MAX_NAME = 20;
    public static final int AVATARS = 5;

    public static final String HELLO = "hello";        // cliente -> servidor
    public static final String IMAGE = "image";        // servidor -> cliente
    public static final String ERROR = "error";

    public static JSONObject message(String type, String requestId, JSONObject payload) {
        JSONObject m = new JSONObject()
                .put("type", type)
                .put("version", VERSION);
        if (requestId != null && !requestId.isEmpty()) {
            m.put("requestId", requestId);
        }
        m.put("payload", payload != null ? payload : new JSONObject());
        return m;
    }

    public static JSONObject error(String requestId, String code, String message) {
        return message(ERROR, requestId, new JSONObject()
                .put("code", code)
                .put("message", message));
    }

    public static JSONObject payloadOf(JSONObject m) {
        JSONObject p = m.optJSONObject("payload");
        return p != null ? p : m;
    }

    public static boolean validName(String n) {
        return n != null && n.length() >= 1 && n.length() <= MAX_NAME
                && n.matches("[\\p{L}\\p{N} _.-]+");
    }
}
