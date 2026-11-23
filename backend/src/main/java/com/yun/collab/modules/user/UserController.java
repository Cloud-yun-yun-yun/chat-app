package com.yun.collab.modules.user;

import com.yun.collab.common.result.Result;
import com.yun.collab.modules.user.model.LogoutDTO;
import com.yun.collab.modules.user.model.SmsCodeDTO;
import com.yun.collab.modules.user.model.SmsLoginDTO;
import com.yun.collab.modules.user.model.UpdateUserDTO;
import com.yun.collab.modules.user.model.User;
import com.yun.collab.modules.user.model.UserBriefVO;
import com.yun.collab.modules.user.service.UserService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PostMapping("/user/sms/code")
    public Result<String> sendSmsCode(@RequestBody SmsCodeDTO dto) {
        return Result.success(userService.sendSmsCode(dto));
    }

    @PostMapping("/user/sms/login")
    public Result<String> smsLogin(@RequestBody SmsLoginDTO dto) {
        return Result.success(userService.loginBySms(dto));
    }

    @PostMapping("/user/logout")
    public Result<Void> logout(@RequestBody LogoutDTO dto) {
        userService.logout(dto.token());
        return Result.success();
    }

    @GetMapping("/msg")
    public Result<User> getCurrentUser() {
        return Result.success(userService.getCurrentUser());
    }

    @PostMapping("/user/briefs")
    public Result<Map<Long, UserBriefVO>> userBriefs(@RequestBody List<Long> userIds) {
        return Result.success(userService.listBriefByUserIds(userIds));
    }

    @PostMapping("/msg/update")
    public Result<Void> updateCurrentUser(@RequestBody UpdateUserDTO dto) {
        userService.updateCurrentUser(dto);
        return Result.success();
    }
}