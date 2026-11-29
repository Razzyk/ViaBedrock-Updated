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
package net.raphimc.viabedrock.api.chunk.light;

import com.viaversion.viaversion.api.minecraft.chunks.ChunkSectionLight;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.libs.fastutil.ints.IntArrayList;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Calculates light for a chunk using the neighboring blocks within propagation distance. */
public final class ChunkLighting {

    public static final int BORDER = 15;
    public static final int WIDTH = 16 + 2 * BORDER;
    private static final int PLANE = WIDTH * WIDTH;
    private static final byte[] FULL_LIGHT = new byte[ChunkSectionLight.LIGHT_LENGTH];

    static {
        Arrays.fill(FULL_LIGHT, (byte) 0xFF);
    }

    private final BlockLightData data;
    private final int height;
    private final boolean hasSkylight;
    private final int[] traits;
    private final byte[] blockLight;
    private final byte[] skyLight;
    private final int[] skyFloor = new int[PLANE];
    private final IntArrayList pending = new IntArrayList();

    public ChunkLighting(final BlockLightData data, final int height, final boolean hasSkylight) {
        this.data = data;
        this.height = height;
        this.hasSkylight = hasSkylight;
        this.traits = new int[PLANE * height];
        this.blockLight = new byte[this.traits.length];
        this.skyLight = hasSkylight ? new byte[this.traits.length] : null;
    }

    public void reset() {
        Arrays.fill(this.traits, this.data.traits(-1));
    }

    public void fillRow(final int x, final int y, final int z, final int length, final int traits) {
        final int first = y * PLANE + z * WIDTH + x;
        Arrays.fill(this.traits, first, first + length, traits);
    }

    public void setBlock(final int x, final int y, final int z, final int traits) {
        this.traits[y * PLANE + z * WIDTH + x] = traits;
    }

    public void write(final PacketWrapper packet) {
        this.calculateBlockLight();
        if (this.hasSkylight) {
            this.calculateSkylight();
        }
        final Layer sky = this.pack(this.skyLight, this.hasSkylight);
        final Layer block = this.pack(this.blockLight, false);
        packet.write(Types.BIT_SET, sky.present());
        packet.write(Types.BIT_SET, block.present());
        packet.write(Types.BIT_SET, sky.empty());
        packet.write(Types.BIT_SET, block.empty());
        writeArrays(packet, sky.sections());
        writeArrays(packet, block.sections());
    }

    private void calculateBlockLight() {
        for (int i = 0; i < this.traits.length; i++) {
            final int emission = BlockLightData.emission(this.traits[i]);
            this.blockLight[i] = (byte) emission;
            if (emission > 1) {
                this.pending.add(i);
            }
        }
        this.propagate(this.blockLight);
    }

    private void calculateSkylight() {
        Arrays.fill(this.skyLight, (byte) 0);
        for (int column = 0; column < PLANE; column++) {
            int floor = this.height;
            int above = 0;
            for (int y = this.height - 1; y >= 0; y--) {
                final int index = y * PLANE + column;
                final int current = this.traits[index];
                if (BlockLightData.dampening(current) != 0 || this.data.occludes(above, current, BlockLightData.DOWN)) {
                    break;
                }
                this.skyLight[index] = 15;
                floor = y;
                above = current;
            }
            this.skyFloor[column] = floor;
        }

        for (int column = 0; column < PLANE; column++) {
            final int floor = this.skyFloor[column];
            if (floor > 0 && floor < this.height) {
                final int index = floor * PLANE + column;
                this.spread(this.skyLight, index, index - PLANE, BlockLightData.DOWN);
            }
            final int x = column % WIDTH;
            final int z = column / WIDTH;
            if (x > 0) {
                this.seedSkylight(column, column - 1, BlockLightData.WEST);
            }
            if (x < WIDTH - 1) {
                this.seedSkylight(column, column + 1, BlockLightData.EAST);
            }
            if (z > 0) {
                this.seedSkylight(column, column - WIDTH, BlockLightData.NORTH);
            }
            if (z < WIDTH - 1) {
                this.seedSkylight(column, column + WIDTH, BlockLightData.SOUTH);
            }
        }
        this.propagate(this.skyLight);
    }

    private void seedSkylight(final int from, final int to, final int direction) {
        for (int y = this.skyFloor[from]; y < this.skyFloor[to]; y++) {
            this.spread(this.skyLight, y * PLANE + from, y * PLANE + to, direction);
        }
    }

    private void propagate(final byte[] light) {
        for (int head = 0; head < this.pending.size(); head++) {
            final int index = this.pending.getInt(head);
            final int x = index % WIDTH;
            final int z = index / WIDTH % WIDTH;
            if (x > 0) {
                this.spread(light, index, index - 1, BlockLightData.WEST);
            }
            if (x < WIDTH - 1) {
                this.spread(light, index, index + 1, BlockLightData.EAST);
            }
            if (z > 0) {
                this.spread(light, index, index - WIDTH, BlockLightData.NORTH);
            }
            if (z < WIDTH - 1) {
                this.spread(light, index, index + WIDTH, BlockLightData.SOUTH);
            }
            if (index >= PLANE) {
                this.spread(light, index, index - PLANE, BlockLightData.DOWN);
            }
            if (index + PLANE < light.length) {
                this.spread(light, index, index + PLANE, BlockLightData.UP);
            }
        }
        this.pending.clear();
    }

    private void spread(final byte[] light, final int from, final int to, final int direction) {
        final int remaining = light[from] - Math.max(1, BlockLightData.dampening(this.traits[to]));
        if (remaining > light[to] && !this.data.occludes(this.traits[from], this.traits[to], direction)) {
            light[to] = (byte) remaining;
            if (remaining > 1) {
                this.pending.add(to);
            }
        }
    }

    private Layer pack(final byte[] light, final boolean fullSkyAbove) {
        final int sectionCount = this.height >> 4;
        final BitSet present = new BitSet(sectionCount + 2);
        final BitSet empty = new BitSet(sectionCount + 2);
        final List<byte[]> sections = new ArrayList<>();
        empty.set(0, sectionCount + 2);
        if (light != null) {
            for (int section = 0; section < sectionCount; section++) {
                final byte[] packed = new byte[ChunkSectionLight.LIGHT_LENGTH];
                boolean nonzero = false;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        final int from = (section * 16 + y) * PLANE + (z + BORDER) * WIDTH + BORDER;
                        final int to = (y * 16 + z) * 8;
                        for (int pair = 0; pair < 8; pair++) {
                            final byte value = (byte) (light[from + 2 * pair] | (light[from + 2 * pair + 1] << 4));
                            packed[to + pair] = value;
                            nonzero |= value != 0;
                        }
                    }
                }
                if (nonzero) {
                    empty.clear(section + 1);
                    present.set(section + 1);
                    sections.add(packed);
                }
            }
        }
        if (fullSkyAbove) {
            empty.clear(sectionCount + 1);
            present.set(sectionCount + 1);
            sections.add(FULL_LIGHT);
        }
        return new Layer(present, empty, sections);
    }

    private static void writeArrays(final PacketWrapper packet, final List<byte[]> sections) {
        packet.write(Types.VAR_INT, sections.size());
        for (byte[] section : sections) {
            packet.write(Types.BYTE_ARRAY_PRIMITIVE, section);
        }
    }

    private record Layer(BitSet present, BitSet empty, List<byte[]> sections) {
    }

}
