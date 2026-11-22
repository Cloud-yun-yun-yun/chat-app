package com.yun.collab.modules.group;

import com.yun.collab.common.hadndler.BusinessException;
import com.yun.collab.modules.group.model.GroupMessageDTO;
import com.yun.collab.modules.group.service.GroupMessageService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;

@Controller
@RequiredArgsConstructor
public class GroupChatController {

    private final GroupMessageService groupMessageService;

    private static final String USER_ID_ATTR = "userId";

    @MessageMapping("/chat/send")
    public void sendMessage(GroupMessageDTO dto, SimpMessageHeaderAccessor accessor) {
        Long senderId = getCurrentUserId(accessor);
        groupMessageService.sendMessage(senderId, dto);
    }

    private Long getCurrentUserId(SimpMessageHeaderAccessor accessor) {
        Map<String, Object> attrs = accessor.getSessionAttributes();
        Object userId = attrs == null ? null : attrs.get(USER_ID_ATTR);
        if (userId == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "未认证用户，无法发送消息");
        }
        return Long.valueOf(String.valueOf(userId));
    }

    @MessageExceptionHandler
    @SendToUser("/queue/errors")
    public String handleException(BusinessException e) {
        return e.getMessage();
    }
}