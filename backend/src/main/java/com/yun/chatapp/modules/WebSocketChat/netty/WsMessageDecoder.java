package com.yun.chatapp.modules.WebSocketChat.netty;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.chatapp.common.model.Message;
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
            out.add(objectMapper.readValue(frame.text(), Message.class));
        } catch (Exception e){
            log.warn("WS 消息格式错误: {}", frame.text(), e);
            ctx.writeAndFlush(Message.builder().type("ERROR").data("消息格式错误").build());
        }
    }

}