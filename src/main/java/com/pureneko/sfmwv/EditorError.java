package com.pureneko.sfmwv;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/** Carries an error through server code without resolving it in the server language. */
public final class EditorError extends IllegalArgumentException {
    private static final String WIRE_PREFIX = "sfmwv:component:";
    private final Component text;

    EditorError(String key, Object... arguments) {
        this(message(key, arguments));
    }

    EditorError(Component text) {
        super(text.getString());
        this.text = text;
    }

    static Component message(String key, Object... arguments) {
        return Component.translatable("sfmwv.error." + key, arguments);
    }

    static Component describe(Throwable error, String fallback) {
        if (error instanceof EditorError editorError) return editorError.text;
        return error.getMessage() == null ? message(fallback) : Component.literal(error.getMessage());
    }

    static String encode(Component text) {
        return ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, text)
                .result()
                .map(json -> WIRE_PREFIX + json)
                .orElseGet(text::getString);
    }

    public static Component decode(String value) {
        if (!value.startsWith(WIRE_PREFIX)) return Component.literal(value);
        String json = value.substring(WIRE_PREFIX.length());
        try {
            return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                    .result()
                    .orElseGet(() -> message("invalid_edit"));
        } catch (com.google.gson.JsonParseException ignored) {
            return message("invalid_edit");
        }
    }
}
