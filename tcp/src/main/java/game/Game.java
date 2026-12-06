package game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Estado de UNA partida (un jugador). Reglas: adivinar 3 personajes distintos en 60 s. */
public class Game {
    public static final int TARGET = 3;
    public static final long LIMIT_MS = 60_000L;

    private final long deadline;
    private final List<Characters.Character> pool;
    private final Set<String> solvedIds = new HashSet<>();
    private int poolIdx = -1;

    private Characters.Character current;
    private int clue;        // pista actual 1..4
    private int wrong;       // intentos fallidos con el personaje actual
    private int solved;
    private int score;
    private int lastPoints;

    public Game(Random rnd) {
        this.deadline = System.currentTimeMillis() + LIMIT_MS;
        this.pool = new ArrayList<>(Characters.ALL);
        Collections.shuffle(pool, rnd);
        advance();
    }

    private void advance() {
        do {
            poolIdx = (poolIdx + 1) % pool.size();
        } while (solvedIds.contains(pool.get(poolIdx).id));
        current = pool.get(poolIdx);
        clue = 1;
        wrong = 0;
    }

    /** @return true si la respuesta es correcta. Puntos = max(1, 10 - 2*(pistas extra) - fallos). */
    public boolean guess(String answer) {
        if (Characters.matches(current, answer)) {
            lastPoints = Math.max(1, 10 - 2 * (clue - 1) - wrong);
            score += lastPoints;
            solved++;
            solvedIds.add(current.id);
            if (solved < TARGET) advance();
            return true;
        }
        wrong++;
        return false;
    }

    /** Pide otra pista del mismo personaje. @return false si ya no quedan. */
    public boolean more() {
        if (clue >= Characters.CLUES) return false;
        clue++;
        return true;
    }

    /** Pasa a otro personaje (sin puntos). */
    public void next() {
        advance();
    }

    public long deadline() { return deadline; }
    public long timeLeftMs() { return Math.max(0, deadline - System.currentTimeMillis()); }
    public boolean expired() { return System.currentTimeMillis() >= deadline; }
    public boolean won() { return solved >= TARGET; }
    public Characters.Character current() { return current; }
    public int clue() { return clue; }
    public int wrong() { return wrong; }
    public int solved() { return solved; }
    public int score() { return score; }
    public int lastPoints() { return lastPoints; }
    public String phrase() { return current.phrases.get(clue - 1); }
}
