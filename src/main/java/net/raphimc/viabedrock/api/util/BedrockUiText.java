/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.api.util;

import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.libs.gson.JsonParser;
import com.viaversion.viaversion.libs.gson.JsonPrimitive;

import java.util.List;
import java.util.regex.Pattern;

public final class BedrockUiText {

    private static final Pattern TITLE_PREFIX = Pattern.compile("^cc_custom\\*[a-z0-9_]+\\s*");
    private static final Pattern CARD_HEADER = Pattern.compile("^(?:cc|c)_card[^\\r\\n]*?textures/ui/[a-z0-9_/.-]+?_gameicon(?:\\.png)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern CARD_SPACING = Pattern.compile("[\\p{Co}`´ˋˊ~·⋯_]{4,}");
    private static final Pattern FORM_SPACING = Pattern.compile("[ \\p{Cc}\\p{Cf}\\p{Co}\\p{Zl}\\p{Zp}]+");

    public static String containerTitle(final String title) {
        final var marker = TITLE_PREFIX.matcher(title);
        if (!marker.find()) {
            return title;
        }
        final String caption = title.substring(marker.end()).strip();
        return caption.isEmpty() ? "Menu" : caption;
    }

    public static String chatCard(final String message) {
        final var header = CARD_HEADER.matcher(message);
        if (!header.find()) {
            return message;
        }
        return CARD_SPACING.matcher(message.substring(header.end())).replaceAll(" ").stripLeading();
    }

    public static String formLabel(final String label) {
        return FORM_SPACING.matcher(label).replaceAll(" ").strip();
    }

    public static String formCaptions(final String data) {
        final JsonObject form = JsonParser.parseString(data).getAsJsonObject();
        captions(form, List.of("title", "content", "button1", "button2"));
        for (String key : List.of("content", "buttons", "elements")) {
            if (form.get(key) instanceof JsonArray entries) {
                for (JsonElement entry : entries) {
                    if (entry instanceof JsonObject element) {
                        captions(element, List.of("text", "label", "placeholder", "default"));
                        for (String options : List.of("options", "steps")) {
                            if (element.get(options) instanceof JsonArray values) {
                                for (int i = 0; i < values.size(); i++) {
                                    values.set(i, caption(values.get(i)));
                                }
                            }
                        }
                    }
                }
            }
        }
        return form.toString();
    }

    private static void captions(final JsonObject object, final List<String> keys) {
        for (String key : keys) {
            if (object.has(key)) {
                object.add(key, caption(object.get(key)));
            }
        }
    }

    private static JsonElement caption(final JsonElement value) {
        return value instanceof JsonObject object && object.has("rawtext") ? new JsonPrimitive(value.toString()) : value;
    }

    private BedrockUiText() {
    }

}
