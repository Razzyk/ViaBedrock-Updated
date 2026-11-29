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
import io.netty.handler.stream.ChunkedStream;
import io.netty.handler.stream.ChunkedWriteHandler;
import net.raphimc.viabedrock.ViaBedrock;

import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ResourcePackHttpServer {

    private final InetSocketAddress bindAddress;
    private final ChannelFuture channelFuture;
    private final NioEventLoopGroup eventLoopGroup = new NioEventLoopGroup(0);
    private final Map<UUID, byte[]> packs = new ConcurrentHashMap<>();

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
                                if (!request.method().equals(HttpMethod.GET)) {
                                    ctx.close();
                                    return;
                                }

                                final QueryStringDecoder queryStringDecoder = new QueryStringDecoder(request.uri());
                                final List<String> tokens = queryStringDecoder.parameters().get("token");
                                if (tokens == null || tokens.size() != 1) {
                                    ctx.close();
                                    return;
                                }
                                final UUID uuid = UUID.fromString(tokens.get(0));
                                final byte[] data = ResourcePackHttpServer.this.packs.get(uuid);
                                if (data == null) {
                                    ctx.close();
                                    return;
                                }

                                final DefaultHttpResponse response = new DefaultHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
                                response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/octet-stream");
                                response.headers().set(HttpHeaderNames.CONTENT_LENGTH, data.length);
                                response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
                                ctx.write(response);
                                ctx.writeAndFlush(new HttpChunkedInput(new ChunkedStream(new ByteArrayInputStream(data), 65535))).addListener(ChannelFutureListener.CLOSE);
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

    public UUID addPack(final UserConnection connection, final byte[] data) {
        final UUID token = UUID.randomUUID();
        this.packs.put(token, data);
        connection.getChannel().closeFuture().addListener(future -> this.removePack(token));
        return token;
    }

    public void removePack(final UUID token) {
        this.packs.remove(token);
    }

    public void stop() {
        if (this.channelFuture != null) {
            this.channelFuture.channel().close();
        }
        this.eventLoopGroup.shutdownGracefully();
    }

    public String getUrl() {
        final String overrideUrl = ViaBedrock.getConfig().getResourcePackUrl();
        if (!overrideUrl.isEmpty()) {
            return overrideUrl;
        } else {
            final InetSocketAddress bindAddress = (InetSocketAddress) this.channelFuture.channel().localAddress();
            return "http://" + this.bindAddress.getHostString() + ":" + bindAddress.getPort() + "/";
        }
    }

    public Channel getChannel() {
        return this.channelFuture.channel();
    }

}
