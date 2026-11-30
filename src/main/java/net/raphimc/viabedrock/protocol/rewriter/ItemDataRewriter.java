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
package net.raphimc.viabedrock.protocol.rewriter;

import com.viaversion.nbt.tag.*;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.data.StructuredData;
import com.viaversion.viaversion.api.minecraft.data.StructuredDataKey;
import com.viaversion.viaversion.api.minecraft.Holder;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.minecraft.item.data.DyedColor;
import com.viaversion.viaversion.api.minecraft.item.data.Enchantments;
import com.viaversion.viaversion.api.minecraft.item.data.trim.ArmorTrim26_3;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.util.RegistryUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.Enchant_Type;
import net.raphimc.viabedrock.protocol.data.generated.java.RegistryKeys;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.storage.TrimDataStorage;

import java.util.Set;
import java.util.logging.Level;

public final class ItemDataRewriter {

    private static final Set<String> DYED_LEATHER_ARMOR_ITEMS = Set.of(
        "minecraft:leather_helmet",
        "minecraft:leather_chestplate",
        "minecraft:leather_leggings",
        "minecraft:leather_boots"
    );

    // BedrockTag can be null
    public static void handleItem(final UserConnection user, final BedrockItem bedrockItem, final String identifier, final CompoundTag bedrockTag, final Item javaItem) {

        if (bedrockTag != null) {
            if (bedrockTag.get("Trim") instanceof CompoundTag trim
                && trim.get("Pattern") instanceof StringTag pattern && trim.get("Material") instanceof StringTag material) {
                final TrimDataStorage trimData = user.get(TrimDataStorage.class);
                final String materialKey = Key.namespaced(material.getValue());
                final String patternKey = Key.namespaced(pattern.getValue());
                if (trimData == null || trimData.contains(materialKey, patternKey)) {
                    final CompoundTag registries = BedrockProtocol.MAPPINGS.getJavaRegistries();
                    final int materialId = RegistryUtil.getRegistryIndex(registries.getCompoundTag(RegistryKeys.TRIM_MATERIAL), materialKey);
                    final int patternId = RegistryUtil.getRegistryIndex(registries.getCompoundTag(RegistryKeys.TRIM_PATTERN), patternKey);
                    if (materialId >= 0 && patternId >= 0) {
                        javaItem.dataContainer().set(StructuredDataKey.TRIM26_3, new ArmorTrim26_3(Holder.of(materialId), Holder.of(patternId)));
                    }
                }
            }

            if (bedrockTag.get("Damage") instanceof NumberTag durability) {
                javaItem.dataContainer().set(StructuredDataKey.DAMAGE, durability.asInt());
            }

            if (DYED_LEATHER_ARMOR_ITEMS.contains(identifier) && bedrockTag.get("customColor") instanceof IntTag color) {
                javaItem.dataContainer().set(StructuredDataKey.DYED_COLOR1_21_5, new DyedColor(color.asInt() & 0xFFFFFF));
            }

            if (bedrockTag.get("display") instanceof CompoundTag displayTag) {
                if (displayTag.get("Lore") instanceof ListTag<?> loreTag) {
                    // TODO: Bedrock lore might be able to contain translatable components, but for now we just ignore that
                    final Tag[] tags = loreTag.getValue().toArray(new Tag[0]);
                    javaItem.dataContainer().set(StructuredDataKey.LORE, tags);
                }
            }

            if (bedrockTag.get("ench") instanceof ListTag<?> enchantments) {

                final StructuredData<Enchantments> enchantmentsData = javaItem.dataContainer().getData(StructuredDataKey.ENCHANTMENTS1_21_5);
                final Enchantments javaEnchantments;
                if (enchantmentsData == null || enchantmentsData.isEmpty()) {
                    javaEnchantments = new Enchantments(true);
                } else {
                    javaEnchantments = enchantmentsData.value();
                }

                //TODO: Empty list gives an enchantment glint, but no entries in lore
                for (Tag enchantment : enchantments) {
                    if (enchantment instanceof CompoundTag compoundTag) {
                        //id and lvl must be a short. Else bedrock defaults to protection (id 0) and lvl 0 (TODO: implement the fallback)
                        if (compoundTag.get("id") instanceof ShortTag idTag && compoundTag.get("lvl") instanceof ShortTag levelTag) {
                            final Enchant_Type bedrockId = Enchant_Type.getByValue(idTag.asInt());
                            final int level = levelTag.asInt();

                            if (bedrockId == null) {
                                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown enchantment with id " + idTag.asInt() + " and level " + level);
                                continue;
                            }

                            final String javaEnchantmentId = BedrockProtocol.MAPPINGS.getBedrockToJavaEnchantments().get(bedrockId);

                            //Update the java item with the enchantment
                            if (javaEnchantmentId != null) {
                                final CompoundTag enchantmentsRegistry = (CompoundTag) BedrockProtocol.MAPPINGS.getJavaRegistries().get("minecraft:enchantment");
                                final CompoundTag enchantmentEntry = (CompoundTag) enchantmentsRegistry.get(javaEnchantmentId);
                                if (enchantmentEntry == null) {
                                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Enchantment entry is null for enchantment " + javaEnchantmentId);
                                } else {
                                    final int javaId = RegistryUtil.getRegistryIndex(enchantmentsRegistry, enchantmentEntry);
                                    javaEnchantments.add(javaId, level);
                                }
                            } else {
                                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown enchantment with id " + bedrockId + " and level " + level);
                            }
                        }
                    }
                }

                javaItem.dataContainer().set(StructuredDataKey.ENCHANTMENTS1_21_5, javaEnchantments);
            }

        }
    }

    private ItemDataRewriter() {
    }

}
