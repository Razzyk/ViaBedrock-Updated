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
package net.raphimc.viabedrock.protocol.rewriter;

import net.raphimc.viabedrock.api.model.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Geyser registers custom blocks named after Java blocks that Bedrock cannot express: obsidian with Java's
 * mining time, mushroom blocks with independent faces, and test blocks. Their Java counterpart is exact.
 */
final class GeyserBuiltInBlocks {

    private static final String NAMESPACE = "geyser_custom";
    private static final Set<String> JAVA_BLOCKS = Set.of(
        "obsidian",
        "crying_obsidian",
        "brown_mushroom_block",
        "red_mushroom_block",
        "mushroom_stem",
        "test_block",
        "test_instance_block"
    );

    private GeyserBuiltInBlocks() {
    }

    static BlockState javaState(final BlockState bedrockState) {
        if (!NAMESPACE.equals(bedrockState.namespace()) || !JAVA_BLOCKS.contains(bedrockState.identifier())) {
            return null;
        }
        final Map<String, String> properties = new LinkedHashMap<>();
        for (final Map.Entry<String, String> property : bedrockState.properties().entrySet()) {
            final String name = property.getKey().substring(property.getKey().indexOf(':') + 1);
            // Geyser encodes boolean faces as bytes.
            final String value = switch (property.getValue()) {
                case "0" -> "false";
                case "1" -> "true";
                default -> property.getValue();
            };
            properties.put(name, value);
        }
        return new BlockState("minecraft", bedrockState.identifier(), properties);
    }

}
