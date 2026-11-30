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
package net.raphimc.viabedrock.protocol.packet;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockFace;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.api.model.entity.ClientPlayerEntity;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.Direction;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ComplexInventoryTransaction_Type;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.*;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.GameMode;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.InteractionHand;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.PlayerActionAction;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.EntityLink;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.model.inventory.BedrockInventoryTransaction;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryActionData;
import net.raphimc.viabedrock.protocol.model.inventory.InventorySource;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryTransactionData;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestSlotInfo;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.InventoryTransactionRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.List;
import java.util.logging.Level;

public final class InteractionPackets {

    public static boolean handlePlayerAction(final PacketWrapper wrapper, final PlayerActionAction action) {
        final InventoryTransactionRewriter transactionRewriter = wrapper.user().get(InventoryTransactionRewriter.class);
        final InventoryContainer inventory = wrapper.user().get(InventoryTracker.class).getInventoryContainer();

        if (action == PlayerActionAction.RELEASE_USE_ITEM) {
            final ClientPlayerEntity clientPlayer = wrapper.user().get(EntityTracker.class).getClientPlayer();
            clientPlayer.setUsingItem(false);
            if (clientPlayer.isShieldBlocking()) {
                clientPlayer.setShieldBlockingHand(null);
                return true;
            }
            final BedrockInventoryTransaction transaction = new BedrockInventoryTransaction(
                0,
                null,
                null,
                ComplexInventoryTransaction_Type.ItemReleaseTransaction,
                new InventoryTransactionData.ReleaseItemTransactionData(
                    ItemReleaseActionType.Release,
                    inventory.getSelectedHotbarSlot(),
                    inventory.getSelectedHotbarItem(),
                    clientPlayer.position(),
                    HandSlot.Mainhand
                )
            );
            final PacketWrapper transactionPacket = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper.user());
            transactionPacket.write(transactionRewriter.getInventoryTransactionType(), transaction);
            transactionPacket.sendToServer(BedrockProtocol.class);
            return true;
        }

        if (action == PlayerActionAction.SWAP_ITEM_WITH_OFFHAND) {
            swapMainhandWithOffhand(wrapper.user());
            return true;
        }

        if (action != PlayerActionAction.DROP_ITEM && action != PlayerActionAction.DROP_ALL_ITEMS) {
            return false;
        }

        final BedrockItem currentItem = inventory.getSelectedHotbarItem();
        if (currentItem.isEmpty()) {
            return true;
        }

        final BedrockItem droppedItem = currentItem.copy();
        if (action == PlayerActionAction.DROP_ITEM) {
            droppedItem.setAmount(1);
        }

        BedrockItem remainingItem = currentItem.copy();
        if (action == PlayerActionAction.DROP_ITEM && currentItem.amount() > 1) {
            remainingItem.setAmount(currentItem.amount() - 1);
        } else {
            remainingItem = BedrockItem.empty();
        }

        final BedrockInventoryTransaction transaction = new BedrockInventoryTransaction(
            0,
            null,
            List.of(
                new InventoryActionData(
                    new InventorySource(InventorySourceType.World_Interaction, ContainerID.CONTAINER_ID_NONE.getValue(), InventorySourceFlags.No_Flag),
                    0,
                    BedrockItem.empty(),
                    droppedItem
                ),
                new InventoryActionData(
                    new InventorySource(InventorySourceType.Container_Inventory, ContainerID.CONTAINER_ID_INVENTORY.getValue(), InventorySourceFlags.No_Flag),
                    inventory.getSelectedHotbarSlot(),
                    currentItem,
                    remainingItem
                )
            ),
            ComplexInventoryTransaction_Type.NormalTransaction,
            new InventoryTransactionData.NormalTransactionData()
        );
        final PacketWrapper transactionPacket = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper.user());
        transactionPacket.write(transactionRewriter.getInventoryTransactionType(), transaction);
        transactionPacket.sendToServer(BedrockProtocol.class);
        return true;
    }

    public static void sendUseItemOnBlock(final UserConnection user, final BlockPosition position, final int faceInt,
                                          final Position3f clickPosition, final boolean insideBlock) {
        final Direction direction = Direction.getFromVerticalId(faceInt);
        if (direction == null) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown block face id: " + faceInt);
            return;
        }
        final BlockFace face = direction.blockFace();
        final ClientPlayerEntity clientPlayer = user.get(EntityTracker.class).getClientPlayer();
        final InventoryTracker inventoryTracker = user.get(InventoryTracker.class);
        final ChunkTracker chunkTracker = user.get(ChunkTracker.class);
        final InventoryTransactionRewriter inventoryTransactionRewriter = user.get(InventoryTransactionRewriter.class);

        // The bedrock client will send a start item use on action to the server first.
        PlayerActionPacketFactory.sendBedrockPlayerAction(
            user,
            clientPlayer.runtimeId(),
            PlayerActionType.StartItemUseOn,
            position,
            insideBlock ? position : position.getRelative(face),
            faceInt
        );

        final PacketWrapper transactionPacket = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, user);
        final GameSessionStorage gameSession = user.get(GameSessionStorage.class);
        final BlockStateRewriter blockStateRewriter = user.get(BlockStateRewriter.class);
        final int clickedBlockRuntimeId = chunkTracker.getBlockState(position);
        final BedrockItem heldItem = inventoryTracker.getInventoryContainer().getSelectedHotbarItem();

        final List<InventoryActionData> actions;
        if (gameSession.isInventoryServerAuthoritative()
            || heldItem.isEmpty()
            || heldItem.blockRuntimeId() == 0
            || clientPlayer.javaGameMode() == GameMode.CREATIVE
            || (!clientPlayer.isSneaking() && blockStateRewriter.tag(clickedBlockRuntimeId) != null)) {
            actions = List.of();
        } else {
            BedrockItem predictedToItem = heldItem.copy();
            predictedToItem.setAmount(predictedToItem.amount() - 1);
            if (predictedToItem.amount() <= 0) {
                predictedToItem = BedrockItem.empty();
            }
            actions = List.of(
                new InventoryActionData(
                    new InventorySource(InventorySourceType.Container_Inventory, ContainerID.CONTAINER_ID_INVENTORY.getValue(), InventorySourceFlags.No_Flag),
                    inventoryTracker.getInventoryContainer().getSelectedHotbarSlot(),
                    heldItem,
                    predictedToItem
                )
            );
        }

        final BedrockInventoryTransaction inventoryTransaction = new BedrockInventoryTransaction(
            0, // legacy request id
            null,
            actions,
            ComplexInventoryTransaction_Type.ItemUseTransaction,
            new InventoryTransactionData.UseItemTransactionData(
                ItemUseActionType.Place,
                ItemUseTriggerType.Player_Input,
                position,
                faceInt,
                inventoryTracker.getInventoryContainer().getSelectedHotbarSlot(),
                HandSlot.Mainhand,
                heldItem,
                clientPlayer.position(),
                clickPosition,
                clickedBlockRuntimeId,
                ItemUsePredictedResult.Success,
                ItemUseClientCooldownState.Off
            )
        );
        transactionPacket.write(inventoryTransactionRewriter.getInventoryTransactionType(), inventoryTransaction);
        transactionPacket.sendToServer(BedrockProtocol.class);

        // Bedrock sends a stop item use on after the transaction packet
        PlayerActionPacketFactory.sendBedrockPlayerAction(
            user,
            clientPlayer.runtimeId(),
            PlayerActionType.StopItemUseOn,
            position,
            new BlockPosition(0, 0, 0),
            0
        );
    }

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientbound(ClientboundBedrockPackets.COMPLETED_USING_ITEM, null, wrapper -> {
            wrapper.cancel();
            wrapper.read(BedrockTypes.SHORT_LE); // item id
            wrapper.read(BedrockTypes.INT_LE); // item use method
            wrapper.user().get(EntityTracker.class).getClientPlayer().setUsingItem(false);
        });
        protocol.registerServerbound(ServerboundPackets26_3.USE_ITEM, ServerboundBedrockPackets.INVENTORY_TRANSACTION, wrapper -> {
            final EntityTracker entityTracker = wrapper.user().get(EntityTracker.class);
            final ClientPlayerEntity clientPlayer = entityTracker.getClientPlayer();
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final InventoryContainer inventoryContainer = inventoryTracker.getInventoryContainer();
            final InventoryTransactionRewriter inventoryTransactionRewriter = wrapper.user().get(InventoryTransactionRewriter.class);

            final int javaHand = wrapper.read(Types.VAR_INT); // hand
            final int sequence = wrapper.read(Types.VAR_INT); // sequence
            wrapper.read(Types.FLOAT); // yaw
            wrapper.read(Types.FLOAT); // pitch
            if (sequence > 0) {
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
            }

            if (javaHand < 0 || javaHand >= InteractionHand.values().length) {
                wrapper.cancel();
                return;
            }
            final InteractionHand hand = InteractionHand.values()[javaHand];
            final BedrockItem usedItem = hand == InteractionHand.OFF_HAND
                ? inventoryTracker.getOffhandContainer().getItem(0)
                : inventoryContainer.getSelectedHotbarItem();
            final String itemIdentifier = wrapper.user().get(ItemRewriter.class).getItems().inverse().get(usedItem.identifier());
            if (hand == InteractionHand.MAIN_HAND && !usedItem.isEmpty() && "minecraft:written_book".equals(itemIdentifier)) {
                wrapper.cancel();
                final PacketWrapper openBook = PacketWrapper.create(ClientboundPackets26_3.OPEN_BOOK, wrapper.user());
                openBook.write(Types.VAR_INT, javaHand);
                openBook.send(BedrockProtocol.class);
                return;
            }
            final BedrockInventoryTransaction inventoryTransaction = beginItemUse(clientPlayer, hand, inventoryContainer.getSelectedHotbarSlot(), usedItem, itemIdentifier);
            if (inventoryTransaction == null) {
                wrapper.cancel();
                if (hand == InteractionHand.OFF_HAND && !"minecraft:shield".equals(itemIdentifier)) {
                    PacketFactory.sendJavaContainerSetContent(wrapper.user(), inventoryContainer);
                }
                return;
            }

            clientPlayer.setUsingItem(true);
            clientPlayer.addAuthInputData(PlayerAuthInputData.StartUsingItem);
            wrapper.write(inventoryTransactionRewriter.getInventoryTransactionType(), inventoryTransaction);
        });

        protocol.registerServerbound(ServerboundPackets26_3.USE_ITEM_ON, null, wrapper -> {
            wrapper.cancel();

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);

            final int javaHand = wrapper.read(Types.VAR_INT); // hand
            final BlockPosition position = wrapper.read(Types.BLOCK_POSITION1_14); // block position
            final int faceInt = wrapper.read(Types.UNSIGNED_BYTE); // face
            final Position3f clickPosition = new Position3f(
                wrapper.read(Types.FLOAT), // x
                wrapper.read(Types.FLOAT), // y
                wrapper.read(Types.FLOAT)  // z
            );
            final boolean insideBlock = wrapper.read(Types.BOOLEAN); // inside block
            wrapper.read(Types.BOOLEAN); // world border, this doesn't exist on Bedrock.
            final int sequence = wrapper.read(Types.VAR_INT); // sequence

            final Direction direction = Direction.getFromVerticalId(faceInt);
            if (direction == null) {
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown block face id: " + faceInt);
                return;
            }
            final BlockFace face = direction.blockFace();

            if (javaHand < 0 || javaHand >= InteractionHand.values().length) {
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                return;
            }
            final InteractionHand hand = InteractionHand.values()[javaHand];
            if (hand == InteractionHand.OFF_HAND) {
                final BlockPosition placedPosition = insideBlock ? position : position.getRelative(face);
                PacketFactory.sendJavaBlockUpdate(wrapper.user(), position, chunkTracker.getJavaBlockState(position));
                if (!placedPosition.equals(position)) {
                    PacketFactory.sendJavaBlockUpdate(wrapper.user(), placedPosition, chunkTracker.getJavaBlockState(placedPosition));
                }
                PacketFactory.sendJavaContainerSetContent(wrapper.user(), inventoryTracker.getInventoryContainer());
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
                return;
            }

            final BedrockItem selected = inventoryTracker.getInventoryContainer().getSelectedHotbarItem();
            if (!selected.isEmpty() && selected.blockRuntimeId() != 0) {
                chunkTracker.trackBlockPrediction(sequence, position, insideBlock ? position : position.getRelative(face));
            } else {
                PacketFactory.sendJavaBlockChangedAck(wrapper.user(), sequence);
            }

            sendUseItemOnBlock(wrapper.user(), position, faceInt, clickPosition, insideBlock);
        });
        protocol.registerClientbound(ClientboundBedrockPackets.INVENTORY_TRANSACTION, null, wrapper -> {
            final InventoryTransactionRewriter inventoryTransactionRewriter = wrapper.user().get(InventoryTransactionRewriter.class);
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);

            wrapper.cancel();
            final BedrockInventoryTransaction inventoryTransaction = wrapper.read(inventoryTransactionRewriter.getInventoryTransactionType());

            if (inventoryTransaction.legacyRequestId() != 0) {
                // Ignore legacy inventory transactions for now
                return;
            }

            if (inventoryTransaction.actions() != null && !inventoryTransaction.actions().isEmpty()) {
                for (InventoryActionData action : inventoryTransaction.actions()) {
                    if (action.source().type() == InventorySourceType.Container_Inventory) {
                        final Container container = inventoryTracker.getContainerClientbound((byte) action.source().containerId(), null, null);

                        if (container != null) {
                            container.setItem(action.slot(), action.toItem());
                            PacketFactory.sendJavaContainerSetContent(wrapper.user(), container);
                        } else {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received inventory action for unknown container ID: " + action.source().containerId());
                        }
                    }
                }
            }

            switch (inventoryTransaction.transactionType()) {
                case NormalTransaction -> {
                    break; // Nothing to do here for now
                }
                default -> {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received unsupported inventory transaction type: " + inventoryTransaction.transactionType());
                }
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.SET_ENTITY_LINK, null, wrapper -> {
            wrapper.cancel();
            final EntityLink link = wrapper.read(BedrockTypes.ENTITY_LINK);
            applyEntityLink(wrapper.user(), link);
        });

    }

    public static void applyEntityLinks(final UserConnection user, final EntityLink[] links) {
        if (links == null) {
            return;
        }
        for (EntityLink link : links) {
            applyEntityLink(user, link);
        }
    }

    public static void applyEntityLink(final UserConnection user, final EntityLink link) {
        final EntityTracker entityTracker = user.get(EntityTracker.class);
        final Entity vehicle = entityTracker.getEntityByUid(link.fromEntityUniqueId());
        if (vehicle == null) {
            return;
        }
        final Entity passenger = entityTracker.getEntityByUid(link.toEntityUniqueId());
        final ClientPlayerEntity clientPlayer = entityTracker.getClientPlayer();

        switch (link.type()) {
            case Riding, Passenger -> {
                if (passenger == null) {
                    return;
                }
                if (link.type() == ActorLinkType.Riding) {
                    vehicle.addRider(passenger.uniqueId());
                } else {
                    vehicle.addPassenger(passenger.uniqueId());
                }
                passenger.setMountEntityRuntimeId(vehicle.runtimeId());
                passenger.setMountEntityUniqueId(vehicle.uniqueId());
                if (passenger == clientPlayer) {
                    clientPlayer.setRidingControllingSeat(link.type() == ActorLinkType.Riding);
                    clientPlayer.setRequestedDismount(false);
                }
                PlayerActionPacketFactory.sendJavaSetPassengers(user, vehicle);
            }
            case None -> {
                vehicle.removePassenger(link.toEntityUniqueId());
                if (passenger != null) {
                    passenger.setMountEntityRuntimeId(-1);
                    passenger.setMountEntityUniqueId(-1);
                }
                if (link.toEntityUniqueId() == clientPlayer.uniqueId()) {
                    clientPlayer.clearMount();
                }
                PlayerActionPacketFactory.sendJavaSetPassengers(user, vehicle);
            }
        }
    }

    private static void swapMainhandWithOffhand(final UserConnection user) {
        final InventoryTracker inventoryTracker = user.get(InventoryTracker.class);
        final InventoryRequestTracker requestTracker = user.get(InventoryRequestTracker.class);
        final InventoryContainer inventory = inventoryTracker.getInventoryContainer();
        final Container offhand = inventoryTracker.getOffhandContainer();
        final int hotbarSlot = inventory.getSelectedHotbarSlot();
        final BedrockItem mainItem = inventory.getItem(hotbarSlot);
        final BedrockItem offhandItem = offhand.getItem(0);
        if (mainItem.isEmpty() && offhandItem.isEmpty()) {
            return;
        }

        requestTracker.queueClick(() -> {
            final BedrockItem currentMain = inventory.getItem(hotbarSlot).copy();
            final BedrockItem currentOffhand = offhand.getItem(0).copy();
            if (currentMain.isEmpty() && currentOffhand.isEmpty()) {
                return;
            }
            final Container prevInventory = inventory.copy();
            final Container prevOffhand = offhand.copy();
            final Container prevCursor = inventoryTracker.getHudContainer().copy();
            final ItemStackRequestSlotInfo mainSlot = new ItemStackRequestSlotInfo(inventory.getFullContainerName(hotbarSlot), (byte) hotbarSlot, currentMain.netIdOrZero());
            final ItemStackRequestSlotInfo offhandSlot = new ItemStackRequestSlotInfo(offhand.getFullContainerName(0), (byte) 0, currentOffhand.netIdOrZero());
            final ItemStackRequestAction action;
            if (currentOffhand.isEmpty()) {
                action = new ItemStackRequestAction.PlaceAction(currentMain.amount(), mainSlot, offhandSlot);
            } else if (currentMain.isEmpty()) {
                action = new ItemStackRequestAction.PlaceAction(currentOffhand.amount(), offhandSlot, mainSlot);
            } else {
                action = new ItemStackRequestAction.SwapAction(mainSlot, offhandSlot);
            }
            inventory.setItem(hotbarSlot, currentOffhand);
            offhand.setItem(0, currentMain);
            final ItemStackRequestInfo request = new ItemStackRequestInfo(
                requestTracker.nextRequestId(),
                List.of(action),
                List.of(),
                TextProcessingEventOrigin.unknown
            );
            final InventoryRequestStorage prediction = new InventoryRequestStorage(request, 0, prevCursor, List.of(prevInventory, prevOffhand));
            if (user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
                requestTracker.addRequest(prediction);
                PlayerActionPacketFactory.sendBedrockInventoryRequest(user, new ItemStackRequestInfo[] {request});
            } else {
                requestTracker.sendLegacyTransaction(prediction);
            }
            inventoryTracker.resyncJavaInventory();
        });
    }

    static BedrockInventoryTransaction beginItemUse(final ClientPlayerEntity player, final InteractionHand hand, final int hotbarSlot, final BedrockItem item, final String identifier) {
        if (item.isEmpty()) {
            return null;
        }
        if ("minecraft:shield".equals(identifier)) {
            player.setShieldBlockingHand(hand);
            return null;
        }
        if (hand == InteractionHand.OFF_HAND) {
            return null;
        }
        player.setShieldBlockingHand(null);
        return new BedrockInventoryTransaction(
            0, // legacy request id
            null,
            null,
            ComplexInventoryTransaction_Type.ItemUseTransaction,
            new InventoryTransactionData.UseItemTransactionData(
                ItemUseActionType.Use,
                ItemUseTriggerType.Player_Input,
                new BlockPosition(0, 0, 0), // block position
                255, // block face
                hotbarSlot,
                HandSlot.Mainhand,
                item,
                player.position(),
                Position3f.ZERO, // click position
                0, // block runtime id
                ItemUsePredictedResult.Success,
                ItemUseClientCooldownState.Off
            )
        );
    }

    private InteractionPackets() {
    }

}
