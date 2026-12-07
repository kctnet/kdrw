package com.kdrwar;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** All persistent state: own clan, member list, templates, HUD settings and the current/last war. */
public final class KdrData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_LOG = 2000;
    private static KdrData instance = new KdrData();

    public static final class PlayerStats {
        public String name;
        public int kills, deaths, streak, bestStreak;

        public double kdr() { return kills / (double) Math.max(1, deaths); }
    }

    public static final class KillEvent {
        public long time;
        public String killer, victim;
        public boolean killerOurs, victimOurs;
    }

    public static final class War {
        public boolean active;
        public long startMs, endMs;
        public Map<String, PlayerStats> players = new LinkedHashMap<>();
        public List<KillEvent> log = new ArrayList<>();

        public long elapsedMs() {
            if (startMs == 0) return 0;
            return Math.max(0, (active ? System.currentTimeMillis() : endMs) - startMs);
        }
    }

    // ---- persisted fields ----
    public String clanName = "";
    public Map<String, String> members = new TreeMap<>(); // lowercase nick -> nick
    public List<String> templates = new ArrayList<>();
    public boolean hud = true;
    public int hudX = 6, hudY = 40;
    public int minKillsForBest = 3;
    public War war = new War();
    public long lastSavedMs;

    // ---- runtime only ----
    public transient boolean debug;
    private transient boolean dirty;

    public static KdrData get() { return instance; }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("kdrwar.json"); }

    public static void load() {
        Path p = path();
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                KdrData d = GSON.fromJson(r, KdrData.class);
                if (d != null) instance = d;
            } catch (Exception e) {
                LOG.error("Could not read {}", p, e);
            }
        }
        instance.normalize();
    }

    private void normalize() {
        if (clanName == null) clanName = "";
        if (members == null) members = new TreeMap<>();
        if (templates == null) templates = new ArrayList<>();
        if (war == null) war = new War();
        if (war.players == null) war.players = new LinkedHashMap<>();
        if (war.log == null) war.log = new ArrayList<>();
        // A war never resumes by itself after a restart / joining a server.
        if (war.active) {
            war.active = false;
            war.endMs = Math.max(war.startMs, lastSavedMs);
        }
    }

    public void save() {
        lastSavedMs = System.currentTimeMillis();
        dirty = false;
        Path p = path();
        try {
            Files.createDirectories(p.getParent());
            try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
        } catch (Exception e) {
            LOG.error("Could not write {}", p, e);
        }
    }

    public void saveIfDirty() { if (dirty) save(); }

    // ---- members ----
    public boolean isMember(String nick) {
        return nick != null && members.containsKey(nick.toLowerCase(Locale.ROOT));
    }

    // ---- war control ----
    public void startWar() {
        war = new War();
        war.active = true;
        war.startMs = System.currentTimeMillis();
        save();
    }

    public void endWar() {
        if (!war.active) return;
        war.active = false;
        war.endMs = System.currentTimeMillis();
        save();
    }

    public void resetWar() {
        war = new War();
        save();
    }

    // ---- recording ----
    public void recordKill(String killer, String victim) {
        if (!war.active) return;
        boolean kOurs = isMember(killer);
        boolean vOurs = isMember(victim);
        if (!kOurs && !vOurs) return;

        KillEvent e = new KillEvent();
        e.time = System.currentTimeMillis();
        e.killer = kOurs ? members.get(killer.toLowerCase(Locale.ROOT)) : killer;
        e.victim = vOurs ? members.get(victim.toLowerCase(Locale.ROOT)) : victim;
        e.killerOurs = kOurs;
        e.victimOurs = vOurs;
        war.log.add(e);
        if (war.log.size() > MAX_LOG) war.log.remove(0);

        if (kOurs && !vOurs) {
            PlayerStats s = stats(e.killer);
            s.kills++;
            s.streak++;
            s.bestStreak = Math.max(s.bestStreak, s.streak);
        } else if (vOurs && !kOurs) {
            PlayerStats s = stats(e.victim);
            s.deaths++;
            s.streak = 0;
        } // both ours = friendly fire: logged, but doesn't count for the war
        dirty = true;
    }

    private PlayerStats stats(String name) {
        return war.players.computeIfAbsent(name.toLowerCase(Locale.ROOT), k -> {
            PlayerStats s = new PlayerStats();
            s.name = name;
            return s;
        });
    }

    // ---- queries ----
    public int totalKills() { return war.players.values().stream().mapToInt(s -> s.kills).sum(); }
    public int totalDeaths() { return war.players.values().stream().mapToInt(s -> s.deaths).sum(); }
    public int bestStreak() { return war.players.values().stream().mapToInt(s -> s.bestStreak).max().orElse(0); }

    /** Players with any war activity, best KDR first. */
    public List<PlayerStats> ranked() {
        List<PlayerStats> list = new ArrayList<>();
        for (PlayerStats s : war.players.values()) if (s.kills + s.deaths > 0) list.add(s);
        list.sort(Comparator.comparingDouble(PlayerStats::kdr).reversed()
                .thenComparing(Comparator.comparingInt((PlayerStats s) -> s.kills).reversed())
                .thenComparing(s -> s.name.toLowerCase(Locale.ROOT)));
        return list;
    }

    /** Best KDR players who reached the minimum number of kills. */
    public List<PlayerStats> bestPlayers(int n) {
        List<PlayerStats> out = new ArrayList<>();
        for (PlayerStats s : ranked()) {
            if (s.kills >= minKillsForBest) out.add(s);
            if (out.size() >= n) break;
        }
        return out;
    }
}
