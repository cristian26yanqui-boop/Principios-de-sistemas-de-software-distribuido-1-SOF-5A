package game;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Marcador (leaderboard) persistente en un archivo JSON. Seguro entre hilos. */
public class Leaderboard {
    private static final int MAX_ENTRIES = 50;

    private static final class Entry {
        final String name;
        final int score;
        final String date;
        Entry(String name, int score, String date) { this.name = name; this.score = score; this.date = date; }
    }

    private final File file;
    private final List<Entry> entries = new ArrayList<>();

    public Leaderboard(File file) {
        this.file = file;
        load();
    }

    private synchronized void load() {
        if (!file.exists()) return;
        try {
            String txt = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(txt);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                entries.add(new Entry(o.getString("name"), o.getInt("score"), o.optString("date", "")));
            }
            sort();
        } catch (Exception e) {
            System.err.println("[leaderboard] no se pudo leer " + file + ": " + e.getMessage());
        }
    }

    private void sort() {
        entries.sort((a, b) -> Integer.compare(b.score, a.score));
        while (entries.size() > MAX_ENTRIES) entries.remove(entries.size() - 1);
    }

    public synchronized void add(String name, int score) {
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        entries.add(new Entry(name, score, date));
        sort();
        save();
    }

    public synchronized JSONArray top(int n) {
        JSONArray arr = new JSONArray();
        for (int i = 0; i < Math.min(n, entries.size()); i++) {
            Entry e = entries.get(i);
            arr.put(new JSONObject().put("name", e.name).put("score", e.score).put("date", e.date));
        }
        return arr;
    }

    private void save() {
        JSONArray arr = top(MAX_ENTRIES);
        File tmp = new File(file.getPath() + ".tmp");
        try {
            Files.write(tmp.toPath(), arr.toString(2).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[leaderboard] no se pudo guardar: " + e.getMessage());
        }
    }
}
