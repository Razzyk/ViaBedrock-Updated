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

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntArrayTag;
import com.viaversion.nbt.tag.LongArrayTag;

import java.util.BitSet;

public final class BlockLightData {

    static final int DOWN = 0;
    static final int UP = 1;
    static final int NORTH = 2;
    static final int SOUTH = 3;
    static final int WEST = 4;
    static final int EAST = 5;

    private final int[] states;
    private final int[] faces;
    private final int shapeCount;
    private final BitSet occlusion;

    public BlockLightData(final CompoundTag tag, final int stateCount) {
        this.states = ((IntArrayTag) tag.get("states")).getValue();
        this.faces = ((IntArrayTag) tag.get("faces")).getValue();
        this.shapeCount = tag.getInt("shape_count");
        this.occlusion = BitSet.valueOf(((LongArrayTag) tag.get("occlusion")).getValue());
        if (this.states.length != stateCount) {
            throw new IllegalStateException("Block light data does not match the Java block state registry");
        }
    }

    public int traits(final int javaState) {
        return javaState >= 0 && javaState < this.states.length ? this.states[javaState] : 15;
    }

    static int dampening(final int traits) {
        return traits & 15;
    }

    static int emission(final int traits) {
        return (traits >>> 4) & 15;
    }

    boolean occludes(final int from, final int to, final int direction) {
        if (((from | to) >>> 8) == 0) {
            return false;
        }
        final int fromFace = this.faces[(from >>> 8) * 6 + direction];
        final int toFace = this.faces[(to >>> 8) * 6 + (direction ^ 1)];
        return this.occlusion.get(fromFace * this.shapeCount + toFace);
    }

}
