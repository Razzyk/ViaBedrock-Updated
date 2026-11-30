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
package net.raphimc.viabedrock.api.resourcepack.definition;

import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

public class AnimationDefinitions {

    private final Map<String, AnimationDefinition> animations = new HashMap<>();

    public AnimationDefinitions(final ResourcePackStorage resourcePackStorage) {
        for (ResourcePack pack : resourcePackStorage.getPackStackBottomToTop()) {
            for (String path : pack.content().getFilesDeep("animations/", ".json")) {
                try {
                    final JsonObject root = pack.content().getJson(path);
                    if (root == null || !root.has("animations") || !root.get("animations").isJsonObject()) {
                        continue;
                    }
                    final JsonObject animationMap = root.getAsJsonObject("animations");
                    for (Map.Entry<String, JsonElement> entry : animationMap.entrySet()) {
                        if (!entry.getValue().isJsonObject()) {
                            continue;
                        }
                        final AnimationDefinition definition = parseAnimation(entry.getKey(), entry.getValue().getAsJsonObject());
                        if (definition != null) {
                            this.animations.put(entry.getKey(), definition);
                        }
                    }
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to parse animation definition " + path + " in pack " + pack.key(), e);
                }
            }
        }
    }

    public AnimationDefinition get(final String identifier) {
        return this.animations.get(identifier);
    }

    public Map<String, AnimationDefinition> animations() {
        return Collections.unmodifiableMap(this.animations);
    }

    private static AnimationDefinition parseAnimation(final String name, final JsonObject obj) {
        boolean loop = false;
        boolean holdOnLastFrame = false;
        if (obj.has("loop")) {
            final JsonElement loopEl = obj.get("loop");
            if (loopEl.isJsonPrimitive()) {
                if (loopEl.getAsJsonPrimitive().isBoolean()) {
                    loop = loopEl.getAsBoolean();
                } else if (loopEl.getAsJsonPrimitive().isString()) {
                    final String value = loopEl.getAsString();
                    loop = "true".equalsIgnoreCase(value);
                    holdOnLastFrame = "hold_on_last_frame".equalsIgnoreCase(value);
                }
            }
        }

        float length = obj.has("animation_length") && obj.get("animation_length").isJsonPrimitive()
            ? obj.get("animation_length").getAsFloat() : 0F;

        final Map<String, BoneTimeline> bones = new LinkedHashMap<>();
        if (obj.has("bones") && obj.get("bones").isJsonObject()) {
            for (Map.Entry<String, JsonElement> boneEntry : obj.getAsJsonObject("bones").entrySet()) {
                if (!boneEntry.getValue().isJsonObject()) {
                    continue;
                }
                final JsonObject boneObj = boneEntry.getValue().getAsJsonObject();
                final List<Keyframe> position = parseChannel(boneObj.get("position"), 0F);
                final List<Keyframe> rotation = parseChannel(boneObj.get("rotation"), 0F);
                final List<Keyframe> scale = parseChannel(boneObj.get("scale"), 1F);
                length = Math.max(length, maxTime(position));
                length = Math.max(length, maxTime(rotation));
                length = Math.max(length, maxTime(scale));
                if (!position.isEmpty() || !rotation.isEmpty() || !scale.isEmpty()) {
                    bones.put(boneEntry.getKey(), new BoneTimeline(position, rotation, scale));
                }
            }
        }
        return new AnimationDefinition(name, loop, holdOnLastFrame, length, Collections.unmodifiableMap(bones));
    }

    private static List<Keyframe> parseChannel(final JsonElement element, final float defaultScalar) {
        if (element == null || element.isJsonNull()) {
            return List.of();
        }
        final float[] staticVec = parseVec3(element, defaultScalar);
        if (staticVec != null) {
            return List.of(new Keyframe(0F, staticVec[0], staticVec[1], staticVec[2]));
        }
        if (!element.isJsonObject()) {
            return List.of();
        }
        final List<Keyframe> frames = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            final float time;
            try {
                time = Float.parseFloat(entry.getKey());
            } catch (final NumberFormatException ignored) {
                continue;
            }
            JsonElement target = entry.getValue();
            if (target.isJsonObject()) {
                final JsonObject kfObj = target.getAsJsonObject();
                if (kfObj.has("post")) {
                    target = kfObj.get("post");
                } else if (kfObj.has("pre")) {
                    target = kfObj.get("pre");
                }
            }
            final float[] vec = parseVec3(target, defaultScalar);
            if (vec != null) {
                frames.add(new Keyframe(time, vec[0], vec[1], vec[2]));
            }
        }
        frames.sort(Comparator.comparingDouble(Keyframe::time));
        return List.copyOf(frames);
    }

    private static float[] parseVec3(final JsonElement element, final float defaultScalar) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            final float value = element.getAsFloat();
            return new float[] {value, value, value};
        }
        if (element.isJsonArray()) {
            final JsonArray array = element.getAsJsonArray();
            if (array.size() == 3) {
                return new float[] {
                    parseComponent(array.get(0), defaultScalar),
                    parseComponent(array.get(1), defaultScalar),
                    parseComponent(array.get(2), defaultScalar)
                };
            }
        }
        return null;
    }

    private static float parseComponent(final JsonElement element, final float fallback) {
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            return element.getAsFloat();
        }
        return fallback;
    }

    private static float maxTime(final List<Keyframe> frames) {
        return frames.isEmpty() ? 0F : frames.get(frames.size() - 1).time();
    }

    public record Keyframe(float time, float x, float y, float z) {

    }

    public record BoneTimeline(List<Keyframe> position, List<Keyframe> rotation, List<Keyframe> scale) {

        public float[] samplePosition(final float time) {
            return sample(this.position, time, 0F);
        }

        public float[] sampleRotation(final float time) {
            return sample(this.rotation, time, 0F);
        }

        public float[] sampleScale(final float time) {
            return sample(this.scale, time, 1F);
        }

        private static float[] sample(final List<Keyframe> frames, final float time, final float identity) {
            if (frames.isEmpty()) {
                return new float[] {identity, identity, identity};
            }
            if (frames.size() == 1 || time <= frames.get(0).time()) {
                final Keyframe first = frames.get(0);
                return new float[] {first.x(), first.y(), first.z()};
            }
            final Keyframe last = frames.get(frames.size() - 1);
            if (time >= last.time()) {
                return new float[] {last.x(), last.y(), last.z()};
            }
            for (int i = 0; i < frames.size() - 1; i++) {
                final Keyframe a = frames.get(i);
                final Keyframe b = frames.get(i + 1);
                if (time >= a.time() && time <= b.time()) {
                    final float span = b.time() - a.time();
                    final float t = span <= 1e-6F ? 0F : (time - a.time()) / span;
                    return new float[] {
                        a.x() + (b.x() - a.x()) * t,
                        a.y() + (b.y() - a.y()) * t,
                        a.z() + (b.z() - a.z()) * t
                    };
                }
            }
            return new float[] {last.x(), last.y(), last.z()};
        }

    }

    public record PoseTransform(float tx, float ty, float tz, float rx, float ry, float rz, float sx, float sy, float sz) {

        public static final PoseTransform IDENTITY = new PoseTransform(0F, 0F, 0F, 0F, 0F, 0F, 1F, 1F, 1F);

    }

    public record AnimationDefinition(String name, boolean loop, boolean holdOnLastFrame, float length, Map<String, BoneTimeline> bones) {

        public boolean isFinished(final float elapsedSeconds) {
            return !this.loop && !this.holdOnLastFrame && this.length > 0F && elapsedSeconds >= this.length;
        }

        public PoseTransform sampleRootPose(final float elapsedSeconds) {
            if (this.bones.isEmpty()) {
                return PoseTransform.IDENTITY;
            }
            final float time;
            if (this.length <= 0F) {
                time = 0F;
            } else if (this.loop) {
                time = elapsedSeconds % this.length;
            } else {
                time = Math.min(elapsedSeconds, this.length);
            }

            BoneTimeline root = this.bones.get("root");
            if (root == null) {
                root = this.bones.get("body");
            }
            if (root == null) {
                root = this.bones.values().iterator().next();
            }
            final float[] pos = root.samplePosition(time);
            final float[] rot = root.sampleRotation(time);
            final float[] scale = root.sampleScale(time);
            return new PoseTransform(pos[0] / 16F, pos[1] / 16F, pos[2] / 16F, rot[0], rot[1], rot[2], scale[0], scale[1], scale[2]);
        }

    }

}
