/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2026 RK_01/RaphiMC and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package net.raphimc.viabedrock.api.resourcepack.definition;

import net.lenni0451.mcstructs_bedrock.text.utils.BedrockTranslator;
import net.lenni0451.mcstructs_bedrock.text.serializer.BedrockComponentSerializer;
import net.lenni0451.mcstructs_bedrock.text.components.TranslationBedrockComponent;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.logging.Level;

// https://wiki.bedrock.dev/concepts/text-and-translations.html
public class TextDefinitions {

    private final Map<String, String> translations;

    public TextDefinitions(final ResourcePackStorage resourcePackStorage) {
        this.translations = new HashMap<>();
        for (ResourcePack pack : resourcePackStorage.getPackStackBottomToTop()) {
            if (pack.content().contains("texts/en_US.lang")) {
                try {
                    this.translations.putAll(pack.content().getLang("texts/en_US.lang"));
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to parse texts/en_US.lang in pack " + pack.key(), e);
                }
            }
        }
    }

    public String translate(final String text, final Object... args) {
        return BedrockTranslator.translate(text, this.lookup(), args);
    }

    public String translateDisplayText(final String text) {
        final String trimmed = text.stripLeading();
        if (trimmed.startsWith("{") && trimmed.contains("\"rawtext\"")) {
            try {
                final var root = BedrockComponentSerializer.deserializeReader(trimmed);
                root.forEach(component -> {
                    if (component instanceof TranslationBedrockComponent translation) {
                        translation.setTranslator(this.lookup());
                    }
                });
                return root.asString();
            } catch (final RuntimeException ignored) {
                // A literal or malformed label can still be displayed as text.
            }
        }
        return this.translate(text);
    }

    public String get(final String key) {
        return this.translations.getOrDefault(key, key);
    }

    public Function<String, String> lookup() {
        return this::get;
    }

}
