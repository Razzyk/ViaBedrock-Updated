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

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.api.model.container.ContainerItemUtil;
import net.raphimc.viabedrock.api.model.container.CraftingGrid;
import net.raphimc.viabedrock.api.model.container.block.*;
import net.raphimc.viabedrock.api.model.container.entity.MerchantContainer;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.api.util.TextUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ComplexInventoryTransaction_Type;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.*;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.GameMode;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.*;
import net.raphimc.viabedrock.protocol.model.recipe.*;
import net.raphimc.viabedrock.protocol.rewriter.InventoryTransactionRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.*;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import net.raphimc.viabedrock.protocol.types.InventoryTypes;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;

public final class InventoryRequestPackets {

    public static void register(final BedrockProtocol protocol) {
        protocol.registerServerbound(ServerboundPackets26_3.CONTAINER_BUTTON_CLICK, null, wrapper -> {
            wrapper.cancel();
            final int containerId = wrapper.read(Types.VAR_INT); // container id
            final int button = wrapper.read(Types.VAR_INT); // button

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            if (inventoryTracker.getPendingCloseContainer() != null) {
                wrapper.cancel();
                return;
            }
            final Container container = inventoryTracker.getContainerServerbound((byte) containerId);
            if (container == null) {
                wrapper.cancel();
                return;
            }
            wrapper.user().get(InventoryRequestTracker.class).queueClick(() -> {
                if (inventoryTracker.getContainerServerbound((byte) containerId) == container
                    && !container.handleButtonClick(button)) {
                    inventoryTracker.resyncJavaInventory();
                }
            });
        });
        protocol.registerServerbound(ServerboundPackets26_3.SET_BEACON, null, wrapper -> {
            wrapper.cancel();

            final int primaryPower = wrapper.read(Types.BOOLEAN) ? wrapper.read(Types.VAR_INT) : -1;
            final int secondaryPower = wrapper.read(Types.BOOLEAN) ? wrapper.read(Types.VAR_INT) : -1;

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            if (inventoryTracker.isContainerOpen() && inventoryTracker.getCurrentContainer() instanceof BeaconContainer beaconContainer) {
                wrapper.user().get(InventoryRequestTracker.class).queueClick(() -> {
                    if (inventoryTracker.getCurrentContainer() == beaconContainer) {
                        beaconContainer.updateEffects(primaryPower, secondaryPower);
                    }
                });
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.RENAME_ITEM, null, wrapper -> {
            wrapper.cancel();
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final String newName = wrapper.read(Types.STRING);

            if (inventoryTracker.isContainerOpen()) {
                if (inventoryTracker.getCurrentContainer() instanceof AnvilContainer anvilContainer) {
                    anvilContainer.setRenameText(newName);
                } else if (inventoryTracker.getCurrentContainer() instanceof CartographyContainer cartographyContainer) {
                    cartographyContainer.setRenameText(newName);
                }
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.BUNDLE_ITEM_SELECTED, null, wrapper -> {
            wrapper.cancel();
            final int slot = wrapper.read(Types.VAR_INT);
            final int selectedItem = wrapper.read(Types.VAR_INT);
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final Container screen = inventoryTracker.getCurrentContainer() != null
                ? inventoryTracker.getCurrentContainer() : inventoryTracker.getInventoryContainer();
            if (inventoryTracker.getPendingCloseContainer() != null || slot < 0 || slot > Short.MAX_VALUE || selectedItem < -1) {
                return;
            }
            wrapper.user().get(InventoryRequestTracker.class).queueClick(() ->
                screen.selectBundleItem((short) slot, selectedItem)
            );
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UPDATE_TRADE, ClientboundPackets26_3.OPEN_SCREEN, wrapper -> {
            final byte containerId = wrapper.read(Types.BYTE);
            final ContainerType type = ContainerType.getByValue(wrapper.read(Types.UNSIGNED_BYTE));
            wrapper.read(BedrockTypes.VAR_INT); // legacy size
            final int tier = wrapper.read(BedrockTypes.VAR_INT);
            final long traderId = wrapper.read(BedrockTypes.VAR_LONG);
            final long playerId = wrapper.read(BedrockTypes.VAR_LONG);
            final String rawTitle = wrapper.read(BedrockTypes.STRING);
            final boolean newTradeUi = wrapper.read(Types.BOOLEAN);
            final boolean economy = wrapper.read(Types.BOOLEAN);
            final Object rawTag = wrapper.read(BedrockTypes.NETWORK_TAG);
            if (!(rawTag instanceof CompoundTag data)) {
                wrapper.cancel();
                return;
            }
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final EntityTracker entities = wrapper.user().get(EntityTracker.class);
            final Entity actor = entities.getEntityByUid(traderId);
            final MerchantContainer current = inventoryTracker.getCurrentContainer() instanceof MerchantContainer merchant ? merchant : null;
            if (current != null && current.isClosing()) {
                wrapper.cancel();
                return;
            }
            if (type != ContainerType.TRADE || actor == null
                || (playerId != -1 && entities.getClientPlayer() != null && playerId != entities.getClientPlayer().uniqueId())
                || (current != null && (current.containerId() != containerId || current.traderId() != traderId))) {
                wrapper.cancel();
                PacketFactory.sendBedrockContainerClose(wrapper.user(), containerId, ContainerType.NONE);
                return;
            }
            final List<TradeOffer> offers;
            try {
                offers = TradeOffer.read(data, tag -> ContainerItemUtil.bedrockItemStack(wrapper.user(), tag));
            } catch (final IllegalArgumentException exception) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Could not read Bedrock trade offers", exception);
                wrapper.cancel();
                PacketFactory.sendBedrockContainerClose(wrapper.user(), containerId, ContainerType.NONE);
                return;
            }
            final MerchantContainer merchant;
            if (current != null) {
                merchant = current;
                merchant.replaceOffers(tier, offers);
            } else {
                final ResourcePackStorage resources = wrapper.user().get(ResourcePackStorage.class);
                final String translated = resources != null ? resources.getTexts().translate(rawTitle) : rawTitle;
                merchant = new MerchantContainer(wrapper.user(), containerId, TextUtil.stringToTextComponent(translated),
                    traderId, newTradeUi, economy, tier, offers);
                inventoryTracker.openContainer(merchant);
                wrapper.write(Types.VAR_INT, Byte.toUnsignedInt(merchant.javaContainerId()));
                wrapper.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaMenuId("minecraft:merchant"));
                wrapper.write(Types.TAG, TextUtil.textComponentToNbt(merchant.title()));
                wrapper.send(BedrockProtocol.class);
            }
            wrapper.cancel();
            merchant.updateActorState(actor);
            merchant.sendOffers();
            PacketFactory.sendJavaContainerSetContent(wrapper.user(), merchant);
        });
        protocol.registerServerbound(ServerboundPackets26_3.SELECT_TRADE, null, wrapper -> {
            wrapper.cancel();
            final int selection = wrapper.read(Types.VAR_INT);
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            if (!(inventoryTracker.getCurrentContainer() instanceof MerchantContainer merchant)
                || merchant.isClosing() || inventoryTracker.getPendingCloseContainer() != null) {
                return;
            }
            wrapper.user().get(InventoryRequestTracker.class).queueClick(() -> {
                if (inventoryTracker.getCurrentContainer() == merchant && !merchant.handleButtonClick(selection)) {
                    PacketFactory.sendJavaContainerSetContent(wrapper.user(), merchant);
                }
            });
        });
        protocol.registerServerbound(ServerboundPackets26_3.CONTAINER_SLOT_STATE_CHANGED, ServerboundBedrockPackets.TOGGLE_CRAFTER_SLOT_REQUEST, wrapper -> {
            final int slotId = wrapper.read(Types.VAR_INT);
            final int windowId = wrapper.read(Types.VAR_INT);
            final boolean state = wrapper.read(Types.BOOLEAN);

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final Container container = inventoryTracker.getContainerServerbound((byte) windowId);
            if (!(container instanceof CrafterContainer)) {
                wrapper.cancel();
                return;
            }

            wrapper.write(BedrockTypes.INT_LE, container.position().x());
            wrapper.write(BedrockTypes.INT_LE, container.position().y());
            wrapper.write(BedrockTypes.INT_LE, container.position().z());
            wrapper.write(Types.UNSIGNED_BYTE, (short) slotId);
            wrapper.write(Types.BOOLEAN, !state);
        });

        protocol.registerServerbound(ServerboundPackets26_3.PLACE_RECIPE, null, wrapper -> {
            wrapper.cancel();
            final int containerId = wrapper.read(Types.VAR_INT);
            final int recipeId = wrapper.read(Types.VAR_INT);
            final boolean useMaxItems = wrapper.read(Types.BOOLEAN);

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final CraftingDataStorage recipe = wrapper.user().get(CraftingDataTracker.class).getRecipeByNetworkId(recipeId);
            if (recipe == null) {
                return;
            }
            if (containerId == ContainerID.CONTAINER_ID_INVENTORY.getValue()) {
                inventoryTracker.requestInventoryOpenAndQueue(() -> {
                    if (inventoryTracker.getContainerServerbound((byte) containerId) instanceof InventoryContainer) {
                        CraftingGrid.placeRecipe(wrapper.user(), inventoryTracker.getHudContainer(), 2, containerId, recipe, useMaxItems);
                    }
                });
                return;
            }
            if (inventoryTracker.getPendingCloseContainer() != null) {
                return;
            }
            final Container container = inventoryTracker.getContainerServerbound((byte) containerId);
            if (container == null) {
                return;
            }
            wrapper.user().get(InventoryRequestTracker.class).queueClick(() -> {
                if (inventoryTracker.getContainerServerbound((byte) containerId) != container) {
                    return;
                }
                if (container instanceof CraftingTableContainer craftingTable) {
                    CraftingGrid.placeRecipe(wrapper.user(), craftingTable, 3, containerId, recipe, useMaxItems);
                }
            });
        });
        protocol.registerServerbound(ServerboundPackets26_3.RECIPE_BOOK_CHANGE_SETTINGS, null, wrapper -> {
            wrapper.cancel();
            wrapper.read(Types.VAR_INT); // book type
            wrapper.read(Types.BOOLEAN); // is open
            wrapper.read(Types.BOOLEAN); // is filtering
        });
        protocol.registerServerbound(ServerboundPackets26_3.RECIPE_BOOK_SEEN_RECIPE, null, wrapper -> {
            wrapper.cancel();
            wrapper.read(Types.VAR_INT); // recipe display id
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UNLOCKED_RECIPES, null, wrapper -> {
            wrapper.cancel();
            final int unlockType = wrapper.read(BedrockTypes.INT_LE);
            final String[] recipeIds = wrapper.read(BedrockTypes.STRING_ARRAY);
            wrapper.user().get(CraftingDataTracker.class).handleUnlockedRecipes(wrapper.user(), unlockType, recipeIds);
        });
        protocol.registerClientbound(ClientboundBedrockPackets.STONECUTTER_SET_RECIPE, null, wrapper -> {
            wrapper.cancel();
            final long player = wrapper.read(BedrockTypes.VAR_LONG);
            final byte containerId = wrapper.read(Types.BYTE);
            final int index = wrapper.read(BedrockTypes.VAR_INT);
            final Container container = wrapper.user().get(InventoryTracker.class).getCurrentContainer();
            if (container instanceof StonecutterContainer stonecutter && stonecutter.containerId() == containerId
                && player == wrapper.user().get(EntityTracker.class).getClientPlayer().uniqueId()) {
                stonecutter.selectRecipe(index);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CREATIVE_CONTENT, null, wrapper -> {
            wrapper.cancel();
            final ItemRewriter items = wrapper.user().get(ItemRewriter.class);
            final int groups = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
            for (int i = 0; i < groups; i++) {
                wrapper.read(Types.UNSIGNED_BYTE); // category
                wrapper.read(BedrockTypes.STRING); // name
                wrapper.read(items.itemInstanceType()); // icon
            }
            final int count = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
            final List<InventoryTracker.CreativeStack> creative = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                final int id = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
                final BedrockItem item = wrapper.read(items.itemInstanceType());
                wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // group index
                if (id != 0 && !item.isEmpty()) {
                    final Item javaItem = items.javaItem(item);
                    if (!javaItem.isEmpty()) {
                        javaItem.setAmount(1);
                        creative.add(new InventoryTracker.CreativeStack(id, item, javaItem));
                    }
                }
            }
            wrapper.user().get(InventoryTracker.class).setCreativeStacks(creative);
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CRAFTING_DATA, null, wrapper -> {
            wrapper.cancel();
            final CraftingDataTracker craftingDataTracker = wrapper.user().get(CraftingDataTracker.class);
            final InventoryRequestTracker requestTracker = wrapper.user().get(InventoryRequestTracker.class);
            final ItemRewriter itemRewriter = wrapper.user().get(ItemRewriter.class);

            final List<CraftingDataStorage> recipes = new ArrayList<>();
            final List<UUID> multiRecipeIds = new ArrayList<>();
            final List<Integer> multiRecipeNetworkIds = new ArrayList<>();
            final List<RecipeType> recipeTypes = List.of(RecipeType.SHAPED, RecipeType.SHAPELESS, RecipeType.MULTI,
                RecipeType.USER_DATA_SHAPELESS, RecipeType.SHAPELESS_CHEMISTRY, RecipeType.SHAPED_CHEMISTRY,
                RecipeType.SMITHING_TRANSFORM, RecipeType.SMITHING_TRIM);
            for (RecipeType type : recipeTypes) {
                final int count = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
                for (int i = 0; i < count; i++) {
                    final CraftingDataStorage recipe = switch (type) {
                        case SHAPED, SHAPED_CHEMISTRY -> readShapedRecipe(wrapper, itemRewriter, type);
                        case SHAPELESS, USER_DATA_SHAPELESS, SHAPELESS_CHEMISTRY -> readShapelessRecipe(wrapper, itemRewriter, type);
                        case SMITHING_TRANSFORM, SMITHING_TRIM -> readSmithingRecipe(wrapper, itemRewriter, type);
                        case MULTI -> {
                            final UUID uuid = wrapper.read(BedrockTypes.UUID);
                            final int networkId = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
                            multiRecipeIds.add(uuid);
                            multiRecipeNetworkIds.add(networkId);
                            yield null;
                        }
                        default -> throw new IllegalStateException("Unexpected recipe type: " + type);
                    };
                    if (recipe != null) {
                        recipes.add(recipe);
                    }
                }
            }

            skipMixes(wrapper, 6); // potion mixes
            skipMixes(wrapper, 3); // potion container mixes
            final int reducers = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
            for (int i = 0; i < reducers; i++) {
                wrapper.read(BedrockTypes.VAR_INT); // input item and aux value
                skipMixes(wrapper, 2); // output item and count
            }
            final boolean clearRecipes = wrapper.read(Types.BOOLEAN);
            if (clearRecipes) {
                requestTracker.clearMultiRecipes();
            }
            for (int i = 0; i < multiRecipeIds.size(); i++) {
                requestTracker.putMultiRecipe(multiRecipeIds.get(i), multiRecipeNetworkIds.get(i));
            }
            craftingDataTracker.updateCraftingDataList(recipes, clearRecipes);
            craftingDataTracker.sendJavaUpdateRecipes(wrapper.user());
            craftingDataTracker.sendJavaRecipeBook(wrapper.user());
        });
        protocol.registerClientbound(ClientboundBedrockPackets.ITEM_STACK_RESPONSE, null, wrapper -> {
            wrapper.cancel();
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final InventoryRequestTracker inventoryRequestTracker = wrapper.user().get(InventoryRequestTracker.class);
            final ItemStackResponseInfo[] infoList = wrapper.read(InventoryTypes.ITEM_STACK_RESPONSES);

            // Resync the inventory content based on the response
            for (ItemStackResponseInfo info : infoList) {

                if (!inventoryRequestTracker.hasRequest(info.requestId())) {
                    continue;
                }

                if (info.result() != ItemStackNetResult.Success) {
                    ViaBedrock.getPlatform().getLogger().warning("Received unsuccessful item stack response: " + info.result());
                    inventoryRequestTracker.finishRequest(info.requestId(), false);
                    continue;
                }

                boolean visibleChange = false;
                boolean hudCraftingChanged = false;
                boolean workbenchChanged = false;
                final Container hudContainer = inventoryTracker.getHudContainer();
                for (ItemStackResponseContainerInfo containerInfo : info.containers()) {
                    for (ItemStackResponseSlotInfo slotInfo : containerInfo.slots()) {
                        final int slot = Byte.toUnsignedInt(slotInfo.slot());
                        final Container container = inventoryTracker.getContainerFromName(containerInfo.containerName(), slot);
                        if (container == null || !container.hasBedrockSlot(slot)) {
                            continue;
                        }

                        final int amount = Byte.toUnsignedInt(slotInfo.amount());
                        if (slot == 50 && amount == 0) {
                            if (container == hudContainer) {
                                hudCraftingChanged = true;
                                continue;
                            } else if (container instanceof CraftingTableContainer) {
                                workbenchChanged = true;
                                continue;
                            }
                        }

                        final BedrockItem expectedItem = container.getItem(slot);
                        if (expectedItem.isEmpty()) {
                            // A response carries a count and stack network ID. An inventory update supplies the item itself.
                            continue;
                        }
                        final Integer responseNetId = slotInfo.itemNetId() > 0 ? slotInfo.itemNetId() : null;
                        boolean slotVisiblyChanged = false;
                        if (amount == 0) {
                            container.setItem(slot, BedrockItem.empty());
                            slotVisiblyChanged = true;
                        } else if (!Objects.equals(expectedItem.netId(), responseNetId) || expectedItem.amount() != amount) {
                            final BedrockItem reconciled = expectedItem.copy();
                            reconciled.setNetId(responseNetId);
                            reconciled.setAmount(amount);
                            container.setItem(slot, reconciled);
                            slotVisiblyChanged = expectedItem.amount() != amount;
                        }
                        if (slotVisiblyChanged) {
                            visibleChange = true;
                            if (container == hudContainer && slot >= 28 && slot <= 31) {
                                hudCraftingChanged = true;
                            } else if (container instanceof CraftingTableContainer && slot >= 32 && slot <= 40) {
                                workbenchChanged = true;
                            }
                        }
                    }
                }

                if (hudCraftingChanged) {
                    final BedrockItem previousPreview = hudContainer.getItem(50);
                    CraftingGrid.refreshPreview(wrapper.user(), hudContainer);
                    if (!hudContainer.getItem(50).equals(previousPreview)) {
                        visibleChange = true;
                    }
                }
                if (workbenchChanged && inventoryTracker.getCurrentContainer() instanceof CraftingTableContainer craftingTable) {
                    final BedrockItem previousPreview = craftingTable.getItem(50);
                    CraftingGrid.refreshPreview(wrapper.user(), craftingTable);
                    if (!craftingTable.getItem(50).equals(previousPreview)) {
                        visibleChange = true;
                    }
                }

                if (visibleChange) {
                    inventoryTracker.resyncJavaInventory();
                } else if (!inventoryRequestTracker.hasQueuedClicks()) {
                    inventoryTracker.resyncJavaCursor();
                }
                inventoryRequestTracker.finishRequest(info.requestId(), true);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CONTAINER_SET_DATA, ClientboundPackets26_3.CONTAINER_SET_DATA, wrapper -> {
            final byte containerId = wrapper.read(Types.BYTE);
            final int id = wrapper.read(BedrockTypes.VAR_INT);
            final int value = wrapper.read(BedrockTypes.VAR_INT);

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final Container container = inventoryTracker.getContainerClientbound(containerId, null, null);
            if (container == null) {
                wrapper.cancel();
                if (inventoryTracker.getPendingCloseContainer() == null) {
                    ViaBedrock.getPlatform().getLogger().warning("Received ContainerSetData packet for unknown container: containerId=" + containerId + ", id=" + id + ", value=" + value);
                }
                return;
            }
            final int windowId = container.javaContainerId();
            if (windowId == -1) {
                // Unknown container, ignore
                wrapper.cancel();
                ViaBedrock.getPlatform().getLogger().warning("Received ContainerSetData packet for unknown container: containerId=" + containerId + ", id=" + id + ", value=" + value);
                return;
            }

            final short javaId = container.translateContainerData(id);
            if (javaId == -1) {
                ViaBedrock.getPlatform().getLogger().warning("Received ContainerSetData packet with unknown id: containerId=" + containerId + ", id=" + id + ", value=" + value);
                wrapper.cancel();
                return;
            }

            wrapper.write(Types.VAR_INT, windowId);
            wrapper.write(Types.SHORT, javaId);
            wrapper.write(Types.SHORT, (short) value);
        });
        protocol.registerClientbound(ClientboundBedrockPackets.PLAYER_ENCHANT_OPTIONS, null, wrapper -> {
            wrapper.cancel();
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            if (!(inventoryTracker.getCurrentContainer() instanceof EnchantmentContainer)) {
                return;
            }
            final EnchantmentContainer enchantmentContainer = (EnchantmentContainer) inventoryTracker.getCurrentContainer();

            final int size = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // size

            final List<EnchantData> data = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                final byte cost = wrapper.read(Types.BYTE); // cost
                wrapper.read(BedrockTypes.INT_LE); // slot

                // TODO: How does bedrock decide on what to show
                Enchant_Type selected = null;
                int level = -1;

                final int l1 = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // size
                for (int j = 0; j < l1; j++) {
                    final int id = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // enchant id
                    final byte lvl = wrapper.read(Types.BYTE); // enchant level

                    if (selected == null) {
                        selected = Enchant_Type.getByValue(id);
                        level = lvl;
                    }
                }

                final int l2 = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // size
                for (int j = 0; j < l2; j++) {
                    final int id = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // enchant id
                    final byte lvl = wrapper.read(Types.BYTE); // enchant level

                    if (selected == null) {
                        selected = Enchant_Type.getByValue(id);
                        level = lvl;
                    }
                }

                final int l3 = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // size
                for (int j = 0; j < l3; j++) {
                    final int id = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // enchant id
                    final byte lvl = wrapper.read(Types.BYTE); // enchant level

                    if (selected == null) {
                        selected = Enchant_Type.getByValue(id);
                        level = lvl;
                    }
                }

                wrapper.read(BedrockTypes.STRING); // Name
                final int netId = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // Enchant Net Id

                data.add(new EnchantData(cost, selected, level, netId));
            }

            enchantmentContainer.setEnchantData(data);
        });
    }

    static void handleCreativeSlot(final UserConnection user, final short javaSlot, final Item requested) {
        final InventoryTracker inventory = user.get(InventoryTracker.class);
        final InventoryRequestTracker requests = user.get(InventoryRequestTracker.class);
        requests.queueClick(() -> {
            if (!applyCreativeSlot(user, inventory, requests, javaSlot, requested)) {
                inventory.resyncJavaInventory();
            }
        });
    }

    private static boolean applyCreativeSlot(final UserConnection user, final InventoryTracker inventory,
                                             final InventoryRequestTracker requests, final short javaSlot, final Item requested) {
        if (inventory.getPendingCloseContainer() != null || user.get(EntityTracker.class).getClientPlayer().javaGameMode() != GameMode.CREATIVE) {
            return false;
        }
        final Container destination;
        if (javaSlot >= 5 && javaSlot < 9) {
            destination = inventory.getArmorContainer();
        } else if (javaSlot >= 9 && javaSlot < 45) {
            destination = inventory.getInventoryContainer();
        } else if (javaSlot == 45) {
            destination = inventory.getOffhandContainer();
        } else if (javaSlot == -1 && !Item.isEmpty(requested)) {
            destination = null;
        } else {
            return false;
        }

        final InventoryTracker.CreativeStack offered = Item.isEmpty(requested) ? null : inventory.findCreativeStack(requested);
        if (!Item.isEmpty(requested) && (offered == null || requested.amount() > user.get(ItemRewriter.class).maxStackSize(offered.bedrockStack()))) {
            return false;
        }
        final int slot = destination == null ? -1 : destination.bedrockSlot(javaSlot);
        final BedrockItem oldItem = destination == null ? BedrockItem.empty() : destination.getItem(slot);
        final BedrockItem replacement = offered == null ? BedrockItem.empty() : offered.bedrockStack().copy();
        if (offered != null) {
            replacement.setAmount(requested.amount());
        }
        if (!user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            if (oldItem.isEmpty() && replacement.isEmpty()) {
                return true;
            }
            final InventorySource creativeSource = new InventorySource(
                InventorySourceType.Creative_Inventory,
                ContainerID.CONTAINER_ID_NONE.getValue(),
                InventorySourceFlags.No_Flag
            );
            final List<InventoryActionData> actions = new ArrayList<>(3);
            if (!oldItem.isEmpty()) {
                actions.add(new InventoryActionData(creativeSource, 0, BedrockItem.empty(), oldItem));
            }
            if (!replacement.isEmpty()) {
                actions.add(new InventoryActionData(creativeSource, 1, replacement, BedrockItem.empty()));
            }
            if (destination != null) {
                actions.add(new InventoryActionData(
                    new InventorySource(InventorySourceType.Container_Inventory, destination.containerId() & 0xFF, InventorySourceFlags.No_Flag),
                    slot, oldItem, replacement
                ));
                destination.setItem(slot, replacement);
            } else if (!replacement.isEmpty()) {
                actions.add(new InventoryActionData(
                    new InventorySource(InventorySourceType.World_Interaction, ContainerID.CONTAINER_ID_NONE.getValue(), InventorySourceFlags.No_Flag),
                    0, BedrockItem.empty(), replacement
                ));
            }
            final BedrockInventoryTransaction transaction = new BedrockInventoryTransaction(
                0, null, actions, ComplexInventoryTransaction_Type.NormalTransaction,
                new InventoryTransactionData.NormalTransactionData()
            );
            final PacketWrapper packet = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, user);
            packet.write(user.get(InventoryTransactionRewriter.class).getInventoryTransactionType(), transaction);
            packet.sendToServer(BedrockProtocol.class);
            return true;
        }

        final List<Container> previous = destination == null ? List.of() : List.of(destination.copy());
        final Container previousCursor = inventory.getHudContainer().copy();
        final int requestId = requests.nextRequestId();
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        if (!oldItem.isEmpty()) {
            actions.add(new ItemStackRequestAction.DestroyAction(oldItem.amount(),
                new ItemStackRequestSlotInfo(destination.getFullContainerName(slot), (byte) slot, oldItem.netIdOrZero())));
        }
        if (offered != null) {
            actions.add(new ItemStackRequestAction.CraftCreativeAction(offered.id(), 1));
            final ItemStackRequestSlotInfo output = new ItemStackRequestSlotInfo(
                new FullContainerName(ContainerEnumName.CreatedOutputContainer, null), (byte) 50, requestId);
            if (destination == null) {
                actions.add(new ItemStackRequestAction.DropAction(requested.amount(), output, false));
            } else {
                actions.add(new ItemStackRequestAction.TakeAction(requested.amount(), output,
                    new ItemStackRequestSlotInfo(destination.getFullContainerName(slot), (byte) slot, 0)));
            }
        }
        if (actions.isEmpty()) {
            return true;
        }
        if (destination != null) {
            destination.setItem(slot, replacement);
        }
        final ItemStackRequestInfo request = new ItemStackRequestInfo(requestId, actions, List.of(), TextProcessingEventOrigin.unknown);
        requests.addRequest(new InventoryRequestStorage(request, 0, previousCursor, previous));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(user, new ItemStackRequestInfo[] {request});
        return true;
    }

    private static CraftingDataStorage readShapedRecipe(final PacketWrapper wrapper, final ItemRewriter items, final RecipeType type) {
        final String id = wrapper.read(BedrockTypes.STRING);
        final int width = wrapper.read(BedrockTypes.VAR_INT);
        final int height = wrapper.read(BedrockTypes.VAR_INT);
        final ItemDescriptor[] flat = wrapper.read(InventoryTypes.ITEM_DESCRIPTORS);
        final List<BedrockItem> results = List.of(wrapper.read(items.itemInstanceArrayType()));
        final UUID uuid = wrapper.read(BedrockTypes.UUID);
        final String tag = wrapper.read(BedrockTypes.STRING);
        final int priority = wrapper.read(BedrockTypes.VAR_INT);
        final boolean symmetric = wrapper.read(Types.BOOLEAN);
        skipUnlockRequirement(wrapper);
        final int networkId = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        if (width < 1 || height < 1 || (long) width * height != flat.length || results.isEmpty()) {
            return null;
        }
        final ItemDescriptor[][] ingredients = new ItemDescriptor[height][width];
        for (int row = 0; row < height; row++) {
            System.arraycopy(flat, row * width, ingredients[row], 0, width);
        }
        return new CraftingDataStorage(type, networkId, new ShapedRecipe(id, uuid, tag, priority, ingredients, results, symmetric));
    }

    private static CraftingDataStorage readShapelessRecipe(final PacketWrapper wrapper, final ItemRewriter items, final RecipeType type) {
        final String id = wrapper.read(BedrockTypes.STRING);
        final List<ItemDescriptor> ingredients = List.of(wrapper.read(InventoryTypes.ITEM_DESCRIPTORS));
        final List<BedrockItem> results = List.of(wrapper.read(items.itemInstanceArrayType()));
        final UUID uuid = wrapper.read(BedrockTypes.UUID);
        final String tag = wrapper.read(BedrockTypes.STRING);
        final int priority = wrapper.read(BedrockTypes.VAR_INT);
        skipUnlockRequirement(wrapper);
        final int networkId = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        return results.isEmpty() ? null : new CraftingDataStorage(type, networkId, new ShapelessRecipe(id, uuid, tag, priority, ingredients, results));
    }

    private static CraftingDataStorage readSmithingRecipe(final PacketWrapper wrapper, final ItemRewriter items, final RecipeType type) {
        final String id = wrapper.read(BedrockTypes.STRING);
        final ItemDescriptor template = wrapper.read(InventoryTypes.ITEM_DESCRIPTOR_TYPE);
        final ItemDescriptor base = wrapper.read(InventoryTypes.ITEM_DESCRIPTOR_TYPE);
        final ItemDescriptor addition = wrapper.read(InventoryTypes.ITEM_DESCRIPTOR_TYPE);
        final BedrockItem result = type == RecipeType.SMITHING_TRANSFORM ? wrapper.read(items.itemInstanceType()) : BedrockItem.empty();
        final String tag = wrapper.read(BedrockTypes.STRING);
        final int networkId = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        final UUID uuid = UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
        return new CraftingDataStorage(type, networkId, new SmithingRecipe(id, uuid, tag, 0, template, base, addition, result));
    }

    private static void skipUnlockRequirement(final PacketWrapper wrapper) {
        if (wrapper.read(Types.BOOLEAN)) {
            wrapper.read(BedrockTypes.VAR_INT); // context
            if (wrapper.read(Types.BOOLEAN)) {
                wrapper.read(InventoryTypes.ITEM_DESCRIPTORS);
            }
        }
    }

    private static void skipMixes(final PacketWrapper wrapper, final int fieldCount) {
        final int count = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        for (int i = 0; i < count; i++) {
            for (int field = 0; field < fieldCount; field++) {
                wrapper.read(BedrockTypes.VAR_INT);
            }
        }
    }

    private InventoryRequestPackets() {
    }

}
