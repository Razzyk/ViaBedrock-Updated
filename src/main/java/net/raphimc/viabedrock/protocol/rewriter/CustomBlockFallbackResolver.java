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

import com.viaversion.nbt.tag.ByteTag;
import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.NumberTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.nbt.tag.Tag;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.api.model.BedrockBlockState;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.api.util.MoLangEngine;
import team.unnamed.mocha.parser.ast.Expression;
import team.unnamed.mocha.runtime.Scope;
import team.unnamed.mocha.runtime.value.Function;
import team.unnamed.mocha.runtime.value.MutableObjectBinding;
import team.unnamed.mocha.runtime.value.Value;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Resolves unmapped server custom blocks to visually and physically compatible Java block states
 * instead of falling back to coarse dirt ({@code minecraft:info_update}).
 */
final class CustomBlockFallbackResolver {

    private static final Set<String> NON_SOLID_ARCHETYPES = Set.of(
        "bush_block", "wall_foliage_block", "flower_bed_block", "sapling_block", "double_sapling_block", "crop_block"
    );

    private static final List<ColorEntry> DYE_COLORS = List.of(
        new ColorEntry("white", 249, 255, 254),
        new ColorEntry("orange", 249, 128, 29),
        new ColorEntry("magenta", 199, 78, 189),
        new ColorEntry("light_blue", 58, 179, 218),
        new ColorEntry("yellow", 254, 216, 61),
        new ColorEntry("lime", 128, 199, 31),
        new ColorEntry("pink", 243, 139, 170),
        new ColorEntry("gray", 71, 79, 82),
        new ColorEntry("light_gray", 157, 157, 151),
        new ColorEntry("cyan", 22, 156, 156),
        new ColorEntry("purple", 137, 50, 184),
        new ColorEntry("blue", 60, 68, 170),
        new ColorEntry("brown", 131, 84, 50),
        new ColorEntry("green", 94, 124, 22),
        new ColorEntry("red", 176, 46, 38),
        new ColorEntry("black", 29, 29, 33)
    );

    private final Map<BlockState, Integer> javaBlockStates;
    private final Map<String, List<Map.Entry<BlockState, Integer>>> javaStatesByIdentifier = new HashMap<>();
    private final Map<String, CompiledDefinition> compiledDefinitions = new HashMap<>();

    CustomBlockFallbackResolver(final Map<BlockState, Integer> javaBlockStates, final Map<String, CompoundTag> effectiveBlockProperties) {
        this.javaBlockStates = javaBlockStates;
        for (final Map.Entry<BlockState, Integer> entry : javaBlockStates.entrySet()) {
            this.javaStatesByIdentifier.computeIfAbsent(entry.getKey().namespacedIdentifier(), k -> new ArrayList<>()).add(entry);
        }
        for (final Map.Entry<String, CompoundTag> entry : effectiveBlockProperties.entrySet()) {
            this.compiledDefinitions.put(entry.getKey(), compileDefinition(entry.getValue()));
        }
    }

    int resolve(final BedrockBlockState bedrockState) {
        final String identifier = bedrockState.identifier();
        final CompiledDefinition definition = this.compiledDefinitions.get(bedrockState.namespacedIdentifier());
        final CompoundTag components = definition != null ? definition.resolve(bedrockState.blockStateTag().getCompoundTag("states")) : new CompoundTag();
        final String archetype = definition != null ? definition.archetype() : null;

        final boolean collisionDisabled = isCollisionDisabled(components.get("minecraft:collision_box"));
        final float collisionHeight = collisionHeight(components.get("minecraft:collision_box"), collisionDisabled);
        final boolean emissive = emissionLevel(components) > 0;
        final String renderMethod = primaryRenderMethod(components);
        final String geometryId = geometryIdentifier(components);
        final String dyeColor = detectColor(identifier, components.get("minecraft:map_color"));
        final String wood = detectWood(identifier);
        final String facing = detectFacing(bedrockState);

        final int explicit = this.resolveByShapeAndName(
            identifier, archetype, bedrockState, collisionDisabled, collisionHeight, emissive, renderMethod, geometryId, dyeColor, wood, facing
        );
        if (explicit != -1) {
            return explicit;
        }

        if (collisionDisabled || (archetype != null && NON_SOLID_ARCHETYPES.contains(archetype))) {
            return this.resolveNonSolid(identifier, emissive, dyeColor);
        }

        if ("blend".equals(renderMethod) || identifier.contains("glass")) {
            final String glassId = dyeColor != null ? "minecraft:" + dyeColor + "_stained_glass" : "minecraft:glass";
            return this.resolveIdentifier(glassId, Map.of());
        }

        if (collisionHeight > 0F && collisionHeight <= 0.125F) {
            final String carpetColor = dyeColor != null ? dyeColor : "light_gray";
            return this.resolveIdentifier("minecraft:" + carpetColor + "_carpet", Map.of());
        }

        if (collisionHeight > 0F && collisionHeight <= 0.5625F) {
            return this.resolveSlab(identifier, bedrockState, wood, dyeColor);
        }

        if (emissive) {
            if ("blue".equals(dyeColor) || "cyan".equals(dyeColor) || "light_blue".equals(dyeColor)) {
                return this.resolveIdentifier("minecraft:sea_lantern", Map.of());
            }
            return this.resolveIdentifier("minecraft:ochre_froglight", Map.of("axis", "y"));
        }

        final int material = this.resolveSolidMaterial(identifier, wood, dyeColor);
        if (material != -1) {
            return material;
        }

        // Never fall back to coarse_dirt or note_block for unmapped custom full blocks.
        return this.resolveIdentifier("minecraft:light_gray_concrete", Map.of());
    }

    private int resolveByShapeAndName(final String id, final String archetype, final BedrockBlockState state,
                                      final boolean collisionDisabled, final float collisionHeight, final boolean emissive,
                                      final String renderMethod, final String geometryId, final String dyeColor,
                                      final String wood, final String facing) {
        if (id.contains("empty_block") || id.contains("empty_bed_block") || id.contains("hitbox") || id.contains("invisible")) {
            return this.resolveIdentifier(collisionDisabled ? "minecraft:air" : "minecraft:barrier", Map.of("waterlogged", "false"));
        }
        if (id.contains("smoke") && collisionDisabled) {
            return this.resolveIdentifier("minecraft:air", Map.of());
        }
        if (id.contains("portal")) {
            if (id.contains("inside") || collisionDisabled) {
                final String axis = ("east".equals(facing) || "west".equals(facing)) ? "z" : "x";
                return this.resolveIdentifier("minecraft:nether_portal", Map.of("axis", axis));
            }
            if (id.contains("slab")) {
                return this.resolveSlab(id, state, wood, "purple");
            }
            if (id.contains("stair")) {
                return this.resolveStairs(id, state, wood, facing);
            }
            return this.resolveIdentifier("minecraft:crying_obsidian", Map.of());
        }
        if (id.contains("lilypad") || id.contains("lily_pad")) {
            return this.resolveIdentifier("minecraft:lily_pad", Map.of());
        }
        if (id.contains("vine") || id.contains("ivy")) {
            return this.resolveIdentifier("minecraft:glow_lichen", Map.of(
                "down", "false", "east", "false", "north", "false", "south", "true", "up", "false", "west", "false", "waterlogged", "false"
            ));
        }
        if ("leaves_block".equals(archetype) || id.contains("leaves")) {
            final String leafType = wood != null ? switch (wood) {
                case "crimson", "warped", "bamboo" -> "oak";
                default -> wood;
            } : (id.contains("azalea") ? "azalea" : "oak");
            return this.resolveIdentifier("minecraft:" + leafType + "_leaves", Map.of("distance", "7", "persistent", "true", "waterlogged", "false"));
        }
        if ("door_block".equals(archetype) || id.endsWith("_door")) {
            final String doorWood = wood != null ? wood : "oak";
            return this.resolveIdentifier("minecraft:" + doorWood + "_door", Map.of("facing", facing, "half", "lower", "open", "false"));
        }
        if ("trapdoor_block".equals(archetype) || id.contains("trapdoor") || id.contains("shutter")) {
            final String trapWood = wood != null ? wood : "oak";
            final String half = isTopHalf(state) ? "top" : "bottom";
            final String open = isTrueProperty(state, "open") ? "true" : "false";
            return this.resolveIdentifier("minecraft:" + trapWood + "_trapdoor", Map.of("facing", facing, "half", half, "open", open, "powered", "false", "waterlogged", "false"));
        }
        if ("slab_block".equals(archetype) || id.endsWith("_slab") || id.contains("_slab_")) {
            return this.resolveSlab(id, state, wood, dyeColor);
        }
        if ("stair_block".equals(archetype) || id.contains("stair") || id.contains("bench") || id.contains("sofa")
            || id.contains("chair") || id.contains("stool") || id.contains("seat")) {
            return this.resolveStairs(id, state, wood, facing);
        }
        if ("fence_block".equals(archetype) || id.contains("fence") || id.contains("bannister") || id.contains("handrail")
            || id.contains("railing") || id.contains("stanchion")) {
            final String fenceId = id.contains("nether_brick") ? "minecraft:nether_brick_fence"
                : "minecraft:" + (wood != null ? wood : "oak") + "_fence";
            return this.resolveIdentifier(fenceId, Map.of("east", "false", "north", "false", "south", "false", "waterlogged", "false", "west", "false"));
        }
        if ("fence_gate_block".equals(archetype) || id.contains("fence_gate")) {
            final String gateWood = wood != null ? wood : "oak";
            return this.resolveIdentifier("minecraft:" + gateWood + "_fence_gate", Map.of("facing", facing, "in_wall", "false", "open", "false", "powered", "false"));
        }
        if (id.endsWith("_wall") || id.contains("_wall_") || id.contains("wall_")) {
            if (!id.contains("wallpaper") && !id.contains("wall_anchor") && !id.contains("wall_rack")) {
                return this.resolveWall(id);
            }
        }
        if ("carpet_block".equals(archetype) || id.contains("carpet")) {
            return this.resolveIdentifier("minecraft:" + (dyeColor != null ? dyeColor : "white") + "_carpet", Map.of());
        }
        if (id.contains("lantern")) {
            final String hanging = id.contains("hanging") || isTrueProperty(state, "hanging") ? "true" : "false";
            return this.resolveIdentifier("minecraft:lantern", Map.of("hanging", hanging, "waterlogged", "false"));
        }
        if (id.contains("lamp") || id.contains("chandelier") || id.contains("warning_light")) {
            if (id.contains("blue") || id.contains("aqua") || id.contains("cyan")) {
                return this.resolveIdentifier("minecraft:sea_lantern", Map.of());
            }
            return this.resolveIdentifier("minecraft:redstone_lamp", Map.of("lit", "true"));
        }
        if (id.contains("decorative_bed")) {
            return this.resolveIdentifier("minecraft:" + (dyeColor != null ? dyeColor : "red") + "_bed", Map.of("facing", facing, "occupied", "false", "part", "foot"));
        }
        if (id.contains("decorative_shulker_box")) {
            final String prefix = dyeColor != null ? dyeColor + "_" : "";
            return this.resolveIdentifier("minecraft:" + prefix + "shulker_box", Map.of("facing", "up"));
        }
        if (id.contains("decorative_barrel")) {
            return this.resolveIdentifier("minecraft:barrel", Map.of("facing", "up", "open", "false"));
        }
        if (id.contains("decorative_copper_chest")) {
            return this.resolveIdentifier("minecraft:copper_chest", Map.of("facing", facing, "type", "single", "waterlogged", "false"));
        }
        if (id.contains("decorative_trapped_chest")) {
            return this.resolveIdentifier("minecraft:trapped_chest", Map.of("facing", facing, "type", "single", "waterlogged", "false"));
        }
        if (id.contains("decorative_ender_chest")) {
            return this.resolveIdentifier("minecraft:ender_chest", Map.of("facing", facing, "waterlogged", "false"));
        }
        if (id.contains("decorative_chest")) {
            return this.resolveIdentifier("minecraft:chest", Map.of("facing", facing, "type", "single", "waterlogged", "false"));
        }
        if (id.contains("decorative_bell")) {
            return this.resolveIdentifier("minecraft:bell", Map.of("attachment", "floor", "facing", facing, "powered", "false"));
        }
        if (id.contains("decorative_blast_furnace")) {
            return this.resolveIdentifier("minecraft:blast_furnace", Map.of("facing", facing, "lit", isTrueProperty(state, "lit") ? "true" : "false"));
        }
        if (id.contains("decorative_smoker")) {
            return this.resolveIdentifier("minecraft:smoker", Map.of("facing", facing, "lit", isTrueProperty(state, "lit") ? "true" : "false"));
        }
        if (id.contains("decorative_furnace")) {
            return this.resolveIdentifier("minecraft:furnace", Map.of("facing", facing, "lit", isTrueProperty(state, "lit") ? "true" : "false"));
        }
        if (id.contains("decorative_beehive")) {
            return this.resolveIdentifier("minecraft:beehive", Map.of("facing", facing, "honey_level", "0"));
        }
        if (id.contains("decorative_bee_nest")) {
            return this.resolveIdentifier("minecraft:bee_nest", Map.of("facing", facing, "honey_level", "0"));
        }
        if (id.contains("decorative_dispenser")) {
            return this.resolveIdentifier("minecraft:dispenser", Map.of("facing", facing, "triggered", "false"));
        }
        if (id.contains("decorative_dropper")) {
            return this.resolveIdentifier("minecraft:dropper", Map.of("facing", facing, "triggered", "false"));
        }
        if (id.contains("decorative_enchanting_table")) {
            return this.resolveIdentifier("minecraft:enchanting_table", Map.of());
        }
        if (id.contains("decorative_jukebox")) {
            return this.resolveIdentifier("minecraft:jukebox", Map.of("has_record", "false"));
        }
        if (id.contains("decorative_sculk_catalyst")) {
            return this.resolveIdentifier("minecraft:sculk_catalyst", Map.of("bloom", "false"));
        }
        if (id.contains("decorative_creaking_heart")) {
            return this.resolveIdentifier("minecraft:creaking_heart", Map.of("axis", "y", "natural", "false"));
        }
        if (id.contains("decorative_daylight_detector")) {
            return this.resolveIdentifier("minecraft:daylight_detector", Map.of("inverted", "false", "power", "0"));
        }
        if (id.contains("bookshelf")) {
            return this.resolveIdentifier("minecraft:bookshelf", Map.of());
        }
        if (id.contains("lucky_block")) {
            return this.resolveIdentifier("minecraft:gold_block", Map.of());
        }
        if (id.endsWith("_ore_generator")) {
            if (id.contains("coal")) {
                return this.resolveIdentifier("minecraft:coal_ore", Map.of());
            }
            if (id.contains("copper")) {
                return this.resolveIdentifier("minecraft:copper_ore", Map.of());
            }
            if (id.contains("iron")) {
                return this.resolveIdentifier("minecraft:iron_ore", Map.of());
            }
            if (id.contains("gold")) {
                return this.resolveIdentifier("minecraft:gold_ore", Map.of());
            }
            if (id.contains("diamond")) {
                return this.resolveIdentifier("minecraft:diamond_ore", Map.of());
            }
            if (id.contains("emerald")) {
                return this.resolveIdentifier("minecraft:emerald_ore", Map.of());
            }
            if (id.contains("lapis")) {
                return this.resolveIdentifier("minecraft:lapis_ore", Map.of());
            }
            if (id.contains("quartz")) {
                return this.resolveIdentifier("minecraft:nether_quartz_ore", Map.of());
            }
        }
        if (id.contains("cobblestone_generator")) {
            return this.resolveIdentifier("minecraft:cobblestone", Map.of());
        }
        if (id.contains("_auto_generat")) {
            if (wood != null) {
                return this.resolveIdentifier("minecraft:" + wood + "_log", Map.of("axis", "y"));
            }
            if (id.contains("melon")) {
                return this.resolveIdentifier("minecraft:melon", Map.of());
            }
            if (id.contains("pumpkin")) {
                return this.resolveIdentifier("minecraft:carved_pumpkin", Map.of("facing", facing));
            }
            if (id.contains("cactus")) {
                return this.resolveIdentifier("minecraft:cactus", Map.of("age", "0"));
            }
            if (id.contains("glowstone")) {
                return this.resolveIdentifier("minecraft:glowstone", Map.of());
            }
            if (id.contains("nether_wart")) {
                return this.resolveIdentifier("minecraft:nether_wart_block", Map.of());
            }
            if (id.contains("wheat")) {
                return this.resolveIdentifier("minecraft:hay_block", Map.of("axis", "y"));
            }
            if (id.contains("sugar_cane")) {
                return this.resolveIdentifier("minecraft:bamboo_block", Map.of("axis", "y"));
            }
            if (id.contains("cocoa")) {
                return this.resolveIdentifier("minecraft:jungle_log", Map.of("axis", "y"));
            }
        }
        if (id.contains("pumpkin")) {
            return this.resolveIdentifier(emissive ? "minecraft:jack_o_lantern" : "minecraft:carved_pumpkin", Map.of("facing", facing));
        }
        if (!collisionDisabled && geometryId.contains("cross")) {
            return this.resolveNonSolid(id, emissive, dyeColor);
        }
        if (collisionDisabled && ("alpha_test".equals(renderMethod) || "alpha_test_single_sided".equals(renderMethod))) {
            return this.resolveNonSolid(id, emissive, dyeColor);
        }
        return -1;
    }

    private int resolveNonSolid(final String id, final boolean emissive, final String dyeColor) {
        if (id.contains("glowshroom")) {
            return this.resolveIdentifier("red".equals(dyeColor) || "pink".equals(dyeColor) ? "minecraft:crimson_fungus" : "minecraft:warped_fungus", Map.of());
        }
        if (id.contains("mushroom") || id.contains("eldercaps") || id.contains("elderspore")) {
            return this.resolveIdentifier("brown".equals(dyeColor) ? "minecraft:brown_mushroom" : "minecraft:red_mushroom", Map.of());
        }
        if (id.contains("fern")) {
            return this.resolveIdentifier("minecraft:fern", Map.of());
        }
        if (id.contains("grass") || id.contains("cat_tail")) {
            return this.resolveIdentifier("minecraft:short_grass", Map.of());
        }
        if (id.contains("thyme") || id.contains("snapdragon") || id.contains("flower") || id.contains("blossom")
            || id.contains("orchid") || id.contains("feybloom") || id.contains("feylina") || id.contains("lotus")) {
            final String flower = switch (dyeColor != null ? dyeColor : "") {
                case "blue", "cyan" -> "minecraft:cornflower";
                case "light_blue" -> "minecraft:blue_orchid";
                case "purple", "magenta" -> "minecraft:allium";
                case "pink" -> "minecraft:pink_tulip";
                case "yellow" -> "minecraft:dandelion";
                case "orange" -> "minecraft:orange_tulip";
                case "white", "light_gray" -> "minecraft:oxeye_daisy";
                default -> "minecraft:poppy";
            };
            return this.resolveIdentifier(flower, Map.of());
        }
        if (id.contains("cup") || id.contains("mug") || id.contains("pot")) {
            return this.resolveIdentifier("minecraft:flower_pot", Map.of());
        }
        if (emissive) {
            return this.resolveIdentifier("minecraft:torch", Map.of());
        }
        return this.resolveIdentifier("minecraft:short_grass", Map.of());
    }

    private int resolveSlab(final String id, final BedrockBlockState state, final String wood, final String dyeColor) {
        String type = "bottom";
        for (final Map.Entry<String, String> entry : state.properties().entrySet()) {
            final String key = stripNamespace(entry.getKey());
            if (key.contains("slab_type") || key.contains("vertical_half")) {
                if ("top".equals(entry.getValue()) || "upper".equals(entry.getValue())) {
                    type = "top";
                } else if ("double".equals(entry.getValue())) {
                    type = "double";
                }
            }
        }
        if (isTopHalf(state)) {
            type = "top";
        }
        final String slabId;
        if (wood != null) {
            slabId = "minecraft:" + wood + "_slab";
        } else if (id.contains("dark_prismarine")) {
            slabId = "minecraft:dark_prismarine_slab";
        } else if (id.contains("prismarine")) {
            slabId = "minecraft:prismarine_slab";
        } else if (id.contains("sandstone")) {
            slabId = "minecraft:sandstone_slab";
        } else if (id.contains("andesite")) {
            slabId = "minecraft:andesite_slab";
        } else if (id.contains("granite")) {
            slabId = "minecraft:granite_slab";
        } else if (id.contains("diorite")) {
            slabId = "minecraft:diorite_slab";
        } else if (id.contains("deepslate")) {
            slabId = "minecraft:cobbled_deepslate_slab";
        } else if (id.contains("stone_brick")) {
            slabId = "minecraft:stone_brick_slab";
        } else if (id.contains("brick")) {
            slabId = "minecraft:brick_slab";
        } else if (id.contains("copper")) {
            slabId = "minecraft:cut_copper_slab";
        } else if ("aqua".equals(dyeColor) || "cyan".equals(dyeColor) || id.contains("aqua")) {
            slabId = "minecraft:prismarine_brick_slab";
        } else if (id.contains("dirt") || id.contains("mud")) {
            slabId = "minecraft:mud_brick_slab";
        } else {
            slabId = "minecraft:smooth_stone_slab";
        }
        return this.resolveIdentifier(slabId, Map.of("type", type, "waterlogged", "false"));
    }

    private int resolveStairs(final String id, final BedrockBlockState state, final String wood, final String facing) {
        final String half = isTopHalf(state) ? "top" : "bottom";
        final String stairsId;
        if (wood != null) {
            stairsId = "minecraft:" + wood + "_stairs";
        } else if (id.contains("dark_prismarine")) {
            stairsId = "minecraft:dark_prismarine_stairs";
        } else if (id.contains("prismarine")) {
            stairsId = "minecraft:prismarine_stairs";
        } else if (id.contains("sandstone")) {
            stairsId = "minecraft:sandstone_stairs";
        } else if (id.contains("andesite")) {
            stairsId = "minecraft:andesite_stairs";
        } else if (id.contains("granite")) {
            stairsId = "minecraft:granite_stairs";
        } else if (id.contains("deepslate")) {
            stairsId = "minecraft:cobbled_deepslate_stairs";
        } else if (id.contains("stone_brick")) {
            stairsId = "minecraft:stone_brick_stairs";
        } else if (id.contains("brick")) {
            stairsId = "minecraft:brick_stairs";
        } else if (id.contains("snow")) {
            stairsId = "minecraft:quartz_stairs";
        } else if (id.contains("lunar") || id.contains("pale")) {
            stairsId = "minecraft:pale_oak_stairs";
        } else {
            stairsId = "minecraft:oak_stairs";
        }
        return this.resolveIdentifier(stairsId, Map.of("facing", facing, "half", half, "shape", "straight", "waterlogged", "false"));
    }

    private int resolveWall(final String id) {
        final String wallId;
        if (id.contains("andesite")) {
            wallId = "minecraft:andesite_wall";
        } else if (id.contains("granite")) {
            wallId = "minecraft:granite_wall";
        } else if (id.contains("diorite")) {
            wallId = "minecraft:diorite_wall";
        } else if (id.contains("sandstone")) {
            wallId = "minecraft:sandstone_wall";
        } else if (id.contains("prismarine")) {
            wallId = "minecraft:prismarine_wall";
        } else if (id.contains("deepslate")) {
            wallId = "minecraft:deepslate_brick_wall";
        } else if (id.contains("cobble") || id.contains("cobb")) {
            wallId = "minecraft:cobblestone_wall";
        } else if (id.contains("brick") && !id.contains("stone_brick")) {
            wallId = "minecraft:brick_wall";
        } else {
            wallId = "minecraft:stone_brick_wall";
        }
        return this.resolveIdentifier(wallId, Map.of(
            "east", "none", "north", "none", "south", "none", "up", "true", "waterlogged", "false", "west", "none"
        ));
    }

    private int resolveSolidMaterial(final String id, final String wood, final String dyeColor) {
        if (wood != null) {
            if (id.contains("log") || id.contains("wood") || id.contains("stump") || id.contains("pillar")) {
                final String logId = switch (wood) {
                    case "crimson", "warped" -> "minecraft:" + wood + "_stem";
                    case "bamboo" -> "minecraft:bamboo_block";
                    default -> "minecraft:" + wood + "_log";
                };
                return this.resolveIdentifier(logId, Map.of("axis", "y"));
            }
            return this.resolveIdentifier("minecraft:" + wood + "_planks", Map.of());
        }
        if (id.contains("dark_prismarine")) {
            return this.resolveIdentifier("minecraft:dark_prismarine", Map.of());
        }
        if (id.contains("prismarine")) {
            return this.resolveIdentifier("minecraft:prismarine_bricks", Map.of());
        }
        if (id.contains("andesite")) {
            return this.resolveIdentifier(id.contains("brick") ? "minecraft:polished_andesite" : "minecraft:andesite", Map.of());
        }
        if (id.contains("granite")) {
            return this.resolveIdentifier("minecraft:polished_granite", Map.of());
        }
        if (id.contains("diorite")) {
            return this.resolveIdentifier("minecraft:polished_diorite", Map.of());
        }
        if (id.contains("sandstone")) {
            return this.resolveIdentifier(id.contains("red") ? "minecraft:red_sandstone" : "minecraft:sandstone", Map.of());
        }
        if (id.contains("deepslate") || id.contains("shale")) {
            return this.resolveIdentifier("minecraft:deepslate_bricks", Map.of());
        }
        if (id.contains("asphalt")) {
            return this.resolveIdentifier("minecraft:gray_concrete", Map.of());
        }
        if (id.contains("cobble") || id.contains("cobb") || id.contains("rubble")) {
            return this.resolveIdentifier("minecraft:cobblestone", Map.of());
        }
        if (id.contains("stone_brick")) {
            return this.resolveIdentifier("minecraft:stone_bricks", Map.of());
        }
        if (id.contains("terracotta") || id.contains("roof_tile") || id.contains("rooftile") || id.contains("shingle")) {
            return this.resolveIdentifier(dyeColor != null ? "minecraft:" + dyeColor + "_terracotta" : "minecraft:terracotta", Map.of());
        }
        if (id.contains("brick")) {
            return this.resolveIdentifier("minecraft:bricks", Map.of());
        }
        if (id.contains("sand")) {
            return this.resolveIdentifier("minecraft:sand", Map.of());
        }
        if (id.contains("snow")) {
            return this.resolveIdentifier("minecraft:snow_block", Map.of());
        }
        if (id.contains("moss") && id.contains("dirt")) {
            return this.resolveIdentifier("minecraft:rooted_dirt", Map.of());
        }
        if (id.contains("moss")) {
            return this.resolveIdentifier("minecraft:moss_block", Map.of());
        }
        if (id.contains("dirt")) {
            return this.resolveIdentifier("minecraft:coarse_dirt", Map.of());
        }
        if (id.contains("stone")) {
            return this.resolveIdentifier("minecraft:smooth_stone", Map.of());
        }
        if (id.contains("plank") || id.contains("panel") || id.contains("skirting") || id.contains("table")
            || id.contains("crate") || id.contains("barrel") || id.contains("shelf") || id.contains("sign")) {
            return this.resolveIdentifier("minecraft:oak_planks", Map.of());
        }
        if (dyeColor != null) {
            final String suffix = id.contains("wool") || id.contains("gift") || id.contains("bear") || id.contains("carpet")
                ? "_wool" : "_concrete";
            return this.resolveIdentifier("minecraft:" + dyeColor + suffix, Map.of());
        }
        return -1;
    }

    private int resolveIdentifier(final String namespacedId, final Map<String, String> preferredProperties) {
        final BlockState exact = new BlockState(Key.stripMinecraftNamespace(namespacedId), preferredProperties);
        final Integer exactId = this.javaBlockStates.get(exact);
        if (exactId != null) {
            return exactId;
        }
        final List<Map.Entry<BlockState, Integer>> entries = this.javaStatesByIdentifier.get(namespacedId);
        if (entries == null || entries.isEmpty()) {
            return -1;
        }
        Map.Entry<BlockState, Integer> best = entries.get(0);
        int bestScore = -1;
        for (final Map.Entry<BlockState, Integer> entry : entries) {
            int score = 0;
            final Map<String, String> props = entry.getKey().properties();
            for (final Map.Entry<String, String> pref : preferredProperties.entrySet()) {
                if (pref.getValue().equals(props.get(pref.getKey()))) {
                    score += 4;
                }
            }
            if ("false".equals(props.get("waterlogged"))) {
                score += 2;
            }
            if ("true".equals(props.get("persistent"))) {
                score += 1;
            }
            if (score > bestScore) {
                bestScore = score;
                best = entry;
            }
        }
        return best.getValue();
    }

    private static CompiledDefinition compileDefinition(final CompoundTag definition) {
        final String archetype = definition.get("vanilla_block_data") instanceof CompoundTag vanilla
            && vanilla.get("block_archetype") instanceof CompoundTag blockArchetype
            && blockArchetype.get("type") instanceof StringTag type
            ? type.getValue() : null;
        final CompoundTag base = definition.get("components") instanceof CompoundTag components ? normalizeComponents(components) : new CompoundTag();
        final List<Permutation> permutations = new ArrayList<>();
        final ListTag<CompoundTag> rawPermutations = definition.getListTag("permutations", CompoundTag.class);
        if (rawPermutations != null) {
            for (final CompoundTag permutation : rawPermutations) {
                if (permutation.get("condition") instanceof StringTag conditionTag && permutation.get("components") instanceof CompoundTag overlay) {
                    try {
                        permutations.add(new Permutation(MoLangEngine.parse(conditionTag.getValue()), normalizeComponents(overlay)));
                    } catch (final Throwable ignored) {
                        // Ignore unparseable MoLang expressions and keep base components.
                    }
                }
            }
        }
        return new CompiledDefinition(archetype, base, List.copyOf(permutations));
    }

    private static CompoundTag normalizeComponents(final CompoundTag source) {
        final CompoundTag normalized = new CompoundTag();
        for (final Map.Entry<String, Tag> entry : source) {
            normalized.put(Key.namespaced(entry.getKey()), entry.getValue().copy());
        }
        return normalized;
    }

    private static boolean isCollisionDisabled(final Tag collision) {
        if (collision instanceof ByteTag byteTag) {
            return byteTag.asByte() == 0;
        }
        if (collision instanceof CompoundTag compound) {
            if (compound.get("enabled") instanceof ByteTag enabled && enabled.asByte() == 0) {
                return true;
            }
            if (compound.get("boxes") instanceof ListTag<?> boxes && boxes.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static float collisionHeight(final Tag collision, final boolean disabled) {
        if (disabled) {
            return 0F;
        }
        if (collision instanceof CompoundTag compound) {
            if (compound.get("boxes") instanceof ListTag<?> boxes && !boxes.isEmpty()) {
                float maxY = 0F;
                for (final Tag boxTag : boxes) {
                    if (boxTag instanceof CompoundTag box && box.get("maxY") instanceof NumberTag number) {
                        maxY = Math.max(maxY, number.asFloat() / 16F);
                    }
                }
                return maxY;
            }
            if (compound.get("size") instanceof ListTag<?> size && size.size() >= 2 && size.get(1) instanceof NumberTag height) {
                return height.asFloat() / 16F;
            }
        }
        return 1F;
    }

    private static int emissionLevel(final CompoundTag components) {
        if (components.get("minecraft:light_emission") instanceof CompoundTag light
            && light.get("emission") instanceof NumberTag emission) {
            return emission.asInt();
        }
        return 0;
    }

    private static String primaryRenderMethod(final CompoundTag components) {
        if (!(components.get("minecraft:material_instances") instanceof CompoundTag instances)) {
            return "opaque";
        }
        final CompoundTag materials = instances.get("materials") instanceof CompoundTag nested ? nested : instances;
        for (final String key : List.of("*", "up", "north", "south", "east", "west", "down")) {
            if (materials.get(key) instanceof CompoundTag material && material.get("render_method") instanceof StringTag method) {
                return method.getValue().toLowerCase(Locale.ROOT);
            }
        }
        for (final Map.Entry<String, Tag> entry : materials) {
            if (entry.getValue() instanceof CompoundTag material && material.get("render_method") instanceof StringTag method) {
                return method.getValue().toLowerCase(Locale.ROOT);
            }
        }
        return "opaque";
    }

    private static String geometryIdentifier(final CompoundTag components) {
        final Tag geometry = components.get("minecraft:geometry");
        if (geometry instanceof StringTag name) {
            return name.getValue().toLowerCase(Locale.ROOT);
        }
        if (geometry instanceof CompoundTag compound && compound.get("identifier") instanceof StringTag name) {
            return name.getValue().toLowerCase(Locale.ROOT);
        }
        return "";
    }

    private static String detectColor(final String id, final Tag mapColor) {
        if (id.contains("light_blue")) {
            return "light_blue";
        }
        if (id.contains("light_gray") || id.contains("light_grey")) {
            return "light_gray";
        }
        for (final String color : List.of(
            "white", "orange", "magenta", "yellow", "lime", "pink", "gray",
            "cyan", "purple", "blue", "brown", "green", "red", "black"
        )) {
            if (id.contains(color)) {
                return color;
            }
        }
        if (id.contains("grey")) {
            return "gray";
        }
        if (id.contains("aqua")) {
            return "cyan";
        }
        if (id.contains("sunset") || id.contains("amber")) {
            return "orange";
        }
        if (id.contains("amethyst") || id.contains("lilac")) {
            return "purple";
        }
        if (id.contains("emerald")) {
            return "lime";
        }
        if (id.contains("crimson")) {
            return "red";
        }
        if (id.contains("tan") || id.contains("cream")) {
            return "white";
        }
        if (mapColor instanceof StringTag hexTag) {
            final String hex = hexTag.getValue().startsWith("#") ? hexTag.getValue().substring(1) : hexTag.getValue();
            if (hex.length() == 6 || hex.length() == 8) {
                try {
                    final int rgb = Integer.parseUnsignedInt(hex.substring(0, 6), 16);
                    return nearestDyeColor((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
                } catch (final NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String nearestDyeColor(final int r, final int g, final int b) {
        String bestName = null;
        int bestDistance = Integer.MAX_VALUE;
        for (final ColorEntry color : DYE_COLORS) {
            final int dr = r - color.r();
            final int dg = g - color.g();
            final int db = b - color.b();
            final int distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                bestName = color.name();
            }
        }
        return bestName;
    }

    private static String detectWood(final String id) {
        if (id.contains("dark_oak")) {
            return "dark_oak";
        }
        if (id.contains("pale_oak") || id.contains("pale_")) {
            return "pale_oak";
        }
        if (id.contains("cherry") || id.contains("sakura")) {
            return "cherry";
        }
        for (final String wood : List.of("oak", "spruce", "birch", "jungle", "acacia", "mangrove", "bamboo", "crimson", "warped")) {
            if (id.contains(wood)) {
                return wood;
            }
        }
        if (id.contains("elderwood")) {
            return "dark_oak";
        }
        return null;
    }

    private static String detectFacing(final BedrockBlockState state) {
        for (final Map.Entry<String, String> entry : state.properties().entrySet()) {
            final String key = stripNamespace(entry.getKey());
            if (key.contains("facing") || key.contains("cardinal_direction") || key.equals("block_face")) {
                final String val = entry.getValue().toLowerCase(Locale.ROOT);
                return switch (val) {
                    case "north", "south", "east", "west" -> val;
                    case "2" -> "north";
                    case "3" -> "south";
                    case "4" -> "west";
                    case "5" -> "east";
                    case "0" -> "south";
                    case "1" -> "west";
                    default -> "north";
                };
            }
        }
        return "north";
    }

    private static boolean isTopHalf(final BedrockBlockState state) {
        for (final Map.Entry<String, String> entry : state.properties().entrySet()) {
            final String key = stripNamespace(entry.getKey());
            final String val = entry.getValue().toLowerCase(Locale.ROOT);
            if ((key.contains("top") || key.contains("inverted") || key.contains("upside_down")) && ("1".equals(val) || "true".equals(val))) {
                return true;
            }
            if ((key.contains("half") || key.contains("vertical_half")) && ("top".equals(val) || "upper".equals(val))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTrueProperty(final BedrockBlockState state, final String token) {
        for (final Map.Entry<String, String> entry : state.properties().entrySet()) {
            if (stripNamespace(entry.getKey()).contains(token)) {
                final String val = entry.getValue().toLowerCase(Locale.ROOT);
                return "1".equals(val) || "true".equals(val);
            }
        }
        return false;
    }

    private static String stripNamespace(final String key) {
        final int idx = key.indexOf(':');
        return (idx >= 0 ? key.substring(idx + 1) : key).toLowerCase(Locale.ROOT);
    }

    private record ColorEntry(String name, int r, int g, int b) {
    }

    private record Permutation(List<Expression> condition, CompoundTag components) {
    }

    private record CompiledDefinition(String archetype, CompoundTag base, List<Permutation> permutations) {

        private CompoundTag resolve(final CompoundTag states) {
            final CompoundTag components = this.base.copy();
            if (this.permutations.isEmpty() || states == null) {
                return components;
            }
            final Scope scope = Scope.create();
            final MutableObjectBinding queries = new MutableObjectBinding();
            final Function<Void> property = (context, arguments) -> {
                final Value argument = arguments.next().eval();
                final Tag value = argument == null ? null : states.get(argument.getAsString());
                return value == null ? Value.nil() : Value.of(value.getValue());
            };
            queries.set("block_property", property);
            queries.set("block_state", property);
            queries.block();
            scope.set("query", queries);
            scope.set("q", queries);
            scope.readOnly(true);
            for (final Permutation permutation : this.permutations) {
                try {
                    if (MoLangEngine.eval(scope, permutation.condition()).getAsNumber() != 0) {
                        for (final Map.Entry<String, Tag> entry : permutation.components()) {
                            components.put(entry.getKey(), entry.getValue().copy());
                        }
                    }
                } catch (final Throwable ignored) {
                    // Keep base/earlier components when an expression fails.
                }
            }
            return components;
        }

    }

}
