package net.raphimc.viabedrock.generator;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BlockLightDataDumper {

    private static final Direction[] FACES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    static CompoundTag dump() {
        final List<VoxelShape> shapes = new ArrayList<>();
        shapes.add(Shapes.empty());
        final Map<List<Integer>, Integer> facesByIndex = new LinkedHashMap<>();
        facesByIndex.put(List.of(0, 0, 0, 0, 0, 0), 0);
        final int[] states = new int[Block.BLOCK_STATE_REGISTRY.size()];
        for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
            final List<Integer> faces = new ArrayList<>(FACES.length);
            for (Direction face : FACES) {
                faces.add(findShape(shapes, LightEngine.getOcclusionShape(state, face)));
            }
            final int faceIndex = facesByIndex.computeIfAbsent(faces, ignored -> facesByIndex.size());
            final int dampening = Math.min(15, state.getLightDampening());
            states[Block.BLOCK_STATE_REGISTRY.getId(state)] = (faceIndex << 8) | (state.getLightEmission() << 4) | dampening;
        }

        final int[] faces = new int[facesByIndex.size() * FACES.length];
        facesByIndex.forEach((shapeSet, index) -> {
            for (int i = 0; i < FACES.length; i++) {
                faces[index * FACES.length + i] = shapeSet.get(i);
            }
        });
        final int shapeCount = shapes.size();
        final BitSet occlusion = new BitSet(shapeCount * shapeCount);
        for (int i = 0; i < shapeCount; i++) {
            for (int j = i; j < shapeCount; j++) {
                if (Shapes.faceShapeOccludes(shapes.get(i), shapes.get(j))) {
                    occlusion.set(i * shapeCount + j);
                    occlusion.set(j * shapeCount + i);
                }
            }
        }
        final CompoundTag data = new CompoundTag();
        data.putIntArray("states", states);
        data.putIntArray("faces", faces);
        data.putInt("shape_count", shapeCount);
        data.putLongArray("occlusion", occlusion.toLongArray());
        return data;
    }

    private static int findShape(final List<VoxelShape> shapes, final VoxelShape shape) {
        if (shape.isEmpty()) {
            return 0;
        }
        for (int i = 1; i < shapes.size(); i++) {
            final VoxelShape candidate = shapes.get(i);
            if (candidate == shape || !Shapes.joinIsNotEmpty(candidate, shape, BooleanOp.NOT_SAME)) {
                return i;
            }
        }
        shapes.add(shape);
        return shapes.size() - 1;
    }

    private BlockLightDataDumper() {
    }
}
