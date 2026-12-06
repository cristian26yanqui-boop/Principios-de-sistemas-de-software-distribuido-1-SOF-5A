package game;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.net.ServerSocket;
import java.net.Socket;

/** Servidor TCP: un hilo por cliente, siempre vuelve a aceptar nuevos clientes. */
public class Server {
    public static void main(String[] args) throws Exception {
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Puerto invalido '" + args[0] + "', uso el " + port);
            }
        }

        // Falla rapido si faltan imagenes.
        for (Characters.Character c : Characters.ALL) {
            for (int i = 1; i <= Characters.CLUES; i++) {
                if (!ImageStore.exists(c.imageFile(i))) {
                    throw new IllegalStateException("Falta imagen: " + c.imageFile(i));
                }
            }
        }
        for (String f : new String[]{"win.png", "lose.png"}) {
            if (!ImageStore.exists(f)) throw new IllegalStateException("Falta imagen: " + f);
        }

        Leaderboard leaderboard = new Leaderboard(new File("leaderboard.json"));
        ExecutorService pool = Executors.newCachedThreadPool();
        try (ServerSocket server = new ServerSocket(port)) {
            System.out.println("Servidor TCP escuchando en el puerto " + port
                    + " (imagenes: " + ImageStore.dir().getCanonicalPath() + ")");
            while (true) {
                Socket s = server.accept();
                System.out.println("Cliente conectado: " + s.getRemoteSocketAddress());
                pool.submit(new ClientHandler(s, leaderboard));
            }
        }
    }
}
