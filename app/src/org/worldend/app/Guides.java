package org.worldend.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Reads guides.txt. The format is described in the README. */
final class Guides {
    static final class Guide {
        String id, category, title, keywords, summary = "";
        final List<String> lines = new ArrayList<String>();
        private String plain;
        private int score;

        String plain() {
            if (plain == null) {
                StringBuilder b = new StringBuilder(summary);
                for (String l : lines) if (l.charAt(0) != '>' && l.charAt(0) != '$') b.append(' ').append(l, 2, l.length());
                plain = fold(b.toString());
            }
            return plain;
        }
    }

    final List<Guide> all = new ArrayList<Guide>();

    static Guides read(Reader in) throws IOException {
        Guides g = new Guides();
        BufferedReader r = new BufferedReader(in);
        Guide cur = null;
        for (String l; (l = r.readLine()) != null; ) {
            l = l.trim();
            if (l.length() < 3) continue;
            String rest = l.substring(2);
            if (l.charAt(0) == '@') {
                String[] p = rest.split("\\s*\\|\\s*");
                cur = new Guide();
                cur.id = p[0]; cur.category = p[1]; cur.title = p[2]; cur.keywords = p.length > 3 ? p[3] : "";
                g.all.add(cur);
            } else if (cur == null) {
                throw new IOException("Text before the first guide: " + l);
            } else if (l.charAt(0) == '=') cur.summary = rest;
            else if ("+-!?#>$".indexOf(l.charAt(0)) >= 0) cur.lines.add(l);
            else throw new IOException("Unknown line in " + cur.id + ": " + l);
        }
        return g;
    }

    Guide get(String id) {
        for (Guide g : all) if (g.id.equals(id)) return g;
        return null;
    }

    List<String> categories() {
        List<String> c = new ArrayList<String>();
        for (Guide g : all) if (!c.contains(g.category)) c.add(g.category);
        return c;
    }

    /** Every word must appear somewhere. Titles and keywords count for more than body text. */
    List<Guide> search(String query) {
        String[] words = fold(query).trim().split("\\s+");
        List<Guide> hits = new ArrayList<Guide>();
        for (Guide g : all) {
            int score = 0;
            String title = fold(g.title), keys = fold(g.keywords + " " + g.category), body = g.plain();
            for (String w : words) {
                int s = (hasWord(title, w) ? 12 : 0) + (hasWord(keys, w) ? 8 : 0) + (hasWord(body, w) ? 2 : body.contains(w) ? 1 : 0)
                        + ((" " + title + " " + keys + " ").contains(" " + w + " ") ? 8 : 0);
                if (s == 0) { score = 0; break; }
                score += s;
            }
            if (score > 0) { g.score = score; hits.add(g); }
        }
        Collections.sort(hits, new Comparator<Guide>() {
            public int compare(Guide a, Guide b) { return b.score - a.score; }
        });
        return hits;
    }

    /** True if some word in text starts with w. */
    private static boolean hasWord(String text, String w) {
        for (int i = text.indexOf(w); i >= 0; i = text.indexOf(w, i + 1))
            if (i == 0 || !Character.isLetterOrDigit(text.charAt(i - 1))) return true;
        return false;
    }

    static String fold(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }
}
