package com.pureneko.sfmwv.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class DisplayNames {
    static String ui(String key, Object... arguments) {
        return Component.translatable("sfmwv." + key, arguments).getString();
    }

    static String type(String id) {
        var key = ResourceLocation.parse(id);
        return Component.translatableWithFallback(
                        "sfmwv.type." + key.toLanguageKey(), key.getPath().replace('_', ' '))
                .getString();
    }

    static String side(String side) {
        return Component.translatable("sfmwv.side." + side).getString();
    }
}
