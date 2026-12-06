package game;

import org.json.JSONException;
import org.json.JSONObject;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

/** Cliente UDP con interfaz grafica: envia el nombre y muestra la imagen recibida. */
public class UdpClient extends JFrame {
    private static final int TIMEOUT_MS = 3000;
    private static final int ATTEMPTS = 3;

    private final String host;
    private final int port;
    private final AtomicInteger seq = new AtomicInteger(1);
    private final JTextField nameField = new JTextField(14);
    private final JButton sendBtn = new JButton("Enviar nombre");
    private final JLabel imageLabel = new JLabel("(aquí aparecerá tu imagen)", SwingConstants.CENTER);
    private final JLabel statusLabel = new JLabel("Listo para enviar por UDP a localhost:8080", SwingConstants.CENTER);

    public UdpClient(String host, int port) {
        super("Versión UDP reducida - " + host + ":" + port);
        this.host = host;
        this.port = port;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        JPanel top = new JPanel(new FlowLayout());
        top.add(new JLabel("Tu nombre:"));
        top.add(nameField);
        top.add(sendBtn);
        imageLabel.setPreferredSize(new Dimension(340, 220));
        imageLabel.setBorder(BorderFactory.createLineBorder(new Color(0xCCCCCC)));
        statusLabel.setText("Servidor UDP: " + host + ":" + port);
        statusLabel.setBorder(BorderFactory.createEmptyBorder(6, 10, 8, 10));
        add(top, BorderLayout.NORTH);
        add(imageLabel, BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);
        sendBtn.addActionListener(e -> request());
        nameField.addActionListener(e -> request());
        pack();
        setLocationRelativeTo(null);
    }

    private void request() {
        String name = nameField.getText().trim();
        if (!Protocol.validName(name)) {
            statusLabel.setText("Nombre inválido (1-" + Protocol.MAX_NAME + " caracteres: letras, números, espacio, _ . -)");
            return;
        }
        sendBtn.setEnabled(false);
        statusLabel.setText("Enviando datagrama UDP...");
        new SwingWorker<JSONObject, String>() {
            @Override
            protected JSONObject doInBackground() throws Exception {
                return exchange(name, this::publish);
            }

            @Override
            protected void process(java.util.List<String> chunks) {
                statusLabel.setText(chunks.get(chunks.size() - 1));
            }

            @Override
            protected void done() {
                sendBtn.setEnabled(true);
                try {
                    show(get());
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    statusLabel.setText("Error: " + c.getMessage());
                }
            }
        }.execute();
    }

    /** Envia el datagrama y espera respuesta, con reintentos ante perdida (UDP no es confiable). */
    private JSONObject exchange(String name, java.util.function.Consumer<String> progress) throws IOException {
        InetAddress addr;
        try {
            addr = InetAddress.getByName(host);
        } catch (UnknownHostException e) {
            throw new IOException("host desconocido: " + host);
        }
        String reqId = "u" + seq.getAndIncrement();
        byte[] data = Protocol.message(Protocol.HELLO, reqId, new JSONObject().put("name", name))
                .toString().getBytes(StandardCharsets.UTF_8);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                socket.send(new DatagramPacket(data, data.length, addr, port));
                byte[] buf = new byte[65507];
                DatagramPacket resp = new DatagramPacket(buf, buf.length);
                try {
                    socket.receive(resp);
                    String text = new String(resp.getData(), 0, resp.getLength(), StandardCharsets.UTF_8);
                    try {
                        return new JSONObject(text);
                    } catch (JSONException e) {
                        throw new IOException("respuesta no válida del servidor");
                    }
                } catch (SocketTimeoutException e) {
                    progress.accept("Sin respuesta, reintento " + attempt + "/" + ATTEMPTS + "...");
                }
            }
        }
        throw new IOException("el servidor no respondió tras " + ATTEMPTS + " intentos");
    }

    private void show(JSONObject m) {
        String type = m.optString("type");
        JSONObject p = Protocol.payloadOf(m);
        if (Protocol.ERROR.equals(type)) {
            statusLabel.setText("Error del servidor [" + p.optString("code") + "]: " + p.optString("message"));
            return;
        }
        if (!Protocol.IMAGE.equals(type)) {
            statusLabel.setText("Respuesta inesperada: " + type);
            return;
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(p.getString("image"))));
            if (img == null) throw new IOException("formato no soportado");
            imageLabel.setText(null);
            imageLabel.setIcon(new ImageIcon(img));
            statusLabel.setText(p.optString("message") + "  (" + p.optString("imageName") + ")");
            pack();
        } catch (IllegalArgumentException | IOException | JSONException e) {
            statusLabel.setText("Imagen inválida: " + e.getMessage());
        }
    }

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
        SwingUtilities.invokeLater(() -> new UdpClient(host, fport).setVisible(true));
    }
}
