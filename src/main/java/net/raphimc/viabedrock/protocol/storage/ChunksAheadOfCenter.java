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
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.minecraft.ChunkPosition;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Level chunks that arrived outside the load range before the next chunk center update.
 */
final class ChunksAheadOfCenter {

    static final int MAX_CHUNKS = 64;

    private final Map<Long, byte[]> packets = new LinkedHashMap<>();

    void keep(final int chunkX, final int chunkZ, final byte[] packet) {
        final long key = ChunkPosition.chunkKey(chunkX, chunkZ);
        this.packets.remove(key);
        this.packets.put(key, packet);
        final Iterator<Long> oldest = this.packets.keySet().iterator();
        while (this.packets.size() > MAX_CHUNKS) {
            oldest.next();
            oldest.remove();
        }
    }

    List<byte[]> takeLoadable(final LoadRange range) {
        final List<byte[]> loadable = new ArrayList<>();
        for (Map.Entry<Long, byte[]> entry : this.packets.entrySet()) {
            final ChunkPosition position = new ChunkPosition(entry.getKey());
            if (range.contains(position.chunkX(), position.chunkZ())) {
                loadable.add(entry.getValue());
            }
        }
        this.packets.clear();
        return loadable;
    }

    @FunctionalInterface
    interface LoadRange {

        boolean contains(final int chunkX, final int chunkZ);

    }

}
