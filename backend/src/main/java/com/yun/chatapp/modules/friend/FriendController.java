package com.yun.chatapp.modules.friend;

import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.modules.friend.model.FriendRequestVO;
import com.yun.chatapp.modules.friend.model.FriendSearchVO;
import com.yun.chatapp.modules.friend.model.FriendVO;
import com.yun.chatapp.modules.friend.model.HandleFriendRequestDTO;
import com.yun.chatapp.modules.friend.model.PrivateMessage;
import com.yun.chatapp.modules.friend.model.SendFriendRequestDTO;
import com.yun.chatapp.modules.friend.service.FriendService;
import com.yun.chatapp.modules.friend.service.PrivateMessageService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/friend")
@RequiredArgsConstructor
public class FriendController {

    private final FriendService friendService;

    private final PrivateMessageService privateMessageService;

    @GetMapping("/list")
    public Result<List<FriendVO>> listFriends() {
        return Result.success(friendService.listFriends());
    }

    @GetMapping("/search")
    public Result<FriendSearchVO> searchUser(@RequestParam String phone) {
        return Result.success(friendService.searchUser(phone));
    }

    @PostMapping("/request")
    public Result<String> sendRequest(@RequestBody SendFriendRequestDTO dto) {
        return Result.success(friendService.sendRequest(dto));
    }

    @GetMapping("/request/list")
    public Result<List<FriendRequestVO>> listFriendRequests() {
        return Result.success(friendService.listFriendRequests());
    }

    @PutMapping("/request/read")
    public Result<String> markRequestsRead() {
        friendService.markRequestsRead();
        return Result.success("已标记为已读");
    }

    @PostMapping("/request/handle")
    public Result<String> handleRequest(@RequestBody HandleFriendRequestDTO dto) {
        return Result.success(friendService.handleRequest(dto));
    }

    @DeleteMapping("/{friendId}")
    public Result<String> removeFriend(@PathVariable Long friendId) {
        return Result.success(friendService.removeFriend(friendId));
    }

    @GetMapping("/{friendId}/messages")
    public Result<List<PrivateMessage>> privateMessages(@PathVariable Long friendId) {
        return Result.success(privateMessageService.history(friendId));
    }

    @PostMapping("/send")
    public Result<PrivateMessage> sendMessage(@RequestBody Message message) {
        Long userId = BaseContext.getCurrentId();
        return Result.success(privateMessageService.sendPrivateMessage(
                userId, message.toUserId(), message.msgType(), message.content(),
                message.audio(), message.audioDuration(),
                message.image(), message.file(), message.fileName(), message.fileSize()));
    }

    @PutMapping("/{friendId}/read")
    public Result<String> markRead(@PathVariable Long friendId,
                                   @RequestParam(required = false) Long lastId) {
        privateMessageService.markAsRead(friendId, lastId);
        return Result.success("已标记为已读");
    }

}