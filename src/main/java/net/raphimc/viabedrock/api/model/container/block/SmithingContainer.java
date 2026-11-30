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

import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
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
import net.raphimc.viabedrock.protocol.model.recipe.RecipeType;
import net.raphimc.viabedrock.protocol.model.recipe.SmithingRecipe;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.*;

import java.util.ArrayList;
import java.util.List;

public class SmithingContainer extends Container {

    public static final int RESULT_SLOT = 50;
    public static final int INPUT_SLOT = 51;
    public static final int MATERIAL_SLOT = 52;
    public static final int TEMPLATE_SLOT = 53;

    public SmithingContainer(final UserConnection user, final byte containerId, final TextComponent title, final BlockPosition position) {
        super(user, containerId, ContainerType.SMITHING_TABLE, title, position, 4, CustomBlockTags.SMITHING_TABLE);
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        return switch (slot) {
            case TEMPLATE_SLOT -> new FullContainerName(ContainerEnumName.SmithingTableTemplateContainer, null);
            case INPUT_SLOT -> new FullContainerName(ContainerEnumName.SmithingTableInputContainer, null);
            case MATERIAL_SLOT -> new FullContainerName(ContainerEnumName.SmithingTableMaterialContainer, null);
            case RESULT_SLOT -> new FullContainerName(ContainerEnumName.CreatedOutputContainer, null);
            default -> throw new IllegalArgumentException("Invalid slot for Smithing Container: " + slot);
        };
    }

    @Override
    public int javaSlot(final int slot) {
        return switch (slot) {
            case TEMPLATE_SLOT -> 0;
            case INPUT_SLOT -> 1;
            case MATERIAL_SLOT -> 2;
            case RESULT_SLOT -> 3;
            default -> super.javaSlot(slot);
        };
    }

    @Override
    public int bedrockSlot(final int slot) {
        return switch (slot) {
            case 0 -> TEMPLATE_SLOT;
            case 1 -> INPUT_SLOT;
            case 2 -> MATERIAL_SLOT;
            case 3 -> RESULT_SLOT;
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
        if (javaSlot != 3) {
            result = super.handleClick(revision, javaSlot, button, action);
        }

        final CraftingDataTracker tracker = this.user.get(CraftingDataTracker.class);
        final CraftingDataStorage craftingDataStorage = tracker.getRecipeData(this, "smithing_table");
        final BedrockItem resultItem = this.resolveResultItem(craftingDataStorage);
        this.setItem(RESULT_SLOT, resultItem);
        this.sendOutputSlot(revision, resultItem);

        if (craftingDataStorage == null || javaSlot != 3) {
            return result;
        }
        if ((action != ContainerInput.PICKUP && action != ContainerInput.QUICK_MOVE)
            || !this.user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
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

        final List<Container> prevContainers = new ArrayList<>();
        prevContainers.add(this.copy());
        if (destination == playerInventory) {
            prevContainers.add(playerInventory.copy());
        }
        final Container prevCursorContainer = cursor.copy();

        final List<ItemStackRequestAction> actions = new ArrayList<>();
        actions.add(new ItemStackRequestAction.CraftRecipeAction(craftingDataStorage.networkId(), 1));
        actions.add(new ItemStackRequestAction.ConsumeAction(
                1,
                new ItemStackRequestSlotInfo(
                        this.getFullContainerName(TEMPLATE_SLOT),
                        (byte) TEMPLATE_SLOT,
                        this.getItem(TEMPLATE_SLOT).netIdOrZero()
                )
        ));
        actions.add(new ItemStackRequestAction.ConsumeAction(
                1,
                new ItemStackRequestSlotInfo(
                        this.getFullContainerName(INPUT_SLOT),
                        (byte) INPUT_SLOT,
                        this.getItem(INPUT_SLOT).netIdOrZero()
                )
        ));
        actions.add(new ItemStackRequestAction.ConsumeAction(
                1,
                new ItemStackRequestSlotInfo(
                        this.getFullContainerName(MATERIAL_SLOT),
                        (byte) MATERIAL_SLOT,
                        this.getItem(MATERIAL_SLOT).netIdOrZero()
                )
        ));

        final int nextRequestId = inventoryRequestTracker.nextRequestId();
        actions.add(
                new ItemStackRequestAction.TakeAction(
                        resultItem.amount(),
                        new ItemStackRequestSlotInfo(
                                new FullContainerName(ContainerEnumName.CreatedOutputContainer, null),
                                (byte) RESULT_SLOT,
                                nextRequestId
                        ),
                        new ItemStackRequestSlotInfo(
                                destination.getFullContainerName(destSlot),
                                (byte) destSlot,
                                destination.getItem(destSlot).netIdOrZero()
                        )
                )
        );

        final ItemStackRequestInfo request = new ItemStackRequestInfo(
                nextRequestId,
                actions,
                List.of(),
                TextProcessingEventOrigin.unknown
        );

        destination.setItem(destSlot, resultItem.copy());
        this.setItem(TEMPLATE_SLOT, this.itemAfterRemovingAmount(this.getItem(TEMPLATE_SLOT), 1));
        this.setItem(INPUT_SLOT, this.itemAfterRemovingAmount(this.getItem(INPUT_SLOT), 1));
        this.setItem(MATERIAL_SLOT, this.itemAfterRemovingAmount(this.getItem(MATERIAL_SLOT), 1));

        final BedrockItem nextPreview = this.resolveResultItem(tracker.getRecipeData(this, "smithing_table"));
        this.setItem(RESULT_SLOT, nextPreview);

        inventoryRequestTracker.addRequest(new InventoryRequestStorage(request, revision, prevCursorContainer, prevContainers));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(this.user, new ItemStackRequestInfo[]{request});

        inventoryTracker.resyncJavaInventory();
        return true;
    }

    private BedrockItem resolveResultItem(final CraftingDataStorage craftingDataStorage) {
        if (craftingDataStorage == null || !(craftingDataStorage.recipe() instanceof SmithingRecipe smithingRecipe)) {
            return BedrockItem.empty();
        }
        if (craftingDataStorage.type() == RecipeType.SMITHING_TRANSFORM && !smithingRecipe.getResult().isEmpty()) {
            return smithingRecipe.getResult().copy();
        }
        final BedrockItem base = this.getItem(INPUT_SLOT);
        if (!base.isEmpty()) {
            final BedrockItem trimmed = base.copy();
            trimmed.setAmount(1);
            return trimmed;
        }
        return BedrockItem.empty();
    }

    private void sendOutputSlot(final int revision, final BedrockItem resultItem) {
        final ItemRewriter itemRewriter = this.user.get(ItemRewriter.class);
        final PacketWrapper containerSlot = PacketWrapper.create(ClientboundPackets26_3.CONTAINER_SET_SLOT, this.user);
        containerSlot.write(Types.VAR_INT, (int) this.containerId());
        containerSlot.write(Types.VAR_INT, revision);
        containerSlot.write(Types.SHORT, (short) 3);
        containerSlot.write(VersionedTypes.V26_3.item, itemRewriter.javaItem(resultItem));
        containerSlot.send(BedrockProtocol.class);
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
