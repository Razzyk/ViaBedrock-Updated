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
package net.raphimc.viabedrock.api.model.container.player;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.viaversion.api.connection.UserConnection;

import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerID;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.Enchant_Type;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.GameMode;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;

import java.util.Locale;

public class ArmorContainer extends InventorySubContainer {

    public ArmorContainer(final UserConnection user) {
        super(user, (byte) ContainerID.CONTAINER_ID_ARMOR.getValue(), ContainerType.ARMOR, 4);
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        return new FullContainerName(ContainerEnumName.ArmorContainer, null);
    }

    @Override
    protected int maxStackSize(final int slot, final BedrockItem item) {
        return 1;
    }

    @Override
    public boolean canPlaceItem(final int slot, final BedrockItem item, final int amount) {
        if (!super.canPlaceItem(slot, item, amount)) {
            return false;
        }
        if (item.isEmpty()) {
            return !this.getItem(slot).isEmpty() || amount <= 1;
        }
        if (amount != 1) {
            return false;
        }
        final String identifier = this.user.get(ItemRewriter.class).getItems().inverse().get(item.identifier());
        if (identifier == null) {
            return false;
        }
        final String name = identifier.startsWith("minecraft:") ? identifier.substring("minecraft:".length()).toLowerCase(Locale.ROOT) : identifier.toLowerCase(Locale.ROOT);
        return switch (slot) {
            case 0 -> name.endsWith("_helmet") || name.endsWith("_skull") || name.endsWith("_head") || name.equals("carved_pumpkin");
            case 1 -> name.endsWith("_chestplate") || name.equals("elytra");
            case 2 -> name.endsWith("_leggings");
            case 3 -> name.endsWith("_boots");
            default -> false;
        };
    }

    @Override
    public boolean canTakeItem(final int slot, final int amount) {
        if (!super.canTakeItem(slot, amount)) {
            return false;
        }
        final BedrockItem item = this.getItem(slot);
        final EntityTracker entities = this.user.get(EntityTracker.class);
        if (entities != null && entities.getClientPlayer() != null && entities.getClientPlayer().javaGameMode() == GameMode.CREATIVE) {
            return true;
        }
        return !hasCurseOfBinding(item);
    }

    private static boolean hasCurseOfBinding(final BedrockItem item) {
        if (item == null || item.isEmpty() || item.tag() == null) {
            return false;
        }
        final ListTag<CompoundTag> enchants = item.tag().getListTag("ench", CompoundTag.class);
        if (enchants == null) {
            return false;
        }
        for (CompoundTag enchant : enchants) {
            if (enchant.getShort("id") == Enchant_Type.CurseOfBinding.getValue() && enchant.getShort("lvl") > 0) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int javaSlot(final int slot) {
        return 5 + slot;
    }

    @Override
    public int bedrockSlot(final int slot) {
        return slot - 5;
    }

}
