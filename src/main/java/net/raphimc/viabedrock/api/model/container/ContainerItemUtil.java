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
package net.raphimc.viabedrock.api.model.container;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.viaversion.api.connection.UserConnection;

import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;

public final class ContainerItemUtil {

    private ContainerItemUtil() {
    }

    public static BedrockItem bedrockItemStack(final UserConnection user, final CompoundTag bedrockTag) {
        if (bedrockTag == null) {
            return BedrockItem.empty();
        }
        final String bedrockId = bedrockTag.getString("Name");
        if (bedrockId == null || bedrockId.isEmpty()) {
            return BedrockItem.empty();
        }
        final ItemRewriter itemRewriter = user.get(ItemRewriter.class);
        final Integer id = itemRewriter.getItems().get(bedrockId);
        if (id == null) {
            return BedrockItem.empty();
        }
        final byte amount = bedrockTag.getByte("Count", (byte) 0);
        if (amount <= 0) {
            return BedrockItem.empty();
        }
        final short damage = bedrockTag.getShort("Damage", (short) 0);
        final CompoundTag itemTag = bedrockTag.getCompoundTag("tag");
        final CompoundTag blockTag = bedrockTag.getCompoundTag("Block");
        int blockRuntimeId = 0;
        if (blockTag != null) {
            final BlockStateRewriter blocks = user.get(BlockStateRewriter.class);
            if (blocks != null) {
                blockRuntimeId = Math.max(0, blocks.bedrockId(blockTag));
            }
        }
        final String[] canPlace = readStringArray(bedrockTag.getListTag("CanPlaceOn", StringTag.class));
        final String[] canBreak = readStringArray(bedrockTag.getListTag("CanDestroy", StringTag.class));
        return new BedrockItem(
                id,
                damage,
                amount,
                itemTag != null ? itemTag.copy() : null,
                canPlace,
                canBreak,
                0L,
                blockRuntimeId,
                null
        );
    }

    private static String[] readStringArray(final ListTag<StringTag> list) {
        if (list == null || list.isEmpty()) {
            return new String[0];
        }
        final String[] values = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            values[i] = list.get(i).getValue();
        }
        return values;
    }

}
