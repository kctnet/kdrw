package com.kdrwar;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public class KdrWarClient implements ClientModInitializer {
    public static final String MOD_ID = "kdrwar";

    private static KeyMapping openKey;
    private static boolean openScreenRequested;
    private static int saveTimer;

    @Override
    public void onInitializeClient() {
        KdrData.load();
        DeathParser.rebuild();

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        openKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.kdrwar.open", InputConstants.Type.KEYSYM, InputConstants.KEY_K, category));

        // Death messages arrive as system ("game") messages. Player chat is NOT listened to on purpose,
        // so players can't fake kills by typing a death message.
        ClientReceiveMessageEvents.GAME.register(KdrWarClient::onGameMessage);

        ClientTickEvents.END_CLIENT_TICK.register(KdrWarClient::onTick);

        // Used by the member importer to know which container GUI is currently open.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> acs) ClanImporter.onContainerScreen(acs);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> KdrCommands.register(dispatcher));

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "hud"), KdrHud::render);

        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> KdrData.get().save());
    }

    /** Opening a screen straight from a command would be undone when the chat screen closes, so do it next tick. */
    public static void requestOpenScreen() { openScreenRequested = true; }

    private static void onGameMessage(Component message, boolean overlay) {
        if (overlay) return;
        String raw = message.getString();
        KdrData data = KdrData.get();

        DeathParser.Result r = DeathParser.parse(raw);
        if (data.debug) {
            String line = DeathParser.normalize(raw);
            writeDebug(line + (r == null ? "" : "   -> killer=" + r.killer() + " victim=" + r.victim()));
            Chat.info("[debug] " + line + (r == null ? "" : "  => KILL " + r.killer() + " > " + r.victim()));
        }
        if (r != null) data.recordKill(r.killer(), r.victim());
    }

    private static void writeDebug(String line) {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("kdrwar-debug.log");
        try {
            Files.writeString(p, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    private static void onTick(Minecraft mc) {
        if (mc.player == null) return;

        while (openKey.consumeClick()) openScreenRequested = true;
        if (openScreenRequested) {
            openScreenRequested = false;
            if (!ClanImporter.busy()) mc.gui.setScreen(new KdrScreen());
        }

        ClanImporter.tick(mc);

        if (++saveTimer >= 200) {
            saveTimer = 0;
            KdrData.get().saveIfDirty();
        }
    }
}
