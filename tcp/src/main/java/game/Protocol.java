package game;

import org.json.JSONObject;

/**
 * Constantes y utilidades del protocolo JSON sobre TCP.
 * Enmarcado (framing): un objeto JSON compacto en una sola linea UTF-8 terminada en '\n'.
 * Estructura estandar: {"type": "...", "version": 1, "requestId": "...", "payload": { ... }}
 */
public final class Protocol {
    private Protocol() {}

    public static final int DEFAULT_PORT = 8080;
    public static final int VERSION = 1;
    public static final int MAX_LINE = 8192;          // limite de bytes/caracteres por mensaje del cliente
    public static final int MAX_NAME = 20;
    public static final String TOO_LONG_MARK = "\u0000TOO_LONG";

    // Encabezados: Cliente -> Servidor
    public static final String HELLO = "hello";
    public static final String GUESS = "guess";
    public static final String MORE = "more";
    public static final String NEXT = "next";
    public static final String CONTINUE = "continue";
    public static final String QUIT = "quit";

    // Encabezados: Servidor -> Cliente
    public static final String WELCOME = "welcome";
    public static final String ROUND = "round";
    public static final String END = "end";
    public static final String ASK_CONTINUE = "ask_continue";
    public static final String ERROR = "error";
    public static final String BYE = "bye";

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
        return p != null ? p : m; // acepta payload explicito (estandar) o campos en raiz por tolerancia
    }

    public static boolean validName(String n) {
        return n != null && n.length() >= 1 && n.length() <= MAX_NAME
                && n.matches("[\\p{L}\\p{N} _.-]+");
    }
}
