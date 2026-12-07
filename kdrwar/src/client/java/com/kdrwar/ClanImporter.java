package com.kdrwar;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Imports the member list of your clan by walking the server GUIs:
 *   /guild info <clan>  ->  "Guild <clan>"  ->  click "Members"  ->  "<clan>'s Members"  ->  read heads, next page, ...
 * The nick of each member is the name of its player-head item (e.g. "● kotnet").
 */
public final class ClanImporter {
    private enum State { IDLE, WAIT_GUILD, WAIT_MEMBERS, WAIT_PAGE }

    private static final int TIMEOUT_TICKS = 120;   // 6 s without progress
    private static final int CLICK_DELAY_TICKS = 6; // pause after every click
    private static final int MAX_PAGES = 40;
    private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_.]{1,32}");

    private static State state = State.IDLE;
    private static AbstractContainerScreen<?> screen;
    private static int stateTicks, cooldown, stable, pages;
    private static String lastSig = "", prevPageSig = "";
    private static final Map<String, String> found = new LinkedHashMap<>();

    private ClanImporter() {}

    public static boolean busy() { return state != State.IDLE; }

    /** Called by the screen-init event for every container GUI. */
    public static void onContainerScreen(AbstractContainerScreen<?> s) {
        screen = s;
        lastSig = "";
        stable = 0;
    }

    public static void start(Minecraft mc) {
        KdrData d = KdrData.get();
        if (mc.player == null || d.clanName.isBlank() || busy()) return;
        found.clear();
        pages = 0;
        screen = null;
        enter(State.WAIT_GUILD);
        cooldown = 0;
        Chat.info("Importing members of '" + d.clanName + "'... don't touch anything for a few seconds.");
        mc.player.connection.sendCommand("guild info " + d.clanName);
    }

    public static void tick(Minecraft mc) {
        if (state == State.IDLE) return;
        if (mc.player == null) { reset(); return; }

        stateTicks++;
        if (cooldown > 0) { cooldown--; return; }

        if (stateTicks > TIMEOUT_TICKS) {
            if (state == State.WAIT_PAGE && !found.isEmpty()) finish(mc); // probably the last page
            else fail(mc, "Timed out waiting for the GUI.");
            return;
        }

        AbstractContainerScreen<?> s = screen;
        if (s == null || mc.player.containerMenu != s.getMenu()) return; // GUI not open (yet)

        // wait until the server has finished filling the GUI
        String sig = signature(s);
        if (sig.equals(lastSig)) stable++; else { stable = 0; lastSig = sig; }
        if (sig.isEmpty() || stable < 3) return;

        KdrData d = KdrData.get();
        String clan = d.clanName;
        String title = s.getTitle().getString().trim();
        boolean membersGui = titleStarts(title, clan + "'s Members");

        if (state == State.WAIT_GUILD) {
            if (membersGui) { state = State.WAIT_MEMBERS; return; }
            if (!titleStarts(title, "Guild " + clan)) return;
            int slot = findByName(s, "members");
            if (slot < 0) {
                dump(s);
                fail(mc, "Couldn't find the 'Members' button in the guild GUI.");
                return;
            }
            click(mc, s, slot);
            enter(State.WAIT_MEMBERS);
            return;
        }

        // WAIT_MEMBERS or WAIT_PAGE
        if (!membersGui) return;
        if (state == State.WAIT_PAGE && sig.equals(prevPageSig)) return; // page didn't change yet

        int added = scanPage(s);
        pages++;
        if (d.debug) dump(s);

        if (pages > 1 && added == 0) { finish(mc); return; }
        int next = findNext(s);
        if (next < 0 || pages >= MAX_PAGES) { finish(mc); return; }

        prevPageSig = sig;
        click(mc, s, next);
        enter(State.WAIT_PAGE);
    }

    // ------------------------------------------------------------------ steps

    private static void enter(State st) {
        state = st;
        stateTicks = 0;
        cooldown = CLICK_DELAY_TICKS;
        stable = 0;
        lastSig = "";
    }

    private static void finish(Minecraft mc) {
        closeContainer(mc);
        if (found.isEmpty()) {
            Chat.error("Import found no members. Run /kdr debug on and import again to see the GUI contents.");
        } else {
            KdrData d = KdrData.get();
            d.members = new TreeMap<>(found);
            d.save();
            Chat.info("Imported " + found.size() + " members of '" + d.clanName + "' (" + pages + " pages).");
        }
        reset();
    }

    private static void fail(Minecraft mc, String message) {
        closeContainer(mc);
        Chat.error("Import failed: " + message + " (Use /kdr debug on and retry to see what the GUI looks like.)");
        reset();
    }

    private static void reset() {
        state = State.IDLE;
        found.clear();
    }

    private static void closeContainer(Minecraft mc) {
        if (mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
    }

    // ------------------------------------------------------------------ GUI helpers

    private static void click(Minecraft mc, AbstractContainerScreen<?> s, int slotIndex) {
        mc.gameMode.handleContainerInput(s.getMenu().containerId, slotIndex, 0, ContainerInput.PICKUP, mc.player);
    }

    /** Number of slots that belong to the opened container (the last 36 are the player's inventory). */
    private static int topSize(AbstractContainerMenu m) { return Math.max(0, m.slots.size() - 36); }

    private static String signature(AbstractContainerScreen<?> s) {
        AbstractContainerMenu m = s.getMenu();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < topSize(m); i++) {
            ItemStack st = m.slots.get(i).getItem();
            if (!st.isEmpty()) sb.append(i).append(':').append(st.getHoverName().getString()).append('|');
        }
        return sb.toString();
    }

    private static boolean titleStarts(String title, String expected) {
        return title.toLowerCase(Locale.ROOT).startsWith(expected.toLowerCase(Locale.ROOT));
    }

    private static int findByName(AbstractContainerScreen<?> s, String name) {
        AbstractContainerMenu m = s.getMenu();
        int contains = -1;
        for (int i = 0; i < topSize(m); i++) {
            ItemStack st = m.slots.get(i).getItem();
            if (st.isEmpty()) continue;
            String n = st.getHoverName().getString().replaceAll("\u00a7.", "").trim().toLowerCase(Locale.ROOT);
            if (n.equals(name)) return i;
            if (contains < 0 && n.contains(name)) contains = i;
        }
        return contains;
    }

    /** The "next page" button: an item named "...next..." in the bottom row, or else an arrow item there. */
    private static int findNext(AbstractContainerScreen<?> s) {
        AbstractContainerMenu m = s.getMenu();
        int top = topSize(m);
        int arrow = -1;
        for (int i = Math.max(0, top - 9); i < top; i++) {
            ItemStack st = m.slots.get(i).getItem();
            if (st.isEmpty()) continue;
            String n = st.getHoverName().getString().toLowerCase(Locale.ROOT);
            if (n.contains("next")) return i;
            if (arrow < 0 && st.is(Items.ARROW)) arrow = i;
        }
        return arrow;
    }

    private static int scanPage(AbstractContainerScreen<?> s) {
        AbstractContainerMenu m = s.getMenu();
        int added = 0;
        for (int i = 0; i < topSize(m); i++) {
            ItemStack st = m.slots.get(i).getItem();
            if (st.isEmpty() || !st.is(Items.PLAYER_HEAD)) continue;
            String nick = parseNick(st.getHoverName().getString());
            if (nick == null) continue;
            if (found.putIfAbsent(nick.toLowerCase(Locale.ROOT), nick) == null) added++;
        }
        return added;
    }

    /** "● kotnet" -> "kotnet" */
    static String parseNick(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("\u00a7.", "").trim();
        s = s.replaceFirst("^[^A-Za-z0-9_.]+", ""); // status dot etc.
        int space = s.indexOf(' ');
        if (space > 0) s = s.substring(0, space);
        return NICK.matcher(s).matches() ? s : null;
    }

    private static void dump(AbstractContainerScreen<?> s) {
        AbstractContainerMenu m = s.getMenu();
        Chat.info("[debug] GUI '" + s.getTitle().getString() + "', " + topSize(m) + " slots");
        int heads = 0;
        for (int i = 0; i < topSize(m); i++) {
            ItemStack st = m.slots.get(i).getItem();
            if (st.isEmpty()) continue;
            if (st.is(Items.PLAYER_HEAD)) { heads++; continue; }
            Chat.info("[debug] slot " + i + ": " + BuiltInRegistries.ITEM.getKey(st.getItem())
                    + " x" + st.getCount() + " '" + st.getHoverName().getString() + "'");
        }
        Chat.info("[debug] player heads on this page: " + heads);
    }
}
