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
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.connection.StorableObject;
import net.raphimc.viabedrock.api.resourcepack.definition.FogDefinitions.FogDistance;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.HudElement;
import net.raphimc.viabedrock.protocol.model.Position2f;
import net.raphimc.viabedrock.protocol.model.Position3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientVisualsStorage implements StorableObject {

    private volatile int hiddenHud;
    private volatile List<CameraShake> cameraShakes = List.of();
    private volatile Map<String, FogDistance> fog = Map.of();
    private volatile List<CameraPreset> cameraPresets = List.of();
    private volatile CameraState cameraState;
    private volatile CameraFade cameraFade;
    private volatile CameraFov cameraFov;
    private final Map<Integer, ActiveEmote> activeEmotes = new ConcurrentHashMap<>();
    private final Map<Integer, List<UUID>> playerEmotes = new ConcurrentHashMap<>();

    public void setHudVisibility(final int elements, final boolean hidden) {
        this.hiddenHud = hidden ? this.hiddenHud | elements : this.hiddenHud & ~elements;
    }

    public boolean isHudHidden(final HudElement element) {
        return (this.hiddenHud & (1 << element.getValue())) != 0;
    }

    public List<CameraShake> cameraShakes() {
        return this.cameraShakes;
    }

    public void addCameraShake(final float intensity, final float duration, final boolean rotational) {
        if (!Float.isFinite(intensity) || !Float.isFinite(duration) || intensity <= 0 || duration <= 0) {
            return;
        }
        final long now = System.nanoTime();
        final List<CameraShake> active = new ArrayList<>();
        for (CameraShake shake : this.cameraShakes) {
            if (shake.remaining(now) > 0) {
                active.add(shake);
            }
        }
        active.add(new CameraShake(Math.min(4F, intensity), duration, rotational, now));
        this.cameraShakes = List.copyOf(active);
    }

    public void stopCameraShake() {
        this.cameraShakes = List.of();
    }

    public void setFog(final Map<String, FogDistance> fog) {
        this.fog = Map.copyOf(fog);
    }

    public FogDistance fog(final String medium) {
        return this.fog.get(medium);
    }

    public void setCameraPresets(final List<CameraPreset> presets) {
        this.cameraPresets = List.copyOf(presets);
    }

    public List<CameraPreset> cameraPresets() {
        return this.cameraPresets;
    }

    public CameraPreset resolveCameraPreset(final int index) {
        final List<CameraPreset> presets = this.cameraPresets;
        if (index < 0 || index >= presets.size()) {
            return null;
        }
        final Map<String, CameraPreset> byName = new HashMap<>();
        for (CameraPreset preset : presets) {
            byName.put(preset.name(), preset);
        }
        final CameraPreset current = presets.get(index);
        Float posX = current.posX();
        Float posY = current.posY();
        Float posZ = current.posZ();
        Float rotX = current.rotX();
        Float rotY = current.rotY();
        Position2f viewOffset = current.viewOffset();
        Position3f entityOffset = current.entityOffset();
        Float radius = current.radius();
        Float minYawLimit = current.minYawLimit();
        Float maxYawLimit = current.maxYawLimit();

        final String name = current.name();
        String parentName = current.parent();
        int depth = 0;
        while (parentName != null && !parentName.isEmpty() && depth++ < 8) {
            final CameraPreset parent = byName.get(parentName);
            if (parent == null) {
                break;
            }
            if (posX == null) {
                posX = parent.posX();
            }
            if (posY == null) {
                posY = parent.posY();
            }
            if (posZ == null) {
                posZ = parent.posZ();
            }
            if (rotX == null) {
                rotX = parent.rotX();
            }
            if (rotY == null) {
                rotY = parent.rotY();
            }
            if (viewOffset == null) {
                viewOffset = parent.viewOffset();
            }
            if (entityOffset == null) {
                entityOffset = parent.entityOffset();
            }
            if (radius == null) {
                radius = parent.radius();
            }
            if (minYawLimit == null) {
                minYawLimit = parent.minYawLimit();
            }
            if (maxYawLimit == null) {
                maxYawLimit = parent.maxYawLimit();
            }
            parentName = parent.parent();
        }
        return new CameraPreset(name, current.parent(), posX, posY, posZ, rotX, rotY, viewOffset, entityOffset, radius, minYawLimit, maxYawLimit);
    }

    public CameraState cameraState() {
        return this.cameraState;
    }

    public void applyCameraSet(final int presetIndex, final Position3f position, final Position2f rotation,
                               final Position3f facing, final Position2f viewOffset, final Position3f entityOffset,
                               final int easeType, final float easeDuration) {
        final CameraPreset preset = this.resolveCameraPreset(presetIndex);
        final String presetName = preset != null ? preset.name() : "minecraft:free";
        final Position3f resolvedPosition = position != null ? position
            : (preset != null && preset.posX() != null && preset.posY() != null && preset.posZ() != null
                ? new Position3f(preset.posX(), preset.posY(), preset.posZ()) : null);
        final Position2f resolvedRotation = rotation != null ? rotation
            : (preset != null && (preset.rotX() != null || preset.rotY() != null)
                ? new Position2f(preset.rotX() != null ? preset.rotX() : 0F, preset.rotY() != null ? preset.rotY() : 0F) : null);
        final Position2f resolvedViewOffset = viewOffset != null ? viewOffset : (preset != null ? preset.viewOffset() : null);
        final Position3f resolvedEntityOffset = entityOffset != null ? entityOffset : (preset != null ? preset.entityOffset() : null);
        final Float resolvedRadius = preset != null ? preset.radius() : null;

        final CameraState previous = this.cameraState;
        final Position3f startPos = previous != null ? previous.position() : null;
        final Position2f startRot = previous != null ? previous.rotation() : null;
        final Long targetEntity = previous != null ? previous.targetEntityUniqueId() : null;
        final Position3f targetOffset = previous != null ? previous.targetOffset() : null;
        final Long attachEntity = previous != null ? previous.attachEntityUniqueId() : null;

        this.cameraState = new CameraState(
            presetName,
            resolvedPosition,
            resolvedRotation,
            facing,
            resolvedViewOffset,
            resolvedEntityOffset,
            resolvedRadius,
            startPos,
            startRot,
            Math.max(0F, Float.isFinite(easeDuration) ? easeDuration : 0F),
            easeType,
            System.nanoTime(),
            targetEntity,
            targetOffset,
            attachEntity
        );
    }

    public void setCameraTarget(final long entityUniqueId, final Position3f centerOffset) {
        final CameraState current = this.cameraState;
        if (current == null) {
            this.cameraState = new CameraState("minecraft:first_person", null, null, null, null, null, null,
                null, null, 0F, 0, System.nanoTime(), entityUniqueId, centerOffset, null);
        } else {
            this.cameraState = new CameraState(current.presetName(), current.position(), current.rotation(), current.facing(),
                current.viewOffset(), current.entityOffset(), current.radius(), current.startPosition(), current.startRotation(),
                current.easeDuration(), current.easeType(), current.startNanos(), entityUniqueId, centerOffset, current.attachEntityUniqueId());
        }
    }

    public void clearCameraTarget() {
        final CameraState current = this.cameraState;
        if (current != null) {
            this.cameraState = new CameraState(current.presetName(), current.position(), current.rotation(), current.facing(),
                current.viewOffset(), current.entityOffset(), current.radius(), current.startPosition(), current.startRotation(),
                current.easeDuration(), current.easeType(), current.startNanos(), null, null, current.attachEntityUniqueId());
        }
    }

    public void setCameraAttach(final long entityUniqueId) {
        final CameraState current = this.cameraState;
        if (current == null) {
            this.cameraState = new CameraState("minecraft:first_person", null, null, null, null, null, null,
                null, null, 0F, 0, System.nanoTime(), null, null, entityUniqueId);
        } else {
            this.cameraState = new CameraState(current.presetName(), current.position(), current.rotation(), current.facing(),
                current.viewOffset(), current.entityOffset(), current.radius(), current.startPosition(), current.startRotation(),
                current.easeDuration(), current.easeType(), current.startNanos(), current.targetEntityUniqueId(), current.targetOffset(), entityUniqueId);
        }
    }

    public void clearCameraAttach() {
        final CameraState current = this.cameraState;
        if (current != null) {
            this.cameraState = new CameraState(current.presetName(), current.position(), current.rotation(), current.facing(),
                current.viewOffset(), current.entityOffset(), current.radius(), current.startPosition(), current.startRotation(),
                current.easeDuration(), current.easeType(), current.startNanos(), current.targetEntityUniqueId(), current.targetOffset(), null);
        }
    }

    public void clearCamera() {
        this.cameraState = null;
        this.cameraFov = null;
    }

    public CameraFade cameraFade() {
        return this.cameraFade;
    }

    public void setCameraFade(final float fadeIn, final float hold, final float fadeOut, final float red, final float green, final float blue) {
        final float safeIn = Float.isFinite(fadeIn) && fadeIn > 0F ? fadeIn : 0F;
        final float safeHold = Float.isFinite(hold) && hold > 0F ? hold : 0F;
        final float safeOut = Float.isFinite(fadeOut) && fadeOut > 0F ? fadeOut : 0F;
        if (safeIn + safeHold + safeOut <= 0F) {
            this.cameraFade = null;
            return;
        }
        this.cameraFade = new CameraFade(safeIn, safeHold, safeOut, clamp01(red), clamp01(green), clamp01(blue), System.nanoTime());
    }

    public CameraFov cameraFov() {
        return this.cameraFov;
    }

    public void setCameraFov(final float targetFov, final float easeDuration, final String easeType) {
        if (!Float.isFinite(targetFov) || targetFov <= 1F || targetFov >= 179F) {
            return;
        }
        final float safeDuration = Float.isFinite(easeDuration) && easeDuration > 0F ? easeDuration : 0F;
        this.cameraFov = new CameraFov(targetFov, safeDuration, easeType == null ? "linear" : easeType, System.nanoTime());
    }

    public void clearCameraFov() {
        this.cameraFov = null;
    }

    public void recordEmote(final int entityJavaId, final String emoteId, final int durationTicks, final boolean muteChat) {
        final int safeTicks = Math.max(1, durationTicks);
        this.activeEmotes.put(entityJavaId, new ActiveEmote(entityJavaId, emoteId, safeTicks, muteChat, System.nanoTime()));
    }

    public ActiveEmote activeEmote(final int entityJavaId) {
        final ActiveEmote emote = this.activeEmotes.get(entityJavaId);
        if (emote == null) {
            return null;
        }
        if (emote.remainingSeconds(System.nanoTime()) <= 0D) {
            this.activeEmotes.remove(entityJavaId, emote);
            return null;
        }
        return emote;
    }

    public void setPlayerEmotes(final int entityJavaId, final UUID[] emotes) {
        this.playerEmotes.put(entityJavaId, List.of(emotes));
    }

    public List<UUID> playerEmotes(final int entityJavaId) {
        return this.playerEmotes.getOrDefault(entityJavaId, List.of());
    }

    public static double ease(final int easeType, final double rawT) {
        final double t = Math.max(0D, Math.min(1D, rawT));
        return switch (easeType) {
            case 2 -> t * t; // in_quad
            case 3 -> 1D - (1D - t) * (1D - t); // out_quad
            case 4 -> t < 0.5D ? 2D * t * t : 1D - Math.pow(-2D * t + 2D, 2D) / 2D; // in_out_quad
            case 5 -> t * t * t; // in_cubic
            case 6 -> 1D - Math.pow(1D - t, 3D); // out_cubic
            case 7 -> t < 0.5D ? 4D * t * t * t : 1D - Math.pow(-2D * t + 2D, 3D) / 2D; // in_out_cubic
            case 14 -> 1D - Math.cos((t * Math.PI) / 2D); // in_sine
            case 15 -> Math.sin((t * Math.PI) / 2D); // out_sine
            case 16 -> -(Math.cos(Math.PI * t) - 1D) / 2D; // in_out_sine
            default -> t;
        };
    }

    private static float clamp01(final float value) {
        return Float.isFinite(value) ? Math.max(0F, Math.min(1F, value)) : 0F;
    }

    public record CameraShake(float intensity, float duration, boolean rotational, long startNanos) {

        public double elapsed(final long now) {
            return (now - this.startNanos) / 1_000_000_000D;
        }

        public double remaining(final long now) {
            return this.duration - this.elapsed(now);
        }

    }

    public record CameraPreset(String name, String parent, Float posX, Float posY, Float posZ, Float rotX, Float rotY,
                               Position2f viewOffset, Position3f entityOffset, Float radius, Float minYawLimit, Float maxYawLimit) {

    }

    public record CameraState(String presetName, Position3f position, Position2f rotation, Position3f facing,
                              Position2f viewOffset, Position3f entityOffset, Float radius,
                              Position3f startPosition, Position2f startRotation, float easeDuration, int easeType,
                              long startNanos, Long targetEntityUniqueId, Position3f targetOffset, Long attachEntityUniqueId) {

        public double progress(final long now) {
            if (this.easeDuration <= 0F) {
                return 1D;
            }
            final double elapsed = (now - this.startNanos) / 1_000_000_000D;
            return ClientVisualsStorage.ease(this.easeType, elapsed / this.easeDuration);
        }

    }

    public record CameraFade(float fadeIn, float hold, float fadeOut, float red, float green, float blue, long startNanos) {

        public float alpha(final long now) {
            final double elapsed = (now - this.startNanos) / 1_000_000_000D;
            if (elapsed < 0D) {
                return 0F;
            }
            if (elapsed < this.fadeIn) {
                return this.fadeIn <= 0F ? 1F : (float) (elapsed / this.fadeIn);
            }
            if (elapsed < this.fadeIn + this.hold) {
                return 1F;
            }
            final double outElapsed = elapsed - this.fadeIn - this.hold;
            if (outElapsed < this.fadeOut) {
                return this.fadeOut <= 0F ? 0F : (float) (1D - outElapsed / this.fadeOut);
            }
            return 0F;
        }

    }

    public record CameraFov(float targetFov, float easeDuration, String easeType, long startNanos) {

        public double progress(final long now) {
            if (this.easeDuration <= 0F) {
                return 1D;
            }
            final double elapsed = (now - this.startNanos) / 1_000_000_000D;
            return Math.max(0D, Math.min(1D, elapsed / this.easeDuration));
        }

    }

    public record ActiveEmote(int entityJavaId, String emoteId, int durationTicks, boolean muteChat, long startNanos) {

        public double remainingSeconds(final long now) {
            final double elapsed = (now - this.startNanos) / 1_000_000_000D;
            return (this.durationTicks / 20D) - elapsed;
        }

    }

}
