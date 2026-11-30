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
package net.raphimc.viabedrock.protocol.model;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.nbt.tag.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Expands custom block trait and property permutations in Bedrock's native auxiliary-bit order. */
public final class CustomBlockStates {

    private CustomBlockStates() {
    }

    public static List<CompoundTag> expand(final CompoundTag definition) {
        final List<Map.Entry<String, List<Tag>>> domains = new ArrayList<>();
        final ListTag<CompoundTag> traits = definition.getListTag("traits", CompoundTag.class);
        if (traits != null) {
            final Map<String, List<Tag>> traitDomains = new LinkedHashMap<>();
            BlockTraitStates.appendAll(traits, traitDomains);
            traitDomains.forEach((name, values) -> domains.add(Map.entry(name, List.copyOf(values))));
        }

        final ListTag<CompoundTag> propertyDefinitions = definition.getListTag("properties", CompoundTag.class);
        if (propertyDefinitions != null) {
            for (final CompoundTag property : propertyDefinitions) {
                if (property.get("name") instanceof StringTag name && property.get("enum") instanceof ListTag<?> values) {
                    final List<Tag> domain = new ArrayList<>();
                    values.forEach(domain::add);
                    domains.add(Map.entry(name.getValue(), domain));
                }
            }
        }

        final List<Domain> compiled = new ArrayList<>(domains.size());
        int bits = 0;
        for (final Map.Entry<String, List<Tag>> domain : domains) {
            final int count = Math.max(1, domain.getValue().size());
            final int width = 32 - Integer.numberOfLeadingZeros(count - 1);
            final int shift = bits;
            bits += width;
            final int mask = ((0xFFFF << (16 - width)) & 0xFFFF) >>> (16 - bits);
            compiled.add(new Domain(domain.getKey(), domain.getValue(), count, shift, mask));
        }

        final List<CompoundTag> states = new ArrayList<>();
        final int capacity = 1 << Math.min(bits, 16);
        for (int auxiliary = 0; auxiliary < capacity; auxiliary++) {
            final CompoundTag properties = new CompoundTag();
            boolean valid = true;
            for (final Domain domain : compiled) {
                final int index = (auxiliary & domain.mask()) >>> domain.shift();
                if (auxiliary != 0 && index >= domain.count()) {
                    valid = false;
                    break;
                }
                if (!domain.values().isEmpty()) {
                    properties.put(domain.name(), domain.values().get(index).copy());
                }
            }
            if (valid) {
                states.add(properties);
            }
        }
        return List.copyOf(states);
    }

    private record Domain(String name, List<Tag> values, int count, int shift, int mask) {
    }

}
