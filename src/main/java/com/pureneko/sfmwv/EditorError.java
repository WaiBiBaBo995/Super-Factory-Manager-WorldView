package com.pureneko.sfmwv;

import net.minecraft.network.chat.Component;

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
        return WIRE_PREFIX + Component.Serializer.toJson(text);
    }

    public static Component decode(String value) {
        if (!value.startsWith(WIRE_PREFIX)) return Component.literal(value);
        String json = value.substring(WIRE_PREFIX.length());
        try {
            Component text = Component.Serializer.fromJson(json);
            return text == null ? message("invalid_edit") : text;
        } catch (com.google.gson.JsonParseException ignored) {
            return message("invalid_edit");
        }
    }
}
