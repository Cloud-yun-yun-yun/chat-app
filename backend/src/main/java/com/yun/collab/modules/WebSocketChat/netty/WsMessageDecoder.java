package com.yun.collab.modules.WebSocketChat.netty;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.collab.modules.WebSocketChat.model.WsMessage;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageDecoder;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;


@Slf4j
@RequiredArgsConstructor
public class WsMessageDecoder extends MessageToMessageDecoder<TextWebSocketFrame> {
    private final ObjectMapper objectMapper;

    @Override
    protected void decode(ChannelHandlerContext ctx, TextWebSocketFrame frame, List<Object> out) {
        try{
            out.add(objectMapper.readValue(frame.text(), WsMessage.class));
        } catch (Exception e){
            log.warn("WS 消息格式错误: {}", frame.text(), e);
            ctx.writeAndFlush(WsMessage.builder().type("ERROR").data("消息格式错误").build());
        }
    }

}
