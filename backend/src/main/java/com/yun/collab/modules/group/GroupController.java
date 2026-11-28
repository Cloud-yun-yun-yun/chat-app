package com.yun.collab.modules.group;


import com.yun.collab.common.context.BaseContext;
import com.yun.collab.common.model.Message;
import com.yun.collab.common.model.Result;
import com.yun.collab.modules.group.model.GroupDetailVO;
import com.yun.collab.modules.group.model.GroupInfoDTO;
import com.yun.collab.modules.group.model.GroupInfoVO;
import com.yun.collab.modules.group.model.GroupJoinDTO;
import com.yun.collab.modules.group.model.UpdateGroupNicknameDTO;
import com.yun.collab.modules.group.model.GroupMessage;
import com.yun.collab.modules.group.service.GroupInfoService;
import com.yun.collab.modules.group.service.GroupMessageService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
        return Result.success(groupMessageService.sendGroupMessage(userId, message.groupId(), message.content()));
    }

    @GetMapping("/{groupId}/detail")
    public Result<GroupDetailVO> groupDetail(@PathVariable Long groupId) {
        return Result.success(groupService.groupDetail(groupId));
    }
}