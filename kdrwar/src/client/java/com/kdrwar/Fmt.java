package com.kdrwar;

import java.util.Locale;

final class Fmt {
    private Fmt() {}

    static String kdr(int kills, int deaths) {
        return String.format(Locale.ROOT, "%.2f", kills / (double) Math.max(1, deaths));
    }

    static String duration(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.ROOT, "%dh %02dm %02ds", s / 3600, (s / 60) % 60, s % 60);
    }

    static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }
}
