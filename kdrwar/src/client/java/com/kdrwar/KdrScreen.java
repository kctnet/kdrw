package com.kdrwar;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Press K: war control, own clan, per-player war stats and the kill history. */
public class KdrScreen extends Screen {
    private enum Tab { PLAYERS, HISTORY }

    private static final int ROW = 12;
    private static final int WHITE = 0xFFFFFFFF, GRAY = 0xFFAAAAAA, GREEN = 0xFF55FF55,
            RED = 0xFFFF5555, ORANGE = 0xFFFFAA00;

    private Tab tab = Tab.PLAYERS;
    private int scroll;
    private boolean confirmReset;

    private EditBox clanBox;
    private Button warBtn, resetBtn;
    private int px, pw, listTop, listBottom;

    public KdrScreen() {
        super(Component.literal("Clan War"));
    }

    @Override
    protected void init() {
        pw = Math.min(this.width - 20, 520);
        px = (this.width - pw) / 2;
        listTop = 114;
        listBottom = this.height - 8;

        int gap = 4;
        int bw = (pw - gap * 4) / 5;
        int y = 22;
        KdrData d = KdrData.get();

        addRenderableWidget(Button.builder(Component.literal("Players"), b -> { tab = Tab.PLAYERS; scroll = 0; })
                .bounds(px, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Kill History"), b -> { tab = Tab.HISTORY; scroll = 0; })
                .bounds(px + (bw + gap), y, bw, 20).build());

        warBtn = Button.builder(Component.literal(d.war.active ? "End War" : "Start War"), b -> toggleWar())
                .bounds(px + 2 * (bw + gap), y, bw, 20).build();
        addRenderableWidget(warBtn);

        resetBtn = Button.builder(Component.literal("Reset War"), b -> resetWar())
                .bounds(px + 3 * (bw + gap), y, bw, 20).build();
        addRenderableWidget(resetBtn);

        addRenderableWidget(Button.builder(Component.literal("Import Members"), b -> importMembers())
                .bounds(px + 4 * (bw + gap), y, bw, 20).build());

        clanBox = new EditBox(this.font, px + 52, 47, 130, 18, Component.literal("My clan"));
        clanBox.setMaxLength(32);
        clanBox.setValue(d.clanName);
        addRenderableWidget(clanBox);
        addRenderableWidget(Button.builder(Component.literal("Set My Clan"), b -> setClan())
                .bounds(px + 186, 46, 80, 20).build());
    }

    // ------------------------------------------------------------------ actions

    private void toggleWar() {
        KdrData d = KdrData.get();
        if (d.war.active) {
            d.endWar();
            Chat.info("War ended.");
        } else {
            if (d.members.isEmpty()) Chat.warn("No clan members yet - set your clan and click Import Members.");
            d.startWar();
            Chat.info("War started. Stats were reset.");
        }
        warBtn.setMessage(Component.literal(d.war.active ? "End War" : "Start War"));
        scroll = 0;
    }

    private void resetWar() {
        if (!confirmReset) {
            confirmReset = true;
            resetBtn.setMessage(Component.literal("Click to confirm"));
            return;
        }
        confirmReset = false;
        KdrData.get().resetWar();
        resetBtn.setMessage(Component.literal("Reset War"));
        warBtn.setMessage(Component.literal("Start War"));
        scroll = 0;
    }

    private void setClan() {
        KdrData d = KdrData.get();
        d.clanName = clanBox.getValue().trim();
        d.save();
        Chat.info(d.clanName.isEmpty() ? "Clan cleared." : "Your clan is now '" + d.clanName + "'.");
    }

    private void importMembers() {
        setClan();
        KdrData d = KdrData.get();
        if (d.clanName.isBlank()) { Chat.error("Type your clan name first."); return; }
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(null);
        ClanImporter.start(mc);
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, this.width, this.height, 0xD0101018);
        super.extractRenderState(g, mouseX, mouseY, delta);

        KdrData d = KdrData.get();
        KdrData.War w = d.war;
        long elapsed = w.elapsedMs();
        int kills = d.totalKills();
        int deaths = d.totalDeaths();

        g.text(this.font, "Clan War  -  " + (d.clanName.isBlank() ? "(no clan set)" : d.clanName), px, 8, WHITE, true);
        g.text(this.font, "My clan:", px, 52, GRAY, false);

        String state = w.active ? "ACTIVE " + Fmt.duration(elapsed)
                : (w.startMs > 0 ? "ENDED " + Fmt.duration(elapsed) : "NOT STARTED");
        g.text(this.font, "War: " + state + "     Members: " + d.members.size(), px, 74, w.active ? GREEN : GRAY, false);

        double perMin = elapsed > 0 ? kills / (elapsed / 60000.0) : 0;
        g.text(this.font, String.format(Locale.ROOT, "Kills %d (%.1f/min)    Deaths %d    KDR %s    Best streak %d",
                kills, perMin, deaths, Fmt.kdr(kills, deaths), d.bestStreak()), px, 86, ORANGE, false);

        int visible = Math.max(1, (listBottom - listTop) / ROW);
        if (tab == Tab.PLAYERS) drawPlayers(g, d, visible);
        else drawHistory(g, d, visible);
    }

    private void drawPlayers(GuiGraphicsExtractor g, KdrData d, int visible) {
        int[] col = {6, pw - 240, pw - 190, pw - 140, pw - 85, pw - 40};
        String[] head = {"Player", "Kills", "Deaths", "KDR", "Streak", "Best"};
        for (int i = 0; i < head.length; i++) g.text(this.font, head[i], px + col[i], 100, GRAY, false);

        List<KdrData.PlayerStats> rows = d.ranked();
        if (rows.isEmpty()) {
            g.text(this.font, d.war.startMs == 0 ? "No war yet. Click Start War, then fight!"
                    : "No kills or deaths of your clan in this war yet.", px + 6, listTop + 4, GRAY, false);
            return;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));

        g.enableScissor(px, listTop, px + pw, listBottom);
        for (int i = scroll; i < rows.size() && i < scroll + visible + 1; i++) {
            KdrData.PlayerStats s = rows.get(i);
            int y = listTop + (i - scroll) * ROW;
            if (i % 2 == 0) g.fill(px, y - 1, px + pw, y + ROW - 1, 0x30FFFFFF);
            g.text(this.font, s.name, px + col[0], y, WHITE, false);
            g.text(this.font, String.valueOf(s.kills), px + col[1], y, GREEN, false);
            g.text(this.font, String.valueOf(s.deaths), px + col[2], y, RED, false);
            g.text(this.font, Fmt.kdr(s.kills, s.deaths), px + col[3], y, WHITE, false);
            g.text(this.font, String.valueOf(s.streak), px + col[4], y, ORANGE, false);
            g.text(this.font, String.valueOf(s.bestStreak), px + col[5], y, ORANGE, false);
        }
        g.disableScissor();
    }

    private void drawHistory(GuiGraphicsExtractor g, KdrData d, int visible) {
        g.text(this.font, "Kill history (newest first)", px + 6, 100, GRAY, false);

        List<KdrData.KillEvent> rows = new ArrayList<>(d.war.log);
        Collections.reverse(rows);
        if (rows.isEmpty()) {
            g.text(this.font, "Nothing yet. Kills involving your clan show up here during a war.",
                    px + 6, listTop + 4, GRAY, false);
            return;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));

        g.enableScissor(px, listTop, px + pw, listBottom);
        for (int i = scroll; i < rows.size() && i < scroll + visible + 1; i++) {
            KdrData.KillEvent e = rows.get(i);
            int y = listTop + (i - scroll) * ROW;
            if (i % 2 == 0) g.fill(px, y - 1, px + pw, y + ROW - 1, 0x30FFFFFF);

            String time = Fmt.clock(e.time - d.war.startMs);
            String text;
            int color;
            if (e.killerOurs && e.victimOurs) {
                text = e.killer + " killed " + e.victim + "  (friendly fire, not counted)";
                color = GRAY;
            } else if (e.killerOurs) {
                text = e.killer + " killed " + e.victim;
                color = GREEN;
            } else {
                text = e.killer + " killed " + e.victim;
                color = RED;
            }
            g.text(this.font, time, px + 6, y, GRAY, false);
            g.text(this.font, text, px + 50, y, color, false);
        }
        g.disableScissor();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll - (int) Math.signum(scrollY) * 3);
        return true;
    }
}
