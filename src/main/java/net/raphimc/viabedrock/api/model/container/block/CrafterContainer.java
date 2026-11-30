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
package net.raphimc.viabedrock.api.model.container.block;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.NumberTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;

import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.protocol.BedrockProtocol;

import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomBlockTags;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;

public class CrafterContainer extends Container {

    public CrafterContainer(final UserConnection user, final byte containerId, final TextComponent title, final BlockPosition position) {
        super(user, containerId, ContainerType.CRAFTER, title, position, 9, CustomBlockTags.CRAFTER);

        final boolean[] disabledSlots = this.getCrafterMetadata();
        for (short i = 0; i < 9; i++) {
            final boolean disabled = disabledSlots[i];

            final PacketWrapper setData = PacketWrapper.create(ClientboundPackets26_3.CONTAINER_SET_DATA, user);
            setData.write(Types.VAR_INT, (int) this.javaContainerId());
            setData.write(Types.SHORT, i);
            setData.write(Types.SHORT, (short) (disabled ? 1 : 0));
            setData.scheduleSend(BedrockProtocol.class);
        }
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        return new FullContainerName(ContainerEnumName.CrafterLevelEntityContainer, null);
    }

    @Override
    public boolean handleClick(final int revision, final short javaSlot, final byte button, final ContainerInput action) {
        if (javaSlot == 45) {
            return true;
        }
        if (javaSlot >= 0 && javaSlot <= 8 && action == ContainerInput.PICKUP
            && this.getItem(javaSlot).isEmpty()
            && this.user.get(InventoryTracker.class).getHudContainer().getItem(0).isEmpty()) {
            // Clicking an empty crafter slot with an empty cursor toggles its disabled state via CONTAINER_SLOT_STATE_CHANGED.
            return true;
        }
        return super.handleClick(revision, javaSlot, button, action);
    }

    private boolean[] getCrafterMetadata() {
        if (this.position == null) {
            return new boolean[9];
        }
        final ChunkTracker ct = this.user.get(ChunkTracker.class);
        final BedrockBlockEntity blockEntity = ct != null ? ct.getBlockEntity(this.position) : null;
        final CompoundTag tag = blockEntity != null ? blockEntity.tag() : null;
        if (tag == null || !(tag.get("disabled_slots") instanceof NumberTag maskTag)) {
            return new boolean[9];
        }

        final boolean[] disabledSlots = new boolean[9];
        final int mask = maskTag.asInt();
        for (int i = 0; i < 9; i++) {
            disabledSlots[i] = (mask & (1 << i)) != 0;
        }

        return disabledSlots;
    }

}
