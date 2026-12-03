package com.pureneko.sfmwv.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class DisplayNames {
    static String type(String id) {
        var key = Identifier.parse(id);
        return Component.translatableWithFallback(
                        "sfmwv.type." + key.toLanguageKey(), key.getPath().replace('_', ' '))
                .getString();
    }

    static String side(String side) {
        return Component.translatable("sfmwv.side." + side).getString();
    }
}
