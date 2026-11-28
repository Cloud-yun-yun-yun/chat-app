package com.yun.chatapp.modules.WebSocketChat.netty;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.chatapp.common.model.Message;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageEncoder;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import lombok.RequiredArgsConstructor;

import java.util.List;

@RequiredArgsConstructor
public class WsMessageEncoder extends MessageToMessageEncoder<Message> {
    private final ObjectMapper objectMapper;

    @Override
    protected void encode(ChannelHandlerContext ctx, Message msg, List<Object> out) throws Exception {
        out.add(new TextWebSocketFrame(objectMapper.writeValueAsString(msg)));
    }
}