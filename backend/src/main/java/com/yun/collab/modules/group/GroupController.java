package com.yun.collab.modules.group;


import com.yun.collab.common.result.Result;
import com.yun.collab.modules.group.model.GroupInfoDTO;
import com.yun.collab.modules.group.model.GroupInfoVO;
import com.yun.collab.modules.group.model.GroupJoinDTO;
import com.yun.collab.modules.group.service.GroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/group")
@RequiredArgsConstructor
public class GroupController {

    private final GroupService groupService;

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

    @PostMapping("/delete/{groupId}")
    public Result<String> deleteGroup(@PathVariable Long groupId) {
        return Result.success(groupService.deleteGroup(groupId));
    }
}