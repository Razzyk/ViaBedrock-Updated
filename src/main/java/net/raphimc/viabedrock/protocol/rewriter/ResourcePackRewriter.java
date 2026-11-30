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

import com.viaversion.viaversion.libs.gson.JsonObject;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomAttachableResourceRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomEntityResourceRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomItemTextureResourceRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomSoundResourceRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.GlyphSheetResourceRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

public final class ResourcePackRewriter {

    private static final int JAVA_26_3_PACK_VERSION = 97;
    private static final List<Rewriter> REWRITERS = new ArrayList<>();

    static {
        REWRITERS.add(new GlyphSheetResourceRewriter());
        REWRITERS.add(new CustomItemTextureResourceRewriter());
        REWRITERS.add(new CustomAttachableResourceRewriter());
        REWRITERS.add(new CustomEntityResourceRewriter());
        REWRITERS.add(new CustomSoundResourceRewriter());
    }

    public static Content bedrockToJava(final ResourcePackStorage resourcePackStorage) throws InterruptedException {
        final ExecutorService executor = new ForkJoinPool(Runtime.getRuntime().availableProcessors(), pool -> {
            final ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
            thread.setName("ViaBedrock ResourcePack Rewriter");
            return thread;
        }, null, true);
        final List<CompletableFuture<Content>> tasks = new ArrayList<>();

        final Consumer<Supplier<Content>> submitter = task -> tasks.add(CompletableFuture.supplyAsync(() -> {
            try {
                return task.get();
            } catch (final Throwable e) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Resource pack rewriting task failed; skipping affected entries", e);
                return new InMemoryContent();
            }
        }, executor));
        for (Rewriter rewriter : REWRITERS) {
            try {
                rewriter.submitTasks(resourcePackStorage, submitter);
            } catch (final Throwable e) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to submit tasks for " + rewriter.getClass().getSimpleName(), e);
            }
        }
        executor.shutdown();
        if (!executor.awaitTermination(2, TimeUnit.MINUTES)) {
            executor.shutdownNow();
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Resource pack rewriting tasks timed out; continuing with completed outputs");
        }

        final Content javaContent = new InMemoryContent();
        for (CompletableFuture<Content> task : tasks) {
            if (!task.isDone() || task.isCompletedExceptionally() || task.isCancelled()) {
                continue;
            }
            final Content result = task.getNow(null);
            if (result != null) {
                javaContent.putAll(result);
            }
        }
        javaContent.putJson("pack.mcmeta", createPackManifest());
        return javaContent;
    }

    public static JsonObject createPackManifest() {
        final JsonObject pack = new JsonObject();
        pack.addProperty("description", "ViaBedrock Resource Pack");
        pack.addProperty("min_format", Math.min(ProtocolConstants.JAVA_PACK_VERSION, JAVA_26_3_PACK_VERSION));
        pack.addProperty("max_format", Math.max(ProtocolConstants.JAVA_PACK_VERSION, JAVA_26_3_PACK_VERSION));
        final JsonObject root = new JsonObject();
        root.add("pack", pack);
        return root;
    }

    public static byte[] consentPack() {
        final Content content = new InMemoryContent();
        content.putJson("pack.mcmeta", createPackManifest());
        try {
            return content.toZip();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ResourcePackRewriter() {
    }

    public interface Rewriter {

        void submitTasks(final ResourcePackStorage resourcePackStorage, final Consumer<Supplier<Content>> submitter);

    }

}
