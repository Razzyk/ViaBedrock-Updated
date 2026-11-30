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

import java.util.Map;

public final class VanillaItemIcons {

    private static final Map<String, String> ICONS = Map.ofEntries(
        Map.entry("minecraft:black_bundle", "bundle_black"),
        Map.entry("minecraft:blue_bundle", "bundle_blue"),
        Map.entry("minecraft:brown_bundle", "bundle_brown"),
        Map.entry("minecraft:cyan_bundle", "bundle_cyan"),
        Map.entry("minecraft:golden_spear", "gold_spear"),
        Map.entry("minecraft:gray_bundle", "bundle_gray"),
        Map.entry("minecraft:green_bundle", "bundle_green"),
        Map.entry("minecraft:light_blue_bundle", "bundle_light_blue"),
        Map.entry("minecraft:light_gray_bundle", "bundle_light_gray"),
        Map.entry("minecraft:lime_bundle", "bundle_lime"),
        Map.entry("minecraft:magenta_bundle", "bundle_magenta"),
        Map.entry("minecraft:orange_bundle", "bundle_orange"),
        Map.entry("minecraft:pink_bundle", "bundle_pink"),
        Map.entry("minecraft:purple_bundle", "bundle_purple"),
        Map.entry("minecraft:red_bundle", "bundle_red"),
        Map.entry("minecraft:white_bundle", "bundle_white"),
        Map.entry("minecraft:wooden_spear", "wood_spear"),
        Map.entry("minecraft:yellow_bundle", "bundle_yellow")
    );

    private VanillaItemIcons() {
    }

    public static String icon(final String identifier) {
        return ICONS.get(identifier);
    }

}
