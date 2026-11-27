package com.yun.collab.modules.WebSocketChat.netty;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.collab.modules.WebSocketChat.model.WsMessage;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageEncoder;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import lombok.RequiredArgsConstructor;

import java.util.List;

@RequiredArgsConstructor
public class WsMessageEncoder extends MessageToMessageEncoder<WsMessage> {
    private final ObjectMapper objectMapper;

    @Override
    protected void encode(ChannelHandlerContext ctx, WsMessage msg, List<Object> out) throws Exception {
        out.add(new TextWebSocketFrame(objectMapper.writeValueAsString(msg)));
    }
}
