package com.kdrwar;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

final class KdrHud {
    private KdrHud() {}

    static void render(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        KdrData d = KdrData.get();
        if (!d.hud || mc.player == null) return;

        Font f = mc.font;
        KdrData.War w = d.war;
        int x = d.hudX;
        int y = d.hudY;
        int lh = f.lineHeight + 2;

        String status;
        if (w.active) status = "WAR ACTIVE  " + Fmt.duration(w.elapsedMs());
        else if (w.startMs > 0) status = "WAR ENDED  " + Fmt.duration(w.elapsedMs());
        else status = "NO WAR (press K)";
        g.text(f, status, x, y, w.active ? 0xFF55FF55 : 0xFFAAAAAA, true);
        y += lh;

        if (w.startMs == 0) return;

        int k = d.totalKills();
        int de = d.totalDeaths();
        g.text(f, "Kills " + k + "  Deaths " + de + "  KDR " + Fmt.kdr(k, de), x, y, 0xFFFFFFFF, true);
        y += lh;

        List<KdrData.PlayerStats> best = d.bestPlayers(3);
        if (!best.isEmpty()) {
            g.text(f, "Best KDR (min " + d.minKillsForBest + " kills)", x, y, 0xFFFFAA00, true);
            y += lh;
            for (int i = 0; i < best.size(); i++) {
                KdrData.PlayerStats s = best.get(i);
                g.text(f, (i + 1) + ". " + s.name + "  " + Fmt.kdr(s.kills, s.deaths)
                        + " (" + s.kills + "-" + s.deaths + ")", x, y, 0xFFFFFFFF, true);
                y += lh;
            }
        }
    }
}
