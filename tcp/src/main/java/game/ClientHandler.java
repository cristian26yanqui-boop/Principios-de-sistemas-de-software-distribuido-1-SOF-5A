package game;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Atiende a un cliente TCP: handshake, partidas sucesivas, control de tiempo,
 * deduplicacion basica por requestId y cierre ordenado sin afectar al servidor.
 */
public class ClientHandler implements Runnable {
    private static final long HELLO_TIMEOUT_MS = 30_000L;
    private static final long CONTINUE_TIMEOUT_MS = 120_000L;

    private final Socket socket;
    private final Leaderboard leaderboard;
    private final Random rnd = new Random();
    private BufferedReader in;
    private PrintWriter out;
    private String name = "?";

    public ClientHandler(Socket socket, Leaderboard leaderboard) {
        this.socket = socket;
        this.leaderboard = leaderboard;
    }

    @Override
    public void run() {
        try (Socket s = socket;
             BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter writer = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true)) {
            this.in = reader;
            this.out = writer;
            if (!handshake()) return;
            while (playOne()) {
                // Inicia una nueva partida para el mismo cliente
            }
        } catch (SocketTimeoutException e) {
            log("inactividad, cierro la conexión");
        } catch (EOFException e) {
            log("el cliente se desconectó");
        } catch (IOException e) {
            log("error de E/S: " + e.getMessage());
        } catch (RuntimeException e) {
            log("error inesperado: " + e);
        }
        log("conexión cerrada (el servidor sigue disponible para otros clientes)");
    }

    // ---------------------------------------------------------------- handshake
    private boolean handshake() throws IOException {
        long deadline = System.currentTimeMillis() + HELLO_TIMEOUT_MS;
        while (true) {
            JSONObject m = next(deadline);
            String type = m.getString("type");
            String reqId = m.optString("requestId", "");
            if (!Protocol.HELLO.equals(type)) {
                send(Protocol.error(reqId, "HELLO_REQUIRED",
                        "Primero envía {\"type\":\"hello\",\"payload\":{\"name\":\"...\"}}"));
                continue;
            }
            JSONObject payload = Protocol.payloadOf(m);
            String n = payload.optString("name", "").trim();
            if (!Protocol.validName(n)) {
                send(Protocol.error(reqId, "INVALID_NAME",
                        "Nombre de 1 a " + Protocol.MAX_NAME + " caracteres (letras, números, espacio, _ . -)"));
                continue;
            }
            name = n;
            send(Protocol.message(Protocol.WELCOME, reqId, new JSONObject()
                    .put("message", "¡Hola " + name + "! Adivina " + Game.TARGET + " personajes en "
                            + (Game.LIMIT_MS / 1000) + " segundos.")
                    .put("target", Game.TARGET)
                    .put("timeLimitMs", Game.LIMIT_MS)
                    .put("leaderboard", leaderboard.top(5))));
            log("registrado como '" + name + "'");
            return true;
        }
    }

    // ------------------------------------------------------------------ partida
    /** @return true si el jugador desea jugar otra partida. */
    private boolean playOne() throws IOException {
        Game g = new Game(rnd);
        Map<String, JSONObject> handledRequests = new HashMap<>();
        send(round(g, "", "start", "Nueva partida. ¿Quién dijo esta frase?", true));

        while (true) {
            JSONObject m;
            try {
                m = next(g.deadline());
            } catch (SocketTimeoutException e) {
                return finish(g, "", false);
            }
            if (g.expired()) return finish(g, m.optString("requestId", ""), false);

            String type = m.getString("type");
            String reqId = m.optString("requestId", "");

            // Idempotencia: si llega el mismo requestId repetido en la partida, reenvia la misma respuesta.
            if (!reqId.isEmpty() && handledRequests.containsKey(reqId)) {
                send(handledRequests.get(reqId));
                continue;
            }

            JSONObject payload = Protocol.payloadOf(m);
            JSONObject reply = null;

            switch (type) {
                case Protocol.GUESS: {
                    String answer = payload.optString("answer", "").trim();
                    if (answer.isEmpty()) {
                        reply = Protocol.error(reqId, "EMPTY_ANSWER", "El campo 'answer' no puede estar vacío");
                        break;
                    }
                    if (answer.length() > 100) {
                        reply = Protocol.error(reqId, "ANSWER_TOO_LONG", "Máximo 100 caracteres");
                        break;
                    }
                    if (g.guess(answer)) {
                        if (g.won()) return finish(g, reqId, true);
                        reply = round(g, reqId, "correct",
                                "¡Correcto! +" + g.lastPoints() + " puntos. Siguiente personaje.", true);
                    } else {
                        reply = round(g, reqId, "wrong",
                                "Incorrecto, intenta de nuevo (o pide 'more' / 'next').", false);
                    }
                    break;
                }
                case Protocol.MORE:
                    if (g.more()) {
                        reply = round(g, reqId, "more",
                                "Otra pista del mismo personaje (" + g.clue() + "/" + Characters.CLUES + ").", true);
                    } else {
                        reply = Protocol.error(reqId, "NO_MORE_CLUES",
                                "Ya viste las " + Characters.CLUES + " pistas de este personaje");
                    }
                    break;
                case Protocol.NEXT:
                    g.next();
                    reply = round(g, reqId, "next", "Cambio de personaje.", true);
                    break;
                case Protocol.QUIT:
                    send(Protocol.message(Protocol.BYE, reqId, new JSONObject().put("message", "Hasta pronto")));
                    return false;
                case Protocol.HELLO:
                    reply = Protocol.error(reqId, "ALREADY_REGISTERED", "Ya estás registrado como " + name);
                    break;
                default:
                    reply = Protocol.error(reqId, "UNKNOWN_COMMAND", "Comando desconocido: " + type);
            }

            if (reply != null) {
                if (!reqId.isEmpty()) handledRequests.put(reqId, reply);
                send(reply);
            }
        }
    }

    private JSONObject round(Game g, String reqId, String event, String message, boolean withImage) throws IOException {
        JSONObject p = new JSONObject()
                .put("event", event)
                .put("message", message)
                .put("clue", g.clue())
                .put("totalClues", Characters.CLUES)
                .put("phrase", g.phrase())
                .put("solved", g.solved())
                .put("target", Game.TARGET)
                .put("score", g.score())
                .put("timeLeftMs", g.timeLeftMs());
        if (withImage) {
            p.put("image", ImageStore.base64(g.current().imageFile(g.clue())));
        }
        return Protocol.message(Protocol.ROUND, reqId, p);
    }

    private boolean finish(Game g, String reqId, boolean win) throws IOException {
        leaderboard.add(name, g.score());
        log((win ? "GANÓ" : "PERDIÓ") + " con " + g.score() + " puntos");
        JSONObject endPayload = new JSONObject()
                .put("result", win ? "win" : "lose")
                .put("message", win
                        ? "¡Felicitaciones, ganaste la partida!"
                        : "Se acabó el tiempo. Derrota. El personaje era: " + g.current().display)
                .put("solved", g.solved())
                .put("target", Game.TARGET)
                .put("score", g.score())
                .put("image", ImageStore.base64(win ? "win.png" : "lose.png"))
                .put("leaderboard", leaderboard.top(5));
        send(Protocol.message(Protocol.END, reqId, endPayload));
        send(Protocol.message(Protocol.ASK_CONTINUE, "", new JSONObject()
                .put("message", "¿Deseas seguir jugando? Envía {\"type\":\"continue\",\"payload\":{\"value\":true|false}}")));

        long deadline = System.currentTimeMillis() + CONTINUE_TIMEOUT_MS;
        while (true) {
            JSONObject m;
            try {
                m = next(deadline);
            } catch (SocketTimeoutException e) {
                send(Protocol.message(Protocol.BYE, "", new JSONObject().put("message", "Sin respuesta, cierro la sesión")));
                return false;
            }
            String type = m.getString("type");
            String rId = m.optString("requestId", "");
            JSONObject payload = Protocol.payloadOf(m);
            if (Protocol.CONTINUE.equals(type)) {
                if (payload.optBoolean("value", false)) return true;
                send(Protocol.message(Protocol.BYE, rId, new JSONObject().put("message", "¡Gracias por jugar!")));
                return false;
            }
            if (Protocol.QUIT.equals(type)) {
                send(Protocol.message(Protocol.BYE, rId, new JSONObject().put("message", "¡Gracias por jugar!")));
                return false;
            }
            send(Protocol.error(rId, "EXPECTED_CONTINUE",
                    "Responde {\"type\":\"continue\",\"payload\":{\"value\":true|false}}"));
        }
    }

    // ----------------------------------------------------------------- E/S
    /**
     * Lee el siguiente mensaje JSON valido. Los mensajes mal formados generan un error
     * hacia el cliente y se sigue esperando. Lanza SocketTimeoutException al vencer deadline.
     */
    private JSONObject next(long deadlineMs) throws IOException {
        while (true) {
            long left = deadlineMs - System.currentTimeMillis();
            if (left <= 0) throw new SocketTimeoutException("deadline");
            socket.setSoTimeout((int) Math.min(left, Integer.MAX_VALUE));
            String line = readLine();
            if (line == null) throw new EOFException();
            if (Protocol.TOO_LONG_MARK.equals(line)) {
                send(Protocol.error("", "MESSAGE_TOO_LONG",
                        "Máximo " + Protocol.MAX_LINE + " caracteres por mensaje"));
                continue;
            }
            if (line.trim().isEmpty()) continue;
            try {
                JSONObject m = new JSONObject(line);
                if (!(m.opt("type") instanceof String)) {
                    send(Protocol.error(m.optString("requestId", ""), "MISSING_TYPE",
                            "Falta el campo 'type' (texto)"));
                    continue;
                }
                return m;
            } catch (JSONException e) {
                send(Protocol.error("", "BAD_FORMAT", "El mensaje no es JSON válido"));
            }
        }
    }

    /** Lee una linea terminada en '\n' con tope de longitud (framing por delimitador). */
    private String readLine() throws IOException {
        StringBuilder sb = new StringBuilder();
        boolean tooLong = false;
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') return tooLong ? Protocol.TOO_LONG_MARK : sb.toString();
            if (c == '\r') continue;
            if (sb.length() < Protocol.MAX_LINE) sb.append((char) c); else tooLong = true;
        }
        return null;
    }

    private void send(JSONObject o) {
        out.print(o.toString());
        out.print('\n');
        out.flush();
    }

    private void log(String msg) {
        System.out.println("[" + name + " " + socket.getRemoteSocketAddress() + "] " + msg);
    }
}
