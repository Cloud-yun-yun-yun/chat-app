package com.yun.chatapp.modules.WebSocketChat.netty;

import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.http.*;
import io.netty.util.AttributeKey;
import io.netty.util.ReferenceCountUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

@Slf4j
@RequiredArgsConstructor
public class WsAuthHandler extends ChannelInboundHandlerAdapter {

    private final StringRedisTemplate redisTemplate;

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if(!(msg instanceof FullHttpRequest request)){
            ctx.fireChannelRead(msg);
            return;
        }
        QueryStringDecoder decoder = new QueryStringDecoder(request.uri());
        List<String> tokens = decoder.parameters().get("token");
        String token = (tokens == null || tokens.isEmpty()) ? null : tokens.get(0);
        String userId = token == null ? null
                : redisTemplate.opsForValue().get(ChatHandlerNetty.TOKEN_PREFIX + token);

        if (!"/ws/chat".equals(decoder.path()) || userId == null) {
            FullHttpResponse resp = new DefaultFullHttpResponse(
                    HttpVersion.HTTP_1_1, HttpResponseStatus.UNAUTHORIZED, Unpooled.EMPTY_BUFFER);
            resp.headers().set(HttpHeaderNames.CONTENT_LENGTH, 0);
            resp.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
            ctx.writeAndFlush(resp).addListener(ChannelFutureListener.CLOSE);
            ReferenceCountUtil.release(request);
            log.warn("WS 握手拒绝, path={}, token存在={}", decoder.path(), token != null);
            return;
        }

        ctx.channel().attr(AttributeKey.<Long>valueOf(ChatHandlerNetty.USER_ID)).set(Long.valueOf(userId));
        ctx.fireChannelRead(request);
    }
}
