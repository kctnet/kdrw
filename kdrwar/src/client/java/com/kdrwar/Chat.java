package com.kdrwar;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Local-only chat messages (they never go through the game-message event, so they can't be counted as kills). */
final class Chat {
    private Chat() {}

    static void info(String text) { send(text, ChatFormatting.GREEN); }
    static void warn(String text) { send(text, ChatFormatting.YELLOW); }
    static void error(String text) { send(text, ChatFormatting.RED); }

    private static void send(String text, ChatFormatting color) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.sendSystemMessage(
                Component.literal("[KDR] ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(text).withStyle(color)));
    }
}
