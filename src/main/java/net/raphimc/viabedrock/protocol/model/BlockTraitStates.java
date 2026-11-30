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

import com.google.common.base.Ascii;
import com.viaversion.nbt.tag.ByteTag;
import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.nbt.tag.Tag;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Network trait state registration, in the native block's auxiliary-bit order. */
public final class BlockTraitStates {

    private BlockTraitStates() {
    }

    public static void appendAll(final Iterable<CompoundTag> traits, final Map<String, List<Tag>> properties) {
        final TraitTable table = new TraitTable();
        for (final CompoundTag trait : traits) {
            if (trait.get("name") instanceof StringTag name && known(Ascii.toLowerCase(name.getValue()))) {
                table.register(name.getValue(), trait);
            }
        }
        for (Entry entry = table.head.next; entry != table.head; entry = entry.next) {
            append(entry.trait, properties);
        }
    }

    private static boolean known(final String name) {
        return switch (name) {
            case "minecraft:connection", "minecraft:placement_direction", "minecraft:placement_position", "minecraft:multi_block" -> true;
            default -> false;
        };
    }

    public static void append(final CompoundTag trait, final Map<String, List<Tag>> properties) {
        if (!(trait.get("name") instanceof StringTag name)) {
            return;
        }
        // Reflected native trait lookup folds ASCII letters only. Keep the raw
        // name in appendAll's table: differently cased names are distinct entries.
        switch (Ascii.toLowerCase(name.getValue())) {
            case "minecraft:connection" -> {
                final Tag enabledStates = trait.get("enabled_states");
                if (enabledStates instanceof IntTag value) {
                    final int flags = value.asInt() & 0xFF;
                    if ((flags & 1) != 0) {
                        for (final String direction : new String[]{"north", "east", "south", "west"}) {
                            register(properties, "connection_" + direction, new ByteTag((byte) 0), new ByteTag((byte) 1));
                        }
                    }
                    if ((flags & 2) != 0) {
                        register(properties, "connection_up", new ByteTag((byte) 0), new ByteTag((byte) 1));
                        register(properties, "connection_down", new ByteTag((byte) 0), new ByteTag((byte) 1));
                    }
                } else if (enabledStates instanceof CompoundTag enabled
                    && (enabled(enabled, "minecraft:cardinal_connections") || enabled(enabled, "cardinal_connections"))) {
                    for (final String direction : new String[]{"north", "east", "south", "west"}) {
                        register(properties, "connection_" + direction, new ByteTag((byte) 0), new ByteTag((byte) 1));
                    }
                }
            }
            case "minecraft:placement_direction" -> {
                final CompoundTag enabled = trait.getCompoundTag("enabled_states");
                final boolean corner = enabled(enabled, "corner_and_cardinal_direction")
                    || enabled(enabled, "minecraft:corner_and_cardinal_direction");
                if (corner || enabled(enabled, "cardinal_direction") || enabled(enabled, "minecraft:cardinal_direction")) {
                    strings(properties, "cardinal_direction", "south", "west", "north", "east");
                }
                if (corner) {
                    strings(properties, "corner", "none", "inner_left", "inner_right", "outer_left", "outer_right");
                }
                if (enabled(enabled, "facing_direction") || enabled(enabled, "minecraft:facing_direction")) {
                    strings(properties, "facing_direction", "down", "up", "north", "south", "west", "east");
                }
                if (enabled(enabled, "sixteen_way_rotation") || enabled(enabled, "minecraft:sixteen_way_rotation")) {
                    integers(properties, "sixteen_way_rotation", 16);
                }
            }
            case "minecraft:placement_position" -> {
                final CompoundTag enabled = trait.getCompoundTag("enabled_states");
                if (enabled(enabled, "block_face") || enabled(enabled, "minecraft:block_face")) {
                    strings(properties, "block_face", "down", "up", "north", "south", "west", "east");
                }
                if (enabled(enabled, "vertical_half") || enabled(enabled, "minecraft:vertical_half")) {
                    strings(properties, "vertical_half", "bottom", "top");
                }
            }
            case "minecraft:multi_block" -> {
                final CompoundTag enabled = trait.getCompoundTag("enabled_states");
                if (enabled(enabled, "multi_block") || enabled(enabled, "minecraft:multi_block")) {
                    final int count = trait.get("part_count") instanceof ByteTag value ? value.asByte() & 0xFF : 0;
                    final Tag[] values = new Tag[Math.max(1, count)];
                    for (int i = 0; i < values.length; i++) {
                        values[i] = new IntTag(i < 4 ? i : 0);
                    }
                    register(properties, "multi_block_part", values);
                }
            }
            default -> {
            }
        }
    }

    private static boolean enabled(final CompoundTag states, final String name) {
        return states != null && states.get(name) instanceof ByteTag value && value.asByte() != 0;
    }

    private static void strings(final Map<String, List<Tag>> properties, final String name, final String... values) {
        final Tag[] tags = new Tag[values.length];
        for (int i = 0; i < values.length; i++) {
            tags[i] = new StringTag(values[i]);
        }
        register(properties, name, tags);
    }

    private static void integers(final Map<String, List<Tag>> properties, final String name, final int count) {
        final Tag[] tags = new Tag[count];
        for (int i = 0; i < count; i++) {
            tags[i] = new IntTag(i);
        }
        register(properties, name, tags);
    }

    private static void register(final Map<String, List<Tag>> properties, final String name, final Tag... values) {
        properties.putIfAbsent("minecraft:" + name, List.of(values));
    }

    private static final class Entry {

        private final String name;
        private final CompoundTag trait;
        private Entry next;
        private Entry prev;
        private Entry bucketNext;

        private Entry() {
            this.name = null;
            this.trait = null;
            this.next = this;
            this.prev = this;
        }

        private Entry(final String name, final CompoundTag trait) {
            this.name = name;
            this.trait = trait;
        }

    }

    private static final class TraitTable {

        private final Entry head = new Entry();
        private final Set<String> seen = new HashSet<>();
        private Entry[] buckets = new Entry[8];
        private int size;

        private void register(final String name, final CompoundTag trait) {
            if (!this.seen.add(name)) {
                return;
            }
            if ((this.size + 1) * 2 > this.buckets.length) {
                this.rehash(this.buckets.length * 2);
            }
            final Entry entry = new Entry(name, trait);
            entry.prev = this.head.prev;
            entry.next = this.head;
            this.head.prev.next = entry;
            this.head.prev = entry;
            this.insert(entry);
            this.size++;
        }

        private void insert(final Entry entry) {
            final int index = bucket(entry.name, this.buckets.length);
            entry.bucketNext = this.buckets[index];
            this.buckets[index] = entry;
        }

        private void rehash(final int capacity) {
            this.buckets = new Entry[capacity];
            for (Entry entry = this.head.next; entry != this.head; entry = entry.next) {
                this.insert(entry);
            }
        }

        private static int bucket(final String name, final int capacity) {
            long hash = 0xCBF29CE484222325L;
            for (final byte b : name.getBytes(StandardCharsets.UTF_8)) {
                hash ^= b & 0xFFL;
                hash *= 0x100000001B3L;
            }
            return (int) (hash & (capacity - 1L));
        }

    }

}
