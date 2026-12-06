package game;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

/** Cliente TCP con interfaz grafica (Swing). Uso: Client [host] [puerto] */
public class Client extends JFrame {
    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;
    private final AtomicInteger seq = new AtomicInteger(1);

    private final JLabel imageLabel = new JLabel("Conectando...", SwingConstants.CENTER);
    private final JLabel timerLabel = new JLabel("Tiempo: --", SwingConstants.CENTER);
    private final JLabel scoreLabel = new JLabel("Puntos: 0  |  Aciertos: 0/3  |  Pista 1/4", SwingConstants.CENTER);
    private final JLabel statusLabel = new JLabel(" ", SwingConstants.CENTER);

    private final JTextField answerField = new JTextField(20);
    private final JButton guessBtn = new JButton("Responder (guess)");
    private final JButton moreBtn = new JButton("Otra pista (more)");
    private final JButton nextBtn = new JButton("Otro personaje (next)");
    private final JButton quitBtn = new JButton("Salir");

    private final JButton yesBtn = new JButton("Sí, jugar otra partida");
    private final JButton noBtn = new JButton("No, salir");
    private final CardLayout actionCards = new CardLayout();
    private final JPanel actionPanel = new JPanel(actionCards);

    private final DefaultTableModel lbModel = new DefaultTableModel(new String[]{"#", "Jugador", "Pts"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTextArea log = new JTextArea(6, 48);
    private final javax.swing.Timer ticker;
    private long endAtMs = 0;
    private boolean connected = true;

    public Client(String host, int port, String name) throws IOException {
        super("Adivina el personaje (TCP + JSON) - " + name + " @ " + host + ":" + port);
        socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), 5000);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

        buildUi();
        ticker = new javax.swing.Timer(200, e -> updateTimer());
        ticker.start();

        send(Protocol.HELLO, new JSONObject().put("name", name));
        Thread reader = new Thread(this::readLoop, "reader");
        reader.setDaemon(true);
        reader.start();
    }

    // ------------------------------------------------------------------ UI
    private void buildUi() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                if (connected) send(Protocol.QUIT, null);
                closeQuietly();
                System.exit(0);
            }
        });

        imageLabel.setPreferredSize(new Dimension(580, 280));
        imageLabel.setBorder(BorderFactory.createLineBorder(new Color(0xCCCCCC)));

        Font big = new Font("SansSerif", Font.BOLD, 16);
        timerLabel.setFont(big);
        scoreLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        statusLabel.setFont(new Font("SansSerif", Font.ITALIC, 14));
        statusLabel.setForeground(new Color(0x1D3557));

        JPanel top = new JPanel(new GridLayout(3, 1, 0, 2));
        top.setBorder(BorderFactory.createEmptyBorder(8, 10, 6, 10));
        top.add(timerLabel);
        top.add(scoreLabel);
        top.add(statusLabel);

        // Panel lateral derecho: Marcador (Leaderboard) siempre visible
        JTable lbTable = new JTable(lbModel);
        lbTable.setRowHeight(24);
        lbTable.getColumnModel().getColumn(0).setPreferredWidth(28);
        lbTable.getColumnModel().getColumn(1).setPreferredWidth(115);
        lbTable.getColumnModel().getColumn(2).setPreferredWidth(45);
        JScrollPane lbScroll = new JScrollPane(lbTable);
        lbScroll.setPreferredSize(new Dimension(205, 280));
        JPanel lbPanel = new JPanel(new BorderLayout());
        lbPanel.setBorder(BorderFactory.createTitledBorder("Marcador (Top 5)"));
        lbPanel.add(lbScroll, BorderLayout.CENTER);

        JPanel center = new JPanel(new BorderLayout(10, 0));
        center.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        center.add(imageLabel, BorderLayout.CENTER);
        center.add(lbPanel, BorderLayout.EAST);

        // Tarjeta 1: controles de partida
        JPanel input = new JPanel(new FlowLayout());
        input.add(new JLabel("Personaje:"));
        input.add(answerField);
        input.add(guessBtn);
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(moreBtn);
        buttons.add(nextBtn);
        buttons.add(quitBtn);
        JPanel playControls = new JPanel(new GridLayout(2, 1));
        playControls.add(input);
        playControls.add(buttons);

        // Tarjeta 2: pregunta no bloqueante para continuar (no tapa la imagen win/lose)
        JPanel continuePanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 16));
        JLabel askLbl = new JLabel("¿Deseas continuar jugando?");
        askLbl.setFont(new Font("SansSerif", Font.BOLD, 15));
        yesBtn.setBackground(new Color(0x2A9D8F));
        yesBtn.setForeground(Color.WHITE);
        noBtn.setBackground(new Color(0xC1121F));
        noBtn.setForeground(Color.WHITE);
        continuePanel.add(askLbl);
        continuePanel.add(yesBtn);
        continuePanel.add(noBtn);

        actionPanel.add(playControls, "PLAY");
        actionPanel.add(continuePanel, "CONTINUE");
        actionCards.show(actionPanel, "PLAY");

        log.setEditable(false);
        log.setLineWrap(true);
        log.setWrapStyleWord(true);
        log.setFont(new Font("Monospaced", Font.PLAIN, 12));

        JPanel south = new JPanel(new BorderLayout(0, 4));
        south.setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 10));
        south.add(actionPanel, BorderLayout.NORTH);
        south.add(new JScrollPane(log), BorderLayout.CENTER);

        add(top, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        guessBtn.addActionListener(e -> doGuess());
        answerField.addActionListener(e -> doGuess());
        moreBtn.addActionListener(e -> send(Protocol.MORE, null));
        nextBtn.addActionListener(e -> send(Protocol.NEXT, null));
        quitBtn.addActionListener(e -> {
            send(Protocol.QUIT, null);
            closeQuietly();
            System.exit(0);
        });
        yesBtn.addActionListener(e -> {
            yesBtn.setEnabled(false);
            noBtn.setEnabled(false);
            send(Protocol.CONTINUE, new JSONObject().put("value", true));
        });
        noBtn.addActionListener(e -> {
            yesBtn.setEnabled(false);
            noBtn.setEnabled(false);
            send(Protocol.CONTINUE, new JSONObject().put("value", false));
        });

        setGameControls(false);
        pack();
        setLocationRelativeTo(null);
    }

    private void setGameControls(boolean on) {
        guessBtn.setEnabled(on);
        moreBtn.setEnabled(on);
        nextBtn.setEnabled(on);
        answerField.setEnabled(on);
        if (on) answerField.requestFocusInWindow();
    }

    private void doGuess() {
        String text = answerField.getText().trim();
        if (text.isEmpty()) {
            statusLabel.setText("Escribe el nombre del personaje primero.");
            return;
        }
        send(Protocol.GUESS, new JSONObject().put("answer", text));
        answerField.setText("");
    }

    private void updateTimer() {
        if (endAtMs == 0) return;
        long left = Math.max(0, endAtMs - System.currentTimeMillis());
        timerLabel.setText("Tiempo: " + ((left + 999) / 1000) + " s");
        timerLabel.setForeground(left <= 10_000 ? new Color(0xC1121F) : Color.BLACK);
    }

    private void appendLog(String s) {
        log.append(s + "\n");
        log.setCaretPosition(log.getDocument().getLength());
    }

    private void updateLeaderboard(JSONArray arr) {
        lbModel.setRowCount(0);
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject e = arr.getJSONObject(i);
            lbModel.addRow(new Object[]{i + 1, e.optString("name"), e.optInt("score")});
        }
    }

    // ----------------------------------------------------------------- red
    private synchronized void send(String type, JSONObject payload) {
        if (!connected) return;
        String reqId = "r" + seq.getAndIncrement();
        JSONObject msg = Protocol.message(type, reqId, payload);
        out.print(msg.toString());
        out.print('\n');
        out.flush();
    }

    private void readLoop() {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                JSONObject parsed;
                try {
                    parsed = new JSONObject(line);
                } catch (JSONException e) {
                    SwingUtilities.invokeLater(() -> appendLog("[!] Mensaje inválido del servidor"));
                    continue;
                }
                final JSONObject m = parsed;
                SwingUtilities.invokeLater(() -> handle(m));
            }
        } catch (IOException e) {
            // se informa en onDisconnected
        }
        SwingUtilities.invokeLater(this::onDisconnected);
    }

    private void handle(JSONObject m) {
        String type = m.optString("type", "");
        JSONObject p = Protocol.payloadOf(m);
        switch (type) {
            case Protocol.WELCOME:
                appendLog(p.optString("message"));
                updateLeaderboard(p.optJSONArray("leaderboard"));
                break;
            case Protocol.ROUND:
                actionCards.show(actionPanel, "PLAY");
                if (p.has("image")) showImage(p.getString("image"));
                statusLabel.setText(p.optString("message"));
                scoreLabel.setText("Puntos: " + p.optInt("score")
                        + "  |  Aciertos: " + p.optInt("solved") + "/" + p.optInt("target", 3)
                        + "  |  Pista " + p.optInt("clue") + "/" + p.optInt("totalClues", 4));
                endAtMs = System.currentTimeMillis() + p.optLong("timeLeftMs");
                setGameControls(true);
                break;
            case Protocol.END:
                endAtMs = 0;
                showImage(p.optString("image"));
                setGameControls(false);
                statusLabel.setText(p.optString("message"));
                scoreLabel.setText("Puntos finales: " + p.optInt("score")
                        + "  |  Aciertos: " + p.optInt("solved") + "/" + p.optInt("target", 3));
                timerLabel.setText("Fin de la partida");
                timerLabel.setForeground(Color.BLACK);
                appendLog(p.optString("message") + " (puntos: " + p.optInt("score") + ")");
                updateLeaderboard(p.optJSONArray("leaderboard"));
                break;
            case Protocol.ASK_CONTINUE:
                yesBtn.setEnabled(true);
                noBtn.setEnabled(true);
                actionCards.show(actionPanel, "CONTINUE");
                break;
            case Protocol.ERROR:
                appendLog("[error " + p.optString("code") + "] " + p.optString("message"));
                statusLabel.setText(p.optString("message"));
                break;
            case Protocol.BYE:
                appendLog(p.optString("message"));
                setGameControls(false);
                yesBtn.setEnabled(false);
                noBtn.setEnabled(false);
                closeQuietly();
                statusLabel.setText("Sesión cerrada. Puedes cerrar la ventana.");
                break;
            default:
                appendLog("Mensaje desconocido: " + m);
        }
    }

    private void showImage(String b64) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(b64)));
            if (img == null) throw new IOException("formato no soportado");
            imageLabel.setText(null);
            imageLabel.setIcon(new ImageIcon(img));
        } catch (IllegalArgumentException | IOException e) {
            imageLabel.setIcon(null);
            imageLabel.setText("(no se pudo mostrar la imagen)");
            appendLog("[!] Imagen inválida: " + e.getMessage());
        }
    }

    private void onDisconnected() {
        if (!connected) return;
        connected = false;
        endAtMs = 0;
        setGameControls(false);
        yesBtn.setEnabled(false);
        noBtn.setEnabled(false);
        statusLabel.setText("Conexión cerrada por el servidor.");
        appendLog("Conexión cerrada.");
    }

    private void closeQuietly() {
        connected = false;
        try { socket.close(); } catch (IOException ignored) { }
    }

    // ---------------------------------------------------------------- main
    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 1) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido, uso " + port);
            }
        }
        final int fport = port;
        SwingUtilities.invokeLater(() -> {
            String name = JOptionPane.showInputDialog(null, "Tu nombre de jugador:",
                    "Adivina el personaje", JOptionPane.QUESTION_MESSAGE);
            if (name == null) System.exit(0);
            name = name.trim();
            if (!Protocol.validName(name)) {
                JOptionPane.showMessageDialog(null, "Nombre inválido (1-" + Protocol.MAX_NAME
                        + " caracteres: letras, números, espacio, _ . -)");
                System.exit(1);
            }
            try {
                new Client(host, fport, name).setVisible(true);
            } catch (IOException e) {
                JOptionPane.showMessageDialog(null,
                        "No se pudo conectar a " + host + ":" + fport + "\n" + e.getMessage(),
                        "Error de conexión", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
