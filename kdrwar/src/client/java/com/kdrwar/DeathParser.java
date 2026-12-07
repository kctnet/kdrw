package com.kdrwar;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Parses death messages like "Nukerzz was defeated by Leaks37 (4.56♥)".
 * A template is a regex with the named groups (?<killer>...) and (?<victim>...).
 * The whole line must match (anchored), so a player can't fake a kill by typing
 * a death message inside a normal chat line (those start with a rank / name prefix).
 */
public final class DeathParser {
    public static final String DEFAULT_TEMPLATE =
            "^(?<victim>[A-Za-z0-9_.]{1,32}) was defeated by (?<killer>[A-Za-z0-9_.]{1,32}) "
                    + "\\((?<hp>\\d+(?:\\.\\d+)?)[\u2665\u2764]\\)$";

    public record Result(String killer, String victim) {}

    private static final List<Pattern> PATTERNS = new ArrayList<>();

    private DeathParser() {}

    public static void rebuild() {
        PATTERNS.clear();
        PATTERNS.add(Pattern.compile(DEFAULT_TEMPLATE));
        for (String t : KdrData.get().templates) {
            try {
                PATTERNS.add(Pattern.compile(t));
            } catch (PatternSyntaxException ignored) {
                // bad template in config, skip it
            }
        }
    }

    public static String normalize(String line) {
        return line.replaceAll("\u00a7.", "").replaceAll("\\s+", " ").trim();
    }

    public static Result parse(String rawLine) {
        String line = normalize(rawLine);
        for (Pattern p : PATTERNS) {
            Matcher m = p.matcher(line);
            if (m.matches()) return new Result(m.group("killer"), m.group("victim"));
        }
        return null;
    }

    /** @return an error message, or null if the template is fine. */
    public static String validate(String regex) {
        try {
            Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            return "Invalid regex: " + e.getDescription();
        }
        if (!regex.contains("(?<killer>") || !regex.contains("(?<victim>")) {
            return "Template must contain the named groups (?<killer>...) and (?<victim>...).";
        }
        return null;
    }
}
