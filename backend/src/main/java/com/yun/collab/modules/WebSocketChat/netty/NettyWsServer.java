package com.yun.collab.modules.WebSocketChat.netty;


import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.collab.modules.friend.service.PrivateMessageService;
import com.yun.collab.modules.group.service.GroupMessageService;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.sctp.nio.NioSctpServerChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.stream.ChunkedWriteHandler;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "websocket", value = "enable", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
public class NettyWsServer {
    @Value("${websocket.port}")
    private int port;

    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;
    private final GroupMessageService groupMessageService;
    private final PrivateMessageService privateMessageService;

    private EventLoopGroup bossGroup;
    private EventLoopGroup workGroup;
    private DefaultEventExecutorGroup bizGroup;
    private Channel serverChannel;

    @PostConstruct
    public void start(){
        bossGroup = new NioEventLoopGroup(1);
        workGroup = new NioEventLoopGroup();
        //业务线程：避免DB/Redis阻塞Netty的IO线程
        bizGroup = new DefaultEventExecutorGroup(16);

        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<Channel>() {
                    @Override
                    public void initChannel(Channel ch) {
                        ChannelPipeline p = ch.pipeline();
                        p.addLast(new IdleStateHandler(90,0,0, TimeUnit.SECONDS));
                        p.addLast(new HttpServerCodec());
                        p.addLast(new HttpObjectAggregator(6535));
                        p.addLast(new ChunkedWriteHandler());
                        p.addLast(new WsAuthHandler(redisTemplate));
                        // checkStartsWith=true: 路径前缀匹配，兼容 /ws/chat?token=xxx 这类带查询参数的握手请求
                        p.addLast(new WebSocketServerProtocolHandler("/ws/chat", true));
                        p.addLast(new WsMessageDecoder(objectMapper));
                        p.addLast(new WsMessageEncoder(objectMapper));
                        p.addLast(bizGroup, new ChatHandlerNetty(groupMessageService, privateMessageService));
                    }
                })
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true)
                .childOption(ChannelOption.TCP_NODELAY, true);
        try {
            serverChannel = bootstrap.bind(port).sync().channel();
            log.info("Netty WebSocket 启动, port={}, path=/ws/chat", port);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Netty WebSocket 启动失败", e);
        }
    }
    @PreDestroy
    public void stop() {
        if (serverChannel != null) serverChannel.close();
        if (bossGroup != null) bossGroup.shutdownGracefully();
        if (workGroup != null) workGroup.shutdownGracefully();
        if (bizGroup != null) bizGroup.shutdownGracefully();
        log.info("Netty WebSocket 已停止");
    }
}