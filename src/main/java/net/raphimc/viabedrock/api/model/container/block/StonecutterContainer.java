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
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestSlotInfo;
import net.raphimc.viabedrock.protocol.model.recipe.ShapelessRecipe;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.*;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public class StonecutterContainer extends Container {

    private final List<CraftingDataStorage> currentRecipes = new ArrayList<>();
    private int selectedRecipe = 0;

    public StonecutterContainer(final UserConnection user, final byte containerId, final TextComponent title, final BlockPosition position) {
        super(user, containerId, ContainerType.STONECUTTER, title, position, 2, "stonecutter_block", "stonecutter");
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        return switch (slot) {
            case 3 -> new FullContainerName(ContainerEnumName.StonecutterInputContainer, null);
            case 50 -> new FullContainerName(ContainerEnumName.CreatedOutputContainer, null); //TODO: CreatedOutputContainer?
            default -> throw new IllegalArgumentException("Invalid slot for Stonecutter Container: " + slot);
        };
    }

    @Override
    public int javaSlot(final int slot) {
        return switch (slot) {
            case 3 -> 0;
            case 50 -> 1;
            default -> super.javaSlot(slot);
        };
    }

    @Override
    public int bedrockSlot(final int slot) {
        return switch (slot) {
            case 0 -> 3;
            case 1 -> 50;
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
        boolean result = false;
        if (javaSlot != 1) {
            result = super.handleClick(revision, javaSlot, button, action);
        }

        this.updateRecipeData(this.getItem(3));

        if (this.selectedRecipe < 0 || this.selectedRecipe >= this.currentRecipes.size()) {
            this.sendOutputSlot(BedrockItem.empty());
            return result;
        }

        final CraftingDataStorage craftingDataStorage = this.currentRecipes.get(this.selectedRecipe);
        BedrockItem resultItem = BedrockItem.empty();
        if (craftingDataStorage != null) {
            switch (craftingDataStorage.type()) {
                case SHAPELESS -> resultItem = ((ShapelessRecipe) craftingDataStorage.recipe()).getResults().get(0);
                default -> ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown recipe type for stonecutter: " + craftingDataStorage.type());
            }
        }

        this.setItem(50, resultItem);
        this.sendOutputSlot(resultItem);

        if (javaSlot != 1 || resultItem.isEmpty()) {
            return result;
        }
        if ((action != ContainerInput.PICKUP && action != ContainerInput.QUICK_MOVE)
            || !this.user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            return false;
        }

        final BedrockItem sourceItem = this.getItem(3);
        if (sourceItem.isEmpty()) {
            return false;
        }

        final InventoryTracker inventoryTracker = this.user.get(InventoryTracker.class);
        final InventoryRequestTracker inventoryRequestTracker = this.user.get(InventoryRequestTracker.class);
        final ItemRewriter itemRewriter = this.user.get(ItemRewriter.class);
        final Container cursor = inventoryTracker.getHudContainer();
        final Container playerInventory = inventoryTracker.getInventoryContainer();
        final int maxStackSize = itemRewriter.maxStackSize(resultItem);

        final List<Container> prevContainers = new ArrayList<>();
        prevContainers.add(this.copy());
        final Container prevPlayerInventory = playerInventory.copy();
        if (action == ContainerInput.QUICK_MOVE) {
            prevContainers.add(prevPlayerInventory);
        }
        final Container prevCursorContainer = cursor.copy();

        final int nextRequestId = inventoryRequestTracker.nextRequestId();
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final int craftCount;
        if (action == ContainerInput.PICKUP) {
            final BedrockItem held = cursor.getItem(0);
            if (!held.isEmpty() && (held.isDifferent(resultItem) || held.amount() + resultItem.amount() > maxStackSize)) {
                return false;
            }
            craftCount = 1;
            actions.add(new ItemStackRequestAction.CraftRecipeAction(craftingDataStorage.networkId(), 1));
            actions.add(new ItemStackRequestAction.ConsumeAction(
                    1,
                    new ItemStackRequestSlotInfo(this.getFullContainerName(3), (byte) 3, sourceItem.netIdOrZero())
            ));
            actions.add(new ItemStackRequestAction.TakeAction(
                    resultItem.amount(),
                    new ItemStackRequestSlotInfo(this.getFullContainerName(50), (byte) 50, nextRequestId),
                    new ItemStackRequestSlotInfo(cursor.getFullContainerName(0), (byte) 0, held.netIdOrZero())
            ));
            final BedrockItem combined = held.isEmpty() ? resultItem.copy() : held.copy();
            combined.setAmount(held.amount() + resultItem.amount());
            cursor.setItem(0, combined);
        } else {
            final int capacity = this.availableSpace(playerInventory, resultItem, maxStackSize);
            craftCount = Math.min(sourceItem.amount(), Math.min(capacity / resultItem.amount(), Math.max(1, maxStackSize / resultItem.amount())));
            if (craftCount <= 0) {
                return false;
            }
            actions.add(new ItemStackRequestAction.CraftRecipeAction(craftingDataStorage.networkId(), craftCount));
            actions.add(new ItemStackRequestAction.ConsumeAction(
                    craftCount,
                    new ItemStackRequestSlotInfo(this.getFullContainerName(3), (byte) 3, sourceItem.netIdOrZero())
            ));
            int remainingOutput = craftCount * resultItem.amount();
            for (boolean mergePass : new boolean[] {true, false}) {
                for (int slotIndex = 0; slotIndex < playerInventory.size() && remainingOutput > 0; slotIndex++) {
                    final BedrockItem current = playerInventory.getItem(slotIndex);
                    if (mergePass) {
                        if (current.isEmpty() || current.isDifferent(resultItem) || current.amount() >= maxStackSize) {
                            continue;
                        }
                    } else if (!current.isEmpty()) {
                        continue;
                    }
                    final int move = Math.min(remainingOutput, maxStackSize - current.amount());
                    if (move <= 0) {
                        continue;
                    }
                    actions.add(new ItemStackRequestAction.TakeAction(
                            move,
                            new ItemStackRequestSlotInfo(this.getFullContainerName(50), (byte) 50, nextRequestId),
                            new ItemStackRequestSlotInfo(playerInventory.getFullContainerName(slotIndex), (byte) slotIndex, current.netIdOrZero())
                    ));
                    final BedrockItem updated = current.isEmpty() ? resultItem.copy() : current.copy();
                    updated.setAmount(current.amount() + move);
                    playerInventory.setItem(slotIndex, updated);
                    remainingOutput -= move;
                }
            }
            if (remainingOutput > 0) {
                playerInventory.setItems(prevPlayerInventory.getItems());
                return false;
            }
        }

        final ItemStackRequestInfo request = new ItemStackRequestInfo(
                nextRequestId,
                actions,
                List.of(),
                TextProcessingEventOrigin.unknown
        );

        this.setItem(3, this.itemAfterRemovingAmount(sourceItem, craftCount));
        inventoryRequestTracker.addRequest(new InventoryRequestStorage(request, revision, prevCursorContainer, prevContainers));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(this.user, new ItemStackRequestInfo[] {request});

        this.updateRecipeData(this.getItem(3));
        inventoryTracker.resyncJavaInventory();
        return true;
    }

    private void sendOutputSlot(final BedrockItem resultItem) {
        final ItemRewriter itemRewriter = this.user.get(ItemRewriter.class);
        final PacketWrapper containerSlot = PacketWrapper.create(ClientboundPackets26_3.CONTAINER_SET_SLOT, this.user);
        containerSlot.write(Types.VAR_INT, (int) this.containerId());
        containerSlot.write(Types.VAR_INT, 0);
        containerSlot.write(Types.SHORT, (short) 1);
        containerSlot.write(VersionedTypes.V26_3.item, itemRewriter.javaItem(resultItem));
        containerSlot.send(BedrockProtocol.class);
    }

    private int availableSpace(final Container inventory, final BedrockItem item, final int maxStackSize) {
        int space = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            final BedrockItem current = inventory.getItem(slot);
            if (current.isEmpty()) {
                space += maxStackSize;
            } else if (!current.isDifferent(item) && current.amount() < maxStackSize) {
                space += maxStackSize - current.amount();
            }
        }
        return space;
    }

    @Override
    public boolean handleButtonClick(final int button) {
        if (!this.selectRecipe(button)) {
            return false;
        }
        final PacketWrapper packet = PacketWrapper.create(ServerboundBedrockPackets.STONECUTTER_SET_RECIPE, this.user);
        packet.write(Types.BYTE, this.containerId());
        packet.write(BedrockTypes.VAR_INT, button);
        packet.sendToServer(BedrockProtocol.class);
        return true;
    }

    public boolean selectRecipe(final int button) {
        this.updateRecipeData(this.getItem(3));
        if (button < 0 || button >= this.currentRecipes.size()) {
            return false;
        }

        this.selectedRecipe = button;
        final ItemRewriter itemRewriter = this.user.get(ItemRewriter.class);

        final CraftingDataStorage craftingDataStorage = this.currentRecipes.get(button);
        BedrockItem resultItem = BedrockItem.empty();
        if (craftingDataStorage != null) {
            // Valid recipe found, show output
            switch (craftingDataStorage.type()) {
                case SHAPELESS -> resultItem = ((ShapelessRecipe) craftingDataStorage.recipe()).getResults().get(0);
                default -> ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown recipe type for stonecutter: " + craftingDataStorage.type());
            }
        }

        final PacketWrapper containerSlot = PacketWrapper.create(ClientboundPackets26_3.CONTAINER_SET_SLOT, this.user);
        containerSlot.write(Types.VAR_INT, (int) this.containerId());
        containerSlot.write(Types.VAR_INT, 0); // Revision
        containerSlot.write(Types.SHORT, (short) 1); // Output slot
        containerSlot.write(VersionedTypes.V26_3.item, itemRewriter.javaItem(resultItem));
        containerSlot.send(BedrockProtocol.class);

        return true;
    }

    // TODO: Refactor to CraftingDataTracker
    private void updateRecipeData(final BedrockItem item) {
        final CraftingDataTracker craftingDataTracker = this.user.get(CraftingDataTracker.class);
        this.currentRecipes.clear();

        for (CraftingDataStorage craftingData : craftingDataTracker.getCraftingDataList()) {
            if (craftingData.recipe() == null || !craftingData.recipe().getRecipeTag().equals("stonecutter")) {
                continue;
            }

            switch (craftingData.type()) {
                case SHAPELESS -> {
                    final ShapelessRecipe recipe = (ShapelessRecipe) craftingData.recipe();
                    if (!recipe.getIngredients().isEmpty() && recipe.getIngredients().get(0).matchesItem(this.user, item)) {
                        this.currentRecipes.add(craftingData);
                    }
                }
                default -> ViaBedrock.getPlatform().getLogger().warning(
                        "Unknown recipe type for stonecutter: " + craftingData.type() + " in recipe " + craftingData.recipe().getUniqueId()
                );
            }
        }

        //TODO: update buttons
    }

}
