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

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;

import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomBlockTags;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestSlotInfo;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;

import java.util.ArrayList;
import java.util.List;

public class GrindstoneContainer extends Container {

    public GrindstoneContainer(final UserConnection user, final byte containerId, final TextComponent title, final BlockPosition position) {
        super(user, containerId, ContainerType.GRINDSTONE, title, position, 3, CustomBlockTags.GRINDSTONE);
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        return switch (slot) {
            case 16 -> new FullContainerName(ContainerEnumName.GrindstoneInputContainer, null);
            case 17 -> new FullContainerName(ContainerEnumName.GrindstoneAdditionalContainer, null);
            case 50 -> new FullContainerName(ContainerEnumName.CreatedOutputContainer, null);
            default -> throw new IllegalArgumentException("Invalid slot index: " + slot);
        };
    }

    @Override
    public int javaSlot(final int slot) {
        return switch (slot) {
            case 16 -> 0;
            case 17 -> 1;
            case 50 -> 2;
            default -> super.javaSlot(slot);
        };
    }

    @Override
    public int bedrockSlot(final int slot) {
        return switch (slot) {
            case 0 -> 16;
            case 1 -> 17;
            case 2 -> 50;
            default -> super.bedrockSlot(slot);
        };
    }

    @Override
    protected int storageSlot(final int bedrockSlot) {
        final int slot = this.javaSlot(bedrockSlot);
        return this.bedrockSlot(slot) == bedrockSlot ? slot : -1;
    }

    @Override
    public boolean handleClick(final int revision, final short javaSlot, final byte button, final ContainerInput action) {
        if (javaSlot != 2) {
            return super.handleClick(revision, javaSlot, button, action);
        }
        if (action != ContainerInput.PICKUP && action != ContainerInput.QUICK_MOVE) {
            return false;
        }

        final BedrockItem inputItem = this.getItem(16);
        final BedrockItem additionalItem = this.getItem(17);
        if (inputItem.isEmpty() && additionalItem.isEmpty()) {
            return false;
        }

        final InventoryTracker inventoryTracker = this.user.get(InventoryTracker.class);
        final InventoryRequestTracker inventoryRequestTracker = this.user.get(InventoryRequestTracker.class);
        final Container cursor = inventoryTracker.getHudContainer();
        final Container playerInventory = inventoryTracker.getInventoryContainer();
        final Container destination;
        final int destSlot;
        if (action == ContainerInput.QUICK_MOVE) {
            destination = playerInventory;
            destSlot = this.findEmptySlot(playerInventory);
            if (destSlot < 0) {
                return false;
            }
        } else {
            if (!cursor.getItem(0).isEmpty()) {
                return false;
            }
            destination = cursor;
            destSlot = 0;
        }

        final int requestId = inventoryRequestTracker.nextRequestId();
        final List<Container> prevContainers = new ArrayList<>();
        prevContainers.add(this.copy());
        if (destination == playerInventory) {
            prevContainers.add(playerInventory.copy());
        }
        final Container prevCursor = cursor.copy();

        final List<ItemStackRequestAction> actions = new ArrayList<>();
        actions.add(new ItemStackRequestAction.CraftGrindstoneAction(0, 1, 0));
        if (!inputItem.isEmpty()) {
            actions.add(new ItemStackRequestAction.ConsumeAction(1, new ItemStackRequestSlotInfo(
                    this.getFullContainerName(16), (byte) 16, inputItem.netIdOrZero()
            )));
        }
        if (!additionalItem.isEmpty()) {
            actions.add(new ItemStackRequestAction.ConsumeAction(1, new ItemStackRequestSlotInfo(
                    this.getFullContainerName(17), (byte) 17, additionalItem.netIdOrZero()
            )));
        }
        actions.add(new ItemStackRequestAction.TakeAction(1, new ItemStackRequestSlotInfo(
                new FullContainerName(ContainerEnumName.CreatedOutputContainer, null), (byte) 50, requestId
        ), new ItemStackRequestSlotInfo(
                destination.getFullContainerName(destSlot), (byte) destSlot, destination.getItem(destSlot).netIdOrZero()
        )));

        final BedrockItem preview = !inputItem.isEmpty() ? inputItem.copy() : additionalItem.copy();
        preview.setAmount(1);
        if (!inputItem.isEmpty()) {
            this.setItem(16, this.itemAfterRemovingAmount(inputItem, 1));
        }
        if (!additionalItem.isEmpty()) {
            this.setItem(17, this.itemAfterRemovingAmount(additionalItem, 1));
        }
        destination.setItem(destSlot, preview);

        final ItemStackRequestInfo request = new ItemStackRequestInfo(requestId, actions, List.of(), TextProcessingEventOrigin.unknown);
        inventoryRequestTracker.addRequest(new InventoryRequestStorage(request, revision, prevCursor, prevContainers));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(this.user, new ItemStackRequestInfo[] {request});
        inventoryTracker.resyncJavaInventory();
        return true;
    }

    private int findEmptySlot(final Container inventory) {
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

}
