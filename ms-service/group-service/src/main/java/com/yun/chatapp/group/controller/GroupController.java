package com.yun.chatapp.group.controller;

import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.model.GroupMessage;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.group.model.GroupDetailVO;
import com.yun.chatapp.group.model.GroupInfoDTO;
import com.yun.chatapp.group.model.GroupInfoVO;
import com.yun.chatapp.group.model.GroupJoinDTO;
import com.yun.chatapp.group.model.GroupReadCountVO;
import com.yun.chatapp.group.model.UpdateGroupNicknameDTO;
import com.yun.chatapp.group.service.GroupInfoService;
import com.yun.chatapp.group.service.GroupMessageService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/group")
@RequiredArgsConstructor
public class GroupController {

    private final GroupInfoService groupService;
    private final GroupMessageService groupMessageService;

    @PostMapping("/create")
    public Result<GroupInfoVO> createGroup(@RequestBody GroupInfoDTO dto) {
        return Result.success(groupService.createGroup(dto));
    }

    @PostMapping("/join")
    public Result<String> joinGroup(@RequestBody GroupJoinDTO dto) {
        return Result.success(groupService.joinGroup(dto.inviteCode()));
    }

    @PostMapping("/quit/{groupId}")
    public Result<String> quitGroup(@PathVariable Long groupId) {
        return Result.success(groupService.quitGroup(groupId));
    }

    @PostMapping("/member/nickname")
    public Result<String> updateGroupNickname(@RequestBody UpdateGroupNicknameDTO dto) {
        return Result.success(groupService.updateGroupNickname(dto));
    }

    @PostMapping("/delete/{groupId}")
    public Result<String> deleteGroup(@PathVariable Long groupId) {
        return Result.success(groupService.deleteGroup(groupId));
    }

    @GetMapping("/my")
    public Result<List<GroupInfoVO>> myGroups() {
        return Result.success(groupService.listMyGroups());
    }

    @GetMapping("/{groupId}/messages")
    public Result<List<GroupMessage>> groupMessages(@PathVariable Long groupId) {
        return Result.success(groupMessageService.history(groupId));
    }

    @PostMapping("/send")
    public Result<GroupMessage> sendMessage(@RequestBody Message message) {
        Long userId = BaseContext.getCurrentId();
        return Result.success(groupMessageService.sendGroupMessage(
                userId, message.groupId(), message.msgType(), message.content(),
                message.audio(), message.audioDuration()));
    }

    /**
     * 标记群消息已读：lastMessageId 为已读游标，进入群聊页面 / 收到新消息时由前端调用。
     */
    @PostMapping("/{groupId}/read")
    public Result<String> markGroupMessageRead(@PathVariable Long groupId,
                                               @RequestParam(required = false) Long lastMessageId) {
        groupMessageService.markGroupRead(groupId, lastMessageId);
        return Result.success("已读");
    }

    /**
     * 查询群消息已读人数（权威）：返回 { messageId, readCount }，前端按 messageId 直接覆盖对应消息的已读人数。
     */
    @GetMapping("/{groupId}/read-count")
    public Result<GroupReadCountVO> groupReadCount(@PathVariable Long groupId,
                                                   @RequestParam(required = false) Long lastMessageId) {
        return Result.success(groupMessageService.countGroupRead(groupId, lastMessageId));
    }

    @GetMapping("/{groupId}/detail")
    public Result<GroupDetailVO> groupDetail(@PathVariable Long groupId) {
        return Result.success(groupService.groupDetail(groupId));
    }

    /**
     * 内部接口：查询群成员 id 列表，供 websocket 服务推送分发使用。
     * 不在网关路由，仅服务间 Feign 调用，免登录鉴权。
     */
    @GetMapping("/internal/{groupId}/member-ids")
    public Result<List<Long>> memberIds(@PathVariable Long groupId) {
        return Result.success(groupMessageService.listMemberIds(groupId));
    }
}