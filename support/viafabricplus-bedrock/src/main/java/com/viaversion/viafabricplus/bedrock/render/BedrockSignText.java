/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;

/**
 * Wraps sign text into rows like the Bedrock 1.26.60.5 client.
 */
public final class BedrockSignText {
    public static final int STANDING_WIDTH = 89;
    public static final int HANGING_WIDTH = 60;
    static final int ROWS = 4;

    private BedrockSignText() {
    }

    public static Function<Component, FormattedCharSequence> rows(final Font font, final List<Component> messages, final int width,
                                                                  final boolean persistFormatting) {
        final FormattedCharSequence[][] rows = {null};
        final int[] next = {0};
        return message -> {
            if (rows[0] == null) {
                rows[0] = rows(messages, width, persistFormatting, glyphs -> font.width(sequence(glyphs)));
            }
            return next[0] < rows[0].length ? rows[0][next[0]++] : FormattedCharSequence.EMPTY;
        };
    }

    static FormattedCharSequence[] rows(final List<Component> messages, final int width, final boolean persistFormatting,
                                        final ToIntFunction<List<Glyph>> measure) {
        final List<List<Glyph>> lines = new ArrayList<>(messages.size());
        final List<Style> bases = new ArrayList<>(messages.size());
        for (final Component message : messages) {
            final List<Glyph> line = new ArrayList<>();
            message.visit((style, text) -> {
                final int start = line.size();
                StringDecomposer.iterateFormatted(text, style, (index, glyphStyle, codePoint) -> line.add(new Glyph(codePoint, glyphStyle, line.size() == start)));
                return Optional.empty();
            }, Style.EMPTY);
            lines.add(line);
            bases.add(message.getStyle());
        }
        final FormattedCharSequence[] result = new FormattedCharSequence[messages.size()];
        Arrays.fill(result, FormattedCharSequence.EMPTY);
        final List<List<Glyph>> rows = layout(lines, persistFormatting ? null : bases, width, measure);
        for (int i = 0; i < Math.min(result.length, rows.size()); i++) {
            result[i] = sequence(rows.get(i));
        }
        return result;
    }

    static List<List<Glyph>> layout(final List<List<Glyph>> lines, final List<Style> bases, final int width,
                                    final ToIntFunction<List<Glyph>> measure) {
        final List<List<Glyph>> rows = new ArrayList<>(ROWS);
        final int hyphenWidth = measure.applyAsInt(List.of(new Glyph('-', Style.EMPTY, false)));
        for (int i = 0; i < lines.size() && rows.size() < ROWS; i++) {
            final List<Glyph> line = lines.get(i);
            final int first = rows.size();
            if (line.isEmpty()) {
                rows.add(line);
            } else {
                wrap(line, width, hyphenWidth, measure, rows);
            }
            if (bases == null) {
                continue;
            }
            for (int row = first + 1; row < rows.size(); row++) {
                rows.set(row, restart(rows.get(row), bases.get(i)));
            }
        }
        return rows;
    }

    private static List<Glyph> restart(final List<Glyph> row, final Style base) {
        final List<Glyph> result = new ArrayList<>(row.size());
        boolean carried = true;
        for (final Glyph glyph : row) {
            carried &= !glyph.styleStart();
            result.add(carried ? new Glyph(glyph.codePoint(), base, false) : glyph);
        }
        return result;
    }

    private static void wrap(final List<Glyph> line, final int width, final int hyphenWidth,
                             final ToIntFunction<List<Glyph>> measure, final List<List<Glyph>> rows) {
        List<Glyph> current = List.of();
        int start = 0;
        while (start < line.size()) {
            int end = start + 1;
            if (line.get(start).codePoint() != ' ') {
                while (end < line.size() && line.get(end).codePoint() != ' ') {
                    end++;
                }
            }
            final List<Glyph> token = line.subList(start, end);
            start = end;
            final List<Glyph> candidate = concat(current, token);
            if (measure.applyAsInt(candidate) <= width) {
                current = candidate;
            } else if (measure.applyAsInt(token) >= width) {
                List<Glyph> text = candidate;
                do {
                    final Split split = split(text, width, hyphenWidth, measure);
                    rows.add(split.head());
                    if (rows.size() == ROWS) {
                        return;
                    }
                    current = token.subList(Math.max(0, token.size() - split.tail()), token.size());
                    text = current;
                } while (measure.applyAsInt(current) >= width);
            } else {
                final boolean space = token.getFirst().codePoint() == ' ';
                rows.add(space ? candidate : current);
                if (rows.size() == ROWS) {
                    return;
                }
                current = space ? List.of() : token;
            }
        }
        if (!current.isEmpty()) {
            rows.add(current);
        }
    }

    private static Split split(final List<Glyph> text, final int width, final int hyphenWidth, final ToIntFunction<List<Glyph>> measure) {
        final int plain = fit(text, width, 0, measure);
        if (!hyphenates(text, plain)) {
            return new Split(text.subList(0, plain), text.size() - plain);
        }
        final int hyphenated = fit(text, width, hyphenWidth, measure);
        if (!hyphenates(text, hyphenated)) {
            return new Split(text.subList(0, plain), text.size() - plain);
        }
        final List<Glyph> head = new ArrayList<>(text.subList(0, hyphenated));
        head.add(new Glyph('-', head.getLast().style(), false));
        return new Split(head, text.size() - hyphenated);
    }

    private static int fit(final List<Glyph> text, final int width, final int extra, final ToIntFunction<List<Glyph>> measure) {
        int length = text.size();
        while (length >= 2 && measure.applyAsInt(text.subList(0, length)) + extra > width) {
            length--;
        }
        return length;
    }

    private static boolean hyphenates(final List<Glyph> text, final int split) {
        if (split == 0 || split == text.size()) {
            return false;
        }
        final int left = text.get(split - 1).codePoint();
        final int right = text.get(split).codePoint();
        return left != '-' && right != '-' && left != ' ' && !wide(left) && !wide(right);
    }

    private static boolean wide(final int codePoint) {
        return codePoint >= 0x1100 && codePoint <= 0x11FF
            || codePoint >= 0x2329 && codePoint <= 0x232A
            || codePoint >= 0x2E80 && codePoint <= 0xA4CF
            || codePoint >= 0xAC00 && codePoint <= 0xD7FF
            || codePoint >= 0xF900 && codePoint <= 0xFAFF
            || codePoint >= 0xFE10 && codePoint <= 0xFE6F
            || codePoint >= 0xFF01 && codePoint <= 0xFFEF
            || codePoint >= 0x1B000 && codePoint <= 0x1B16F
            || codePoint >= 0x20000 && codePoint <= 0x323AF;
    }

    private static List<Glyph> concat(final List<Glyph> first, final List<Glyph> second) {
        final List<Glyph> result = new ArrayList<>(first.size() + second.size());
        result.addAll(first);
        result.addAll(second);
        return result;
    }

    private static FormattedCharSequence sequence(final List<Glyph> glyphs) {
        return sink -> {
            for (int i = 0; i < glyphs.size(); i++) {
                if (!sink.accept(i, glyphs.get(i).style(), glyphs.get(i).codePoint())) {
                    return false;
                }
            }
            return true;
        };
    }

    record Glyph(int codePoint, Style style, boolean styleStart) {
    }

    private record Split(List<Glyph> head, int tail) {
    }
}
