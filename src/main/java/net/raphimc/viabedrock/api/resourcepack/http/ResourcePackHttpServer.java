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
package net.raphimc.viabedrock.api.resourcepack.http;

import com.viaversion.viaversion.api.connection.UserConnection;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.*;
import io.netty.handler.stream.ChunkedFile;
import io.netty.handler.stream.ChunkedStream;
import io.netty.handler.stream.ChunkedWriteHandler;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePackExecutor;
import net.raphimc.viabedrock.platform.ViaBedrockConfig;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;

public class ResourcePackHttpServer {

    private final InetSocketAddress bindAddress;
    private final ChannelFuture channelFuture;
    private final NioEventLoopGroup eventLoopGroup = new NioEventLoopGroup(0);
    private final Map<UUID, ServedPack> packs = new ConcurrentHashMap<>();
    private final ResourcePackExecutor preparations = new ResourcePackExecutor(2, 32, "ViaBedrock Resource Pack Preparation");
    private final ConvertedResourcePackCache convertedPacks = new ConvertedResourcePackCache(cacheDirectory(), cacheMode());

    public ResourcePackHttpServer(final InetSocketAddress bindAddress) {
        this.bindAddress = bindAddress;
        this.channelFuture = new ServerBootstrap()
            .group(this.eventLoopGroup)
            .channel(NioServerSocketChannel.class)
            .option(ChannelOption.SO_BACKLOG, 128)
            .childOption(ChannelOption.TCP_NODELAY, true)
            .childOption(ChannelOption.SO_KEEPALIVE, true)
            .childHandler(new ChannelInitializer<>() {
                @Override
                protected void initChannel(final Channel channel) {
                    channel.pipeline().addLast("http_codec", new HttpServerCodec());
                    channel.pipeline().addLast("chunked_writer", new ChunkedWriteHandler());
                    channel.pipeline().addLast("http_handler", new SimpleChannelInboundHandler<>() {
                        @Override
                        protected void channelRead0(final ChannelHandlerContext ctx, final Object msg) {
                            if (msg instanceof HttpRequest request) {
                                if (request.decoderResult().isFailure()) {
                                    sendStatusAndClose(ctx, HttpResponseStatus.BAD_REQUEST);
                                    return;
                                }
                                final boolean isHead = request.method().equals(HttpMethod.HEAD);
                                if (!isHead && !request.method().equals(HttpMethod.GET)) {
                                    sendStatusAndClose(ctx, HttpResponseStatus.METHOD_NOT_ALLOWED);
                                    return;
                                }

                                final QueryStringDecoder queryStringDecoder = new QueryStringDecoder(request.uri());
                                final List<String> tokens = queryStringDecoder.parameters().get("token");
                                if (tokens == null || tokens.size() != 1) {
                                    sendStatusAndClose(ctx, HttpResponseStatus.BAD_REQUEST);
                                    return;
                                }
                                final UUID uuid;
                                try {
                                    uuid = UUID.fromString(tokens.get(0));
                                } catch (final IllegalArgumentException e) {
                                    sendStatusAndClose(ctx, HttpResponseStatus.BAD_REQUEST);
                                    return;
                                }
                                final ServedPack pack = ResourcePackHttpServer.this.packs.get(uuid);
                                if (pack == null) {
                                    sendStatusAndClose(ctx, HttpResponseStatus.NOT_FOUND);
                                    return;
                                }

                                try {
                                    final DefaultHttpResponse response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
                                    response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/octet-stream");
                                    response.headers().set(HttpHeaderNames.CONTENT_LENGTH, pack.size());
                                    response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
                                    ctx.write(response);
                                    if (isHead) {
                                        ctx.writeAndFlush(LastHttpContent.EMPTY_LAST_CONTENT).addListener(ChannelFutureListener.CLOSE);
                                    } else if (pack.bytes() != null) {
                                        ctx.writeAndFlush(new HttpChunkedInput(new ChunkedStream(new ByteArrayInputStream(pack.bytes()), 65535))).addListener(ChannelFutureListener.CLOSE);
                                    } else {
                                        ctx.writeAndFlush(new HttpChunkedInput(new ChunkedFile(new RandomAccessFile(pack.path().toFile(), "r"), 0L, pack.size(), 65535))).addListener(ChannelFutureListener.CLOSE);
                                    }
                                } catch (final IOException e) {
                                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to serve converted resource pack", e);
                                    ctx.close();
                                }
                            }
                        }

                        @Override
                        public void exceptionCaught(final ChannelHandlerContext ctx, final Throwable cause) {
                            ctx.close();
                        }
                    });
                }
            })
            .bind(bindAddress)
            .syncUninterruptibly();
    }

    private static void sendStatusAndClose(final ChannelHandlerContext ctx, final HttpResponseStatus status) {
        final DefaultFullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status);
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, 0);
        response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
        ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
    }

    public CompletableFuture<ConvertedResourcePackCache.Pack> prepare(final ResourcePackStorage storage) {
        return this.convertedPacks.prepare(storage);
    }

    public <T> CompletableFuture<T> prepareTask(final Supplier<T> task) {
        return this.preparations.submit(task);
    }

    public UUID addPack(final UserConnection connection, final byte[] data) {
        return this.registerPack(connection, new ServedPack(null, data, data.length));
    }

    public UUID addPack(final UserConnection connection, final ConvertedResourcePackCache.Pack pack) {
        return this.registerPack(connection, new ServedPack(pack.path(), pack.bytes(), pack.size()));
    }

    public Optional<Path> materializeLocalPack(final URL url, final Path destinationDirectory, final String expectedSha1, final int maxBytes) throws IOException {
        if (url == null || destinationDirectory == null || !this.matchesServerAuthority(url)) {
            return Optional.empty();
        }
        final QueryStringDecoder query = new QueryStringDecoder(url.toString());
        final List<String> tokens = query.parameters().get("token");
        if (tokens == null || tokens.size() != 1) {
            return Optional.empty();
        }
        final UUID token;
        try {
            token = UUID.fromString(tokens.get(0));
        } catch (final IllegalArgumentException ignored) {
            return Optional.empty();
        }
        final ServedPack pack = this.packs.get(token);
        if (pack == null) {
            return Optional.empty();
        }
        if (maxBytes > 0 && pack.size() > maxBytes) {
            throw new IOException("ViaBedrock resource pack exceeds max size: " + pack.size() + " > " + maxBytes);
        }
        Files.createDirectories(destinationDirectory);
        if (expectedSha1 != null && !expectedSha1.isEmpty()) {
            final Path cachedTarget = destinationDirectory.resolve(expectedSha1);
            if (Files.isRegularFile(cachedTarget) && sha1File(cachedTarget).equalsIgnoreCase(expectedSha1)) {
                try {
                    Files.setLastModifiedTime(cachedTarget, FileTime.fromMillis(System.currentTimeMillis()));
                } catch (final IOException ignored) {
                }
                return Optional.of(cachedTarget);
            }
        }
        final Path temporary = Files.createTempFile(destinationDirectory, "viabedrock-", ".tmp");
        try {
            final String actualSha1 = writeAndHash(pack, temporary);
            if (expectedSha1 != null && !expectedSha1.isEmpty() && !actualSha1.equalsIgnoreCase(expectedSha1)) {
                throw new IOException("ViaBedrock resource pack hash mismatch: expected " + expectedSha1 + ", got " + actualSha1);
            }
            final Path target = destinationDirectory.resolve(expectedSha1 != null && !expectedSha1.isEmpty() ? expectedSha1 : actualSha1);
            moveAtomically(temporary, target);
            return Optional.of(target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private UUID registerPack(final UserConnection connection, final ServedPack pack) {
        final UUID token = UUID.randomUUID();
        this.packs.put(token, pack);
        if (connection != null && connection.getChannel() != null) {
            connection.getChannel().closeFuture().addListener(future -> this.removePack(token));
        }
        return token;
    }

    public void removePack(final UUID token) {
        if (token != null) {
            this.packs.remove(token);
        }
    }

    public void stop() {
        this.packs.clear();
        this.preparations.stop();
        this.convertedPacks.stop();
        if (this.channelFuture != null) {
            this.channelFuture.channel().close();
        }
        this.eventLoopGroup.shutdownGracefully();
    }

    public String getUrl() {
        final String overrideUrl = ViaBedrock.getConfig() != null ? ViaBedrock.getConfig().getResourcePackUrl() : "";
        if (overrideUrl != null && !overrideUrl.isEmpty()) {
            return overrideUrl;
        } else {
            final InetSocketAddress localAddress = (InetSocketAddress) this.channelFuture.channel().localAddress();
            String host = this.bindAddress.getHostString();
            final InetAddress addr = this.bindAddress.getAddress();
            if (addr != null && addr.isAnyLocalAddress()) {
                host = addr instanceof Inet6Address ? "::1" : "127.0.0.1";
            }
            if (host.contains(":") && !host.startsWith("[")) {
                host = "[" + host + "]";
            }
            return "http://" + host + ":" + localAddress.getPort() + "/";
        }
    }

    public Channel getChannel() {
        return this.channelFuture.channel();
    }

    private boolean matchesServerAuthority(final URL url) {
        try {
            final URI expected = URI.create(this.getUrl());
            if (expected.getScheme() == null || !expected.getScheme().equalsIgnoreCase(url.getProtocol())) {
                return false;
            }
            final int urlPort = effectivePort(url.getPort(), url.getProtocol());
            final int expectedPort = effectivePort(expected.getPort(), expected.getScheme());
            if (urlPort != expectedPort) {
                return false;
            }
            final String urlHost = stripBrackets(url.getHost());
            final String expectedHost = stripBrackets(expected.getHost());
            if (expectedHost != null && expectedHost.equalsIgnoreCase(urlHost)) {
                return true;
            }
            return urlHost != null && InetAddress.getByName(urlHost).isLoopbackAddress()
                && InetAddress.getByName(expectedHost).isLoopbackAddress();
        } catch (final Exception ignored) {
            return false;
        }
    }

    private static int effectivePort(final int port, final String scheme) {
        if (port > 0) {
            return port;
        }
        return "https".equalsIgnoreCase(scheme) ? 443 : 80;
    }

    private static String stripBrackets(final String host) {
        if (host != null && host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    private static String writeAndHash(final ServedPack pack, final Path destination) throws IOException {
        final MessageDigest digest = sha1Digest();
        if (pack.bytes() != null) {
            digest.update(pack.bytes());
            Files.write(destination, pack.bytes());
            return HexFormat.of().formatHex(digest.digest()).toLowerCase(Locale.ROOT);
        }
        try (InputStream input = new DigestInputStream(Files.newInputStream(pack.path()), digest);
             OutputStream output = Files.newOutputStream(destination)) {
            input.transferTo(output);
        }
        return HexFormat.of().formatHex(digest.digest()).toLowerCase(Locale.ROOT);
    }

    private static String sha1File(final Path file) throws IOException {
        final MessageDigest digest = sha1Digest();
        try (InputStream input = new DigestInputStream(Files.newInputStream(file), digest)) {
            final byte[] buffer = new byte[64 * 1024];
            while (input.read(buffer) != -1) {
                // Consume stream to update digest.
            }
        }
        return HexFormat.of().formatHex(digest.digest()).toLowerCase(Locale.ROOT);
    }

    private static MessageDigest sha1Digest() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void moveAtomically(final Path source, final Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (final AtomicMoveNotSupportedException ignored) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path cacheDirectory() {
        if (ViaBedrock.getPlatform() != null && ViaBedrock.getPlatform().getServerPacksFolder() != null) {
            return ViaBedrock.getPlatform().getServerPacksFolder().toPath().resolve("converted");
        }
        return Path.of("run", "server_packs", "converted");
    }

    private static ViaBedrockConfig.PackCacheMode cacheMode() {
        if (ViaBedrock.getConfig() != null && ViaBedrock.getConfig().getPackCacheMode() != null) {
            return ViaBedrock.getConfig().getPackCacheMode();
        }
        return ViaBedrockConfig.PackCacheMode.MEMORY;
    }

    private record ServedPack(Path path, byte[] bytes, long size) {
    }

}
