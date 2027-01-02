package com.daccaauto.pos.service;

import com.daccaauto.pos.exception.DuplicateResourceException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.ArrayList;
import java.util.function.Predicate;

public final class ProductPartNumbers {
    private static final Set<String> SKIP_WORDS = Set.of("A", "AN", "THE", "AND", "OF", "FOR", "WITH", "TO", "IN");
    private ProductPartNumbers() {}

    public static String generate(String name, String category, Predicate<String> exists) {
        String base = readable(name);
        if (base.isEmpty()) base = readable(category);
        if (base.isEmpty()) base = "PRD";
        for (int suffix = 1; suffix <= 10000; suffix++) {
            String candidate = base + (suffix == 1 ? "" : "-" + suffix);
            if (!exists.test(candidate)) return candidate;
        }
        throw new DuplicateResourceException("Could not assign a product reference. Please enter a part number.");
    }

    private static String readable(String value) {
        if (value == null) return "";
        String text = Normalizer.normalize(value, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "")
            .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "-").replaceAll("^-|-$", "");
        var parts = new ArrayList<String>();
        for (String word : text.split("-")) {
            if (word.isEmpty() || SKIP_WORDS.contains(word)) continue;
            String shortWord = word;
            if (!parts.isEmpty() && word.length() > 3 && word.matches("[A-Z]+")) {
                shortWord = word.replace("CK", "K").replaceAll("[AEIOU]", "");
                if (shortWord.length() < 2) shortWord = word;
            }
            parts.add(shortWord.substring(0, Math.min(3, shortWord.length())));
            if (parts.size() == 3) break;
        }
        return String.join("-", parts);
    }
}
