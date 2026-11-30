/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2025 RK_01/RaphiMC and contributors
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
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;

import java.util.ArrayList;
import java.util.List;

public class AnvilContainer extends Container {

    private String renameText = "";

    public AnvilContainer(final UserConnection user, final byte containerId, final TextComponent title, final BlockPosition position) {
        super(user, containerId, ContainerType.ANVIL, title, position, 3, CustomBlockTags.ANVIL);
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        return switch (slot) {
            case 1 -> new FullContainerName(ContainerEnumName.AnvilInputContainer, null);
            case 2 -> new FullContainerName(ContainerEnumName.AnvilMaterialContainer, null);
            case 50 -> new FullContainerName(ContainerEnumName.CreatedOutputContainer, null);
            default -> throw new IllegalArgumentException("Invalid slot for Anvil Container: " + slot);
        };
    }

    @Override
    public int javaSlot(final int slot) {
        return switch (slot) {
            case 1 -> 0;
            case 2 -> 1;
            case 50 -> 2;
            default -> super.javaSlot(slot);
        };
    }

    @Override
    public int bedrockSlot(final int slot) {
        return switch (slot) {
            case 0 -> 1;
            case 1 -> 2;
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
        if ((action != ContainerInput.PICKUP && action != ContainerInput.QUICK_MOVE)
            || !this.user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            return false;
        }

        final BedrockItem inputItem = this.getItem(1);
        final BedrockItem materialItem = this.getItem(2);
        if (inputItem.isEmpty()) {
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
        final Container prevCursorContainer = cursor.copy();

        final List<String> filterStrings = new ArrayList<>();
        TextProcessingEventOrigin origin = TextProcessingEventOrigin.unknown;
        final int filterIndex;
        if (!this.renameText.isEmpty()) {
            filterStrings.add(this.renameText);
            origin = TextProcessingEventOrigin.AnvilText;
            filterIndex = 0;
        } else {
            filterIndex = -1;
        }

        final List<ItemStackRequestAction> actions = new ArrayList<>();
        actions.add(new ItemStackRequestAction.CraftRecipeOptionalAction(0, filterIndex));
        actions.add(new ItemStackRequestAction.ConsumeAction(inputItem.amount(), new ItemStackRequestSlotInfo(
                new FullContainerName(ContainerEnumName.AnvilInputContainer, null),
                (byte) 1,
                inputItem.netIdOrZero()
        )));
        if (!materialItem.isEmpty()) {
            actions.add(new ItemStackRequestAction.ConsumeAction(1, new ItemStackRequestSlotInfo(
                    new FullContainerName(ContainerEnumName.AnvilMaterialContainer, null),
                    (byte) 2,
                    materialItem.netIdOrZero()
            )));
        }
        actions.add(new ItemStackRequestAction.TakeAction(inputItem.amount(), new ItemStackRequestSlotInfo(
                new FullContainerName(ContainerEnumName.CreatedOutputContainer, null),
                (byte) 50,
                requestId
        ), new ItemStackRequestSlotInfo(
                destination.getFullContainerName(destSlot),
                (byte) destSlot,
                destination.getItem(destSlot).netIdOrZero()
        )));

        final ItemStackRequestInfo request = new ItemStackRequestInfo(
                requestId,
                actions,
                filterStrings,
                origin
        );

        final BedrockItem resultItem = inputItem.copy();
        this.setItem(1, BedrockItem.empty());
        if (!materialItem.isEmpty()) {
            this.setItem(2, this.itemAfterRemovingAmount(materialItem, 1));
        }
        this.setItem(50, BedrockItem.empty());
        destination.setItem(destSlot, resultItem);

        inventoryRequestTracker.addRequest(new InventoryRequestStorage(request, revision, prevCursorContainer, prevContainers));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(this.user, new ItemStackRequestInfo[]{request});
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

    public String getRenameText() {
        return this.renameText;
    }

    public void setRenameText(final String renameText) {
        this.renameText = renameText == null ? "" : renameText;
    }

}
