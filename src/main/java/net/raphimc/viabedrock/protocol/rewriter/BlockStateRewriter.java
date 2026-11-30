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

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.viaversion.api.connection.StorableObject;
import com.viaversion.viaversion.libs.fastutil.ints.Int2IntMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2IntOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.ints.IntLinkedOpenHashSet;
import com.viaversion.viaversion.libs.fastutil.ints.IntSortedSet;
import com.viaversion.viaversion.libs.fastutil.objects.Object2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.objects.Object2ObjectOpenHashMap;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.chunk.blockstate.BlockStateSanitizer;
import net.raphimc.viabedrock.api.chunk.blockstate.RuntimeBlockPalette;
import net.raphimc.viabedrock.api.model.BedrockBlockState;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.api.util.BlockStateHasher;
import net.raphimc.viabedrock.api.util.HashedPaletteComparator;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.model.BlockProperties;
import net.raphimc.viabedrock.protocol.model.CustomBlockStates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Collectors;

public class BlockStateRewriter implements StorableObject {

    private final Int2IntMap blockStateIdMappings = new Int2IntOpenHashMap(); // Bedrock -> Java
    private final Int2IntMap legacyBlockStateIdMappings = new Int2IntOpenHashMap(); // Bedrock -> Bedrock
    private final RuntimeBlockPalette palette;
    private final Object2ObjectMap<String, IntSortedSet> validBlockStates = new Object2ObjectOpenHashMap<>(); // Bedrock -> Bedrock
    private final Int2ObjectMap<String> blockStateTags = new Int2ObjectOpenHashMap<>(); // Bedrock
    private final Map<Integer, BlockState> unmappedServerStates = new LinkedHashMap<>();
    private final BlockStateSanitizer blockStateSanitizer;

    public BlockStateRewriter(final BlockProperties[] blockProperties, final boolean hashedRuntimeBlockIds) {
        this.blockStateIdMappings.defaultReturnValue(-1);
        this.legacyBlockStateIdMappings.defaultReturnValue(-1);

        final List<BedrockBlockState> bedrockBlockStates = this.getBedrockBlockStates(blockProperties);
        final Map<BlockState, Integer> javaBlockStates = BedrockProtocol.MAPPINGS.getJavaBlockStates();
        final Map<BlockState, BlockState> bedrockToJavaBlockStates = BedrockProtocol.MAPPINGS.getBedrockToJavaBlockStates();
        final Map<String, String> blockTags = BedrockProtocol.MAPPINGS.getBedrockCustomBlockTags();
        final Set<String> bedrockBlockIdentifiers = bedrockBlockStates.stream().map(BedrockBlockState::namespacedIdentifier).collect(Collectors.toSet());
        final List<BedrockBlockState> customBlockStates = new ArrayList<>();

        final Map<String, CompoundTag> effectiveBlockProperties = new HashMap<>();
        for (final BlockProperties blockProperty : blockProperties) {
            final String identifier = blockProperty.name().toLowerCase(Locale.ROOT);
            if (bedrockBlockIdentifiers.contains(identifier)) {
                continue; // Bedrock client does not allow overriding vanilla block states
            }

            if (!effectiveBlockProperties.containsKey(identifier)) {
                effectiveBlockProperties.put(identifier, blockProperty.properties());
            }
        }

        for (final Map.Entry<String, CompoundTag> blockProperty : effectiveBlockProperties.entrySet()) {
            if (!(blockProperty.getValue().get("vanilla_block_data") instanceof CompoundTag)) { // Bedrock client ignores blocks without this tag
                continue;
            }

            for (final CompoundTag combination : CustomBlockStates.expand(blockProperty.getValue())) {
                final CompoundTag blockStateTag = new CompoundTag();
                blockStateTag.putString("name", blockProperty.getKey());
                blockStateTag.put("states", combination);
                blockStateTag.putInt("network_id", BlockStateHasher.hash(blockStateTag));

                customBlockStates.add(BedrockBlockState.fromNbt(blockStateTag));
            }
        }

        bedrockBlockStates.addAll(customBlockStates);
        bedrockBlockStates.sort((a, b) -> HashedPaletteComparator.INSTANCE.compare(a.namespacedIdentifier(), b.namespacedIdentifier()));
        this.palette = new RuntimeBlockPalette(bedrockBlockStates, hashedRuntimeBlockIds);

        final CustomBlockFallbackResolver fallbackResolver = effectiveBlockProperties.isEmpty()
            ? null
            : new CustomBlockFallbackResolver(javaBlockStates, effectiveBlockProperties);
        final int infoUpdateJavaId = javaBlockStates.get(bedrockToJavaBlockStates.get(BedrockBlockState.INFO_UPDATE));

        for (final RuntimeBlockPalette.Registration registration : this.palette.registrations()) {
            final BedrockBlockState bedrockBlockState = registration.state();
            final int bedrockId = registration.identifier();
            this.validBlockStates.computeIfAbsent(bedrockBlockState.namespacedIdentifier(), k -> new IntLinkedOpenHashSet()).add(bedrockId);

            if (blockTags.containsKey(bedrockBlockState.namespacedIdentifier())) {
                this.blockStateTags.put(bedrockId, blockTags.get(bedrockBlockState.namespacedIdentifier()));
            }

            final BlockState geyserJavaState = GeyserBuiltInBlocks.javaState(bedrockBlockState);
            if (bedrockToJavaBlockStates.containsKey(bedrockBlockState)) {
                final int javaId = javaBlockStates.get(bedrockToJavaBlockStates.get(bedrockBlockState));
                this.blockStateIdMappings.put(bedrockId, javaId);
            } else if (geyserJavaState != null && javaBlockStates.containsKey(geyserJavaState)) {
                this.blockStateIdMappings.put(bedrockId, javaBlockStates.get(geyserJavaState).intValue());
            } else if (effectiveBlockProperties.containsKey(bedrockBlockState.namespacedIdentifier())) {
                this.unmappedServerStates.put(bedrockId, bedrockBlockState);
                final int fallbackJavaId = fallbackResolver != null ? fallbackResolver.resolve(bedrockBlockState) : infoUpdateJavaId;
                this.blockStateIdMappings.put(bedrockId, fallbackJavaId != -1 ? fallbackJavaId : infoUpdateJavaId);
            } else {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing bedrock -> java block state mapping: " + bedrockBlockState.toBlockStateString());
                this.blockStateIdMappings.put(bedrockId, infoUpdateJavaId);
            }
        }

        for (final Int2ObjectMap.Entry<BedrockBlockState> entry : BedrockProtocol.MAPPINGS.getBedrockLegacyBlockStates().int2ObjectEntrySet()) {
            final int legacyId = entry.getIntKey() >> 6;
            final int legacyData = entry.getIntKey() & 63;
            if (legacyData > 15) {
                continue; // Dirty hack Mojang did in 1.12. Can be ignored safely as those values can't be used in chunk packets.
            }

            this.legacyBlockStateIdMappings.put(legacyId << 4 | legacyData & 15, this.palette.identifier(entry.getValue()));
        }

        this.blockStateSanitizer = new BlockStateSanitizer(bedrockBlockStates);
    }

    public Map<Integer, BlockState> unmappedServerStates() {
        return Collections.unmodifiableMap(this.unmappedServerStates);
    }

    public void applyServerBlockVisuals(final Map<Integer, Integer> visualStates) {
        visualStates.forEach((bedrockId, javaId) -> {
            if (this.unmappedServerStates.containsKey(bedrockId)) {
                this.blockStateIdMappings.put(bedrockId.intValue(), javaId.intValue());
            }
        });
    }

    private List<BedrockBlockState> getBedrockBlockStates(final BlockProperties[] definitions) {
        final Set<String> registered = new HashSet<>();
        for (final BlockProperties definition : definitions) {
            if (definition.properties().contains("vanilla_block_data")) {
                registered.add(definition.name().toLowerCase(Locale.ROOT));
            }
        }
        final List<BedrockBlockState> states = new ArrayList<>(BedrockProtocol.MAPPINGS.getBedrockBlockStates().size());
        for (final BedrockBlockState state : BedrockProtocol.MAPPINGS.getBedrockBlockStates()) {
            if (!BedrockProtocol.MAPPINGS.getBedrockDataDrivenBlocks().contains(state.namespacedIdentifier()) || registered.contains(state.namespacedIdentifier())) {
                states.add(state);
            }
        }
        return states;
    }

    public int bedrockId(final CompoundTag bedrockBlockStateTag) {
        final CompoundTag bedrockBlockStateTagClone = bedrockBlockStateTag.copy();
        try {
            BedrockProtocol.MAPPINGS.getBedrockBlockStateUpgrader().upgradeToLatest(bedrockBlockStateTagClone);
            this.blockStateSanitizer.sanitize(bedrockBlockStateTagClone);

            return this.bedrockId(BedrockBlockState.fromNbt(bedrockBlockStateTagClone));
        } catch (final Throwable e) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Error while rewriting block state tag: " + bedrockBlockStateTag, e);
            return this.bedrockId(BedrockBlockState.AIR);
        }
    }

    public int bedrockId(final BlockState bedrockBlockState) {
        return this.palette.identifier(bedrockBlockState);
    }

    public BlockState blockState(final int bedrockBlockStateId) {
        return this.palette.state(bedrockBlockStateId);
    }

    public int bedrockId(final int legacyBlockStateId) {
        return this.legacyBlockStateIdMappings.get(legacyBlockStateId);
    }

    public int javaId(final int bedrockBlockStateId) {
        final int direct = this.blockStateIdMappings.get(bedrockBlockStateId);
        if (direct != -1) {
            return direct;
        }
        final int resolved = this.palette.resolveId(bedrockBlockStateId);
        return resolved != bedrockBlockStateId ? this.blockStateIdMappings.get(resolved) : -1;
    }

    public int waterlog(final int javaBlockStateId) {
        if (BedrockProtocol.MAPPINGS.getJavaPreWaterloggedBlockStates().contains(javaBlockStateId)) {
            return javaBlockStateId;
        }

        final BlockState javaBlockState = BedrockProtocol.MAPPINGS.getJavaBlockStates().inverse().get(javaBlockStateId);
        if (javaBlockState == null) {
            return -1;
        }
        return BedrockProtocol.MAPPINGS.getJavaBlockStates().getOrDefault(javaBlockState.withProperty("waterlogged", "true"), -1);
    }

    public IntSortedSet validBlockStates(final String bedrockBlockIdentifier) {
        return this.validBlockStates.get(bedrockBlockIdentifier);
    }

    public String tag(final int bedrockBlockStateId) {
        return this.blockStateTags.get(this.palette.resolveId(bedrockBlockStateId));
    }

}
