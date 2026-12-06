package game;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Catalogo de personajes. Cada uno tiene 4 frases (pistas) y nombres aceptados como respuesta. */
public final class Characters {
    private Characters() {}

    public static final class Character {
        public final String id;
        public final String display;
        public final List<String> names;     // respuestas aceptadas (normalizadas al comparar)
        public final List<String> phrases;   // 4 pistas

        Character(String id, String display, String[] names, String[] phrases) {
            this.id = id;
            this.display = display;
            this.names = Collections.unmodifiableList(Arrays.asList(names));
            this.phrases = Collections.unmodifiableList(Arrays.asList(phrases));
        }

        public String imageFile(int clue) {
            return id + "_" + clue + ".png";
        }
    }

    public static final int CLUES = 4;

    public static final List<Character> ALL = Collections.unmodifiableList(Arrays.asList(
        new Character("vader", "Darth Vader",
            new String[]{"Darth Vader", "Vader", "Darth", "Anakin Skywalker", "Anakin"},
            new String[]{"Yo soy tu padre.",
                "Encuentro tu falta de fe perturbadora.",
                "Únete a mí y gobernaremos la galaxia como padre e hijo.",
                "Cuando nos vimos por última vez yo era el aprendiz; ahora soy el maestro."}),
        new Character("yoda", "Yoda",
            new String[]{"Yoda", "Maestro Yoda"},
            new String[]{"Hazlo o no lo hagas, pero no lo intentes.",
                "El miedo es el camino hacia el Lado Oscuro.",
                "El tamaño no importa. Fíjate en mí.",
                "Mucho que aprender todavía tienes."}),
        new Character("terminator", "Terminator",
            new String[]{"Terminator", "T-800", "T800", "El Terminator"},
            new String[]{"Volveré.",
                "Hasta la vista, baby.",
                "Ven conmigo si quieres vivir.",
                "Necesito tu ropa, tus botas y tu motocicleta."}),
        new Character("forrest", "Forrest Gump",
            new String[]{"Forrest Gump", "Forrest", "Gump"},
            new String[]{"La vida es como una caja de bombones: nunca sabes lo que te va a tocar.",
                "Tonto es el que hace tonterías.",
                "Corre, Forrest, corre.",
                "Eso es todo lo que tengo que decir sobre eso."}),
        new Character("buzz", "Buzz Lightyear",
            new String[]{"Buzz Lightyear", "Buzz", "Lightyear", "Buzz Astral"},
            new String[]{"¡Al infinito y más allá!",
                "Esto no es volar, es caer con estilo.",
                "Yo soy Buzz Lightyear, guardián espacial.",
                "No soy un juguete, soy un guardián espacial de verdad."}),
        new Character("dory", "Dory",
            new String[]{"Dory"},
            new String[]{"Sigue nadando, sigue nadando.",
                "Tengo pérdida de memoria a corto plazo.",
                "Puedo hablar ballenés.",
                "Hola, soy Dory... ¿qué estaba diciendo?"})
    ));

    /** Minusculas, sin tildes, sin signos y con espacios colapsados. */
    public static String normalize(String s) {
        String t = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase()
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return t;
    }

    public static boolean matches(Character c, String answer) {
        String a = normalize(answer);
        if (a.isEmpty()) return false;
        for (String n : c.names) {
            if (normalize(n).equals(a)) return true;
        }
        return false;
    }
}
