package com.kdrwar;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class KdrCommands {
    private KdrCommands() {}

    static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommands.literal("kdr")
                .executes(c -> { KdrWarClient.requestOpenScreen(); return 1; })

                .then(ClientCommands.literal("war")
                        .then(ClientCommands.literal("start").executes(c -> warStart(c.getSource())))
                        .then(ClientCommands.literal("end").executes(c -> warEnd(c.getSource())))
                        .then(ClientCommands.literal("reset").executes(c -> warReset(c.getSource()))))

                .then(ClientCommands.literal("status").executes(c -> status(c.getSource())))

                .then(ClientCommands.literal("clan")
                        .then(ClientCommands.literal("set")
                                .then(ClientCommands.argument("name", StringArgumentType.word())
                                        .executes(c -> clanSet(c.getSource(), StringArgumentType.getString(c, "name")))))
                        .then(ClientCommands.literal("import").executes(c -> clanImport(c.getSource())))
                        .then(ClientCommands.literal("list").executes(c -> clanList(c.getSource())))
                        .then(ClientCommands.literal("add")
                                .then(ClientCommands.argument("nick", StringArgumentType.word())
                                        .executes(c -> memberAdd(c.getSource(), StringArgumentType.getString(c, "nick")))))
                        .then(ClientCommands.literal("remove")
                                .then(ClientCommands.argument("nick", StringArgumentType.word())
                                        .executes(c -> memberRemove(c.getSource(), StringArgumentType.getString(c, "nick"))))))

                .then(ClientCommands.literal("template")
                        .then(ClientCommands.literal("add")
                                .then(ClientCommands.argument("regex", StringArgumentType.greedyString())
                                        .executes(c -> templateAdd(c.getSource(), StringArgumentType.getString(c, "regex")))))
                        .then(ClientCommands.literal("list").executes(c -> templateList(c.getSource())))
                        .then(ClientCommands.literal("remove")
                                .then(ClientCommands.argument("index", IntegerArgumentType.integer(1))
                                        .executes(c -> templateRemove(c.getSource(), IntegerArgumentType.getInteger(c, "index"))))))

                .then(ClientCommands.literal("hud")
                        .then(ClientCommands.literal("on").executes(c -> hud(c.getSource(), true)))
                        .then(ClientCommands.literal("off").executes(c -> hud(c.getSource(), false)))
                        .then(ClientCommands.literal("pos")
                                .then(ClientCommands.argument("x", IntegerArgumentType.integer(0, 4000))
                                        .then(ClientCommands.argument("y", IntegerArgumentType.integer(0, 4000))
                                                .executes(c -> hudPos(c.getSource(),
                                                        IntegerArgumentType.getInteger(c, "x"),
                                                        IntegerArgumentType.getInteger(c, "y")))))))

                .then(ClientCommands.literal("minkills")
                        .then(ClientCommands.argument("n", IntegerArgumentType.integer(1, 100))
                                .executes(c -> minKills(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))

                .then(ClientCommands.literal("debug")
                        .then(ClientCommands.literal("on").executes(c -> debug(c.getSource(), true)))
                        .then(ClientCommands.literal("off").executes(c -> debug(c.getSource(), false)))));
    }

    // ---------------------------------------------------------------- helpers

    private static int ok(FabricClientCommandSource s, String text) {
        s.sendFeedback(Component.literal(text).withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int err(FabricClientCommandSource s, String text) {
        s.sendError(Component.literal(text));
        return 0;
    }

    // ---------------------------------------------------------------- war

    private static int warStart(FabricClientCommandSource s) {
        KdrData d = KdrData.get();
        if (d.members.isEmpty()) {
            s.sendFeedback(Component.literal("Warning: no clan members yet. Use /kdr clan import or /kdr clan add <nick>.")
                    .withStyle(ChatFormatting.YELLOW));
        }
        d.startWar();
        return ok(s, "War started. Stats were reset.");
    }

    private static int warEnd(FabricClientCommandSource s) {
        KdrData d = KdrData.get();
        if (!d.war.active) return err(s, "No war is running.");
        d.endWar();
        return ok(s, "War ended. Final: " + d.totalKills() + " kills, " + d.totalDeaths()
                + " deaths, KDR " + Fmt.kdr(d.totalKills(), d.totalDeaths()) + ".");
    }

    private static int warReset(FabricClientCommandSource s) {
        KdrData.get().resetWar();
        return ok(s, "War data cleared.");
    }

    private static int status(FabricClientCommandSource s) {
        KdrData d = KdrData.get();
        KdrData.War w = d.war;
        ok(s, "Clan: " + (d.clanName.isBlank() ? "(not set)" : d.clanName) + " | members: " + d.members.size());
        ok(s, "War: " + (w.active ? "ACTIVE " : (w.startMs > 0 ? "ENDED " : "NOT STARTED ")) + Fmt.duration(w.elapsedMs()));
        ok(s, "Kills " + d.totalKills() + " | Deaths " + d.totalDeaths() + " | KDR "
                + Fmt.kdr(d.totalKills(), d.totalDeaths()) + " | Best streak " + d.bestStreak());
        return 1;
    }

    // ---------------------------------------------------------------- clan

    private static int clanSet(FabricClientCommandSource s, String name) {
        KdrData d = KdrData.get();
        d.clanName = name;
        d.save();
        return ok(s, "Your clan is now '" + name + "'. Run /kdr clan import to load its members.");
    }

    private static int clanImport(FabricClientCommandSource s) {
        if (KdrData.get().clanName.isBlank()) return err(s, "Set your clan first: /kdr clan set <name>");
        if (ClanImporter.busy()) return err(s, "An import is already running.");
        ClanImporter.start(Minecraft.getInstance());
        return 1;
    }

    private static int clanList(FabricClientCommandSource s) {
        KdrData d = KdrData.get();
        if (d.members.isEmpty()) return err(s, "No members stored yet.");
        List<String> names = new ArrayList<>(d.members.values());
        String shown = String.join(", ", names.subList(0, Math.min(40, names.size())));
        return ok(s, d.members.size() + " members: " + shown + (names.size() > 40 ? ", ..." : ""));
    }

    private static int memberAdd(FabricClientCommandSource s, String nick) {
        KdrData d = KdrData.get();
        d.members.put(nick.toLowerCase(Locale.ROOT), nick);
        d.save();
        return ok(s, "Added " + nick + " (" + d.members.size() + " members).");
    }

    private static int memberRemove(FabricClientCommandSource s, String nick) {
        KdrData d = KdrData.get();
        if (d.members.remove(nick.toLowerCase(Locale.ROOT)) == null) return err(s, nick + " is not in the member list.");
        d.save();
        return ok(s, "Removed " + nick + " (" + d.members.size() + " members).");
    }

    // ---------------------------------------------------------------- templates

    private static int templateAdd(FabricClientCommandSource s, String regex) {
        String error = DeathParser.validate(regex);
        if (error != null) return err(s, error);
        KdrData d = KdrData.get();
        d.templates.add(regex);
        d.save();
        DeathParser.rebuild();
        return ok(s, "Template added (#" + d.templates.size() + ").");
    }

    private static int templateList(FabricClientCommandSource s) {
        KdrData d = KdrData.get();
        ok(s, "Built-in: " + DeathParser.DEFAULT_TEMPLATE);
        for (int i = 0; i < d.templates.size(); i++) ok(s, "#" + (i + 1) + ": " + d.templates.get(i));
        return 1;
    }

    private static int templateRemove(FabricClientCommandSource s, int index) {
        KdrData d = KdrData.get();
        if (index > d.templates.size()) return err(s, "No template with that number.");
        d.templates.remove(index - 1);
        d.save();
        DeathParser.rebuild();
        return ok(s, "Template removed.");
    }

    // ---------------------------------------------------------------- misc

    private static int hud(FabricClientCommandSource s, boolean on) {
        KdrData d = KdrData.get();
        d.hud = on;
        d.save();
        return ok(s, "HUD " + (on ? "enabled" : "disabled") + ".");
    }

    private static int hudPos(FabricClientCommandSource s, int x, int y) {
        KdrData d = KdrData.get();
        d.hudX = x;
        d.hudY = y;
        d.save();
        return ok(s, "HUD moved to " + x + ", " + y + ".");
    }

    private static int minKills(FabricClientCommandSource s, int n) {
        KdrData d = KdrData.get();
        d.minKillsForBest = n;
        d.save();
        return ok(s, "Best KDR list now needs at least " + n + " kills.");
    }

    private static int debug(FabricClientCommandSource s, boolean on) {
        KdrData.get().debug = on;
        return ok(s, "Debug " + (on ? "ON: raw game messages are echoed here and saved to config/kdrwar-debug.log; "
                + "the importer prints GUI slot dumps." : "OFF."));
    }
}
