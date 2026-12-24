package com.yun.chatapp.modules.user;

import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.modules.user.model.LogoutDTO;
import com.yun.chatapp.modules.user.model.SmsCodeDTO;
import com.yun.chatapp.modules.user.model.SmsLoginDTO;
import com.yun.chatapp.modules.user.model.UpdateUserDTO;
import com.yun.chatapp.modules.user.model.User;
import com.yun.chatapp.modules.user.model.UserBriefVO;
import com.yun.chatapp.modules.user.service.UserService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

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

    /**
     * 上传头像并落库：文件先交给对象存储模块通用能力保存，再把回显路径写进用户表。
     * 返回值为可直接用作 <image> src 的同源路径（/files/avatar/{userId}/xxxx.jpg）。
     */
    @PostMapping("/msg/avatar")
    public Result<String> uploadAvatar(@RequestParam("file") MultipartFile file) {
        return Result.success(userService.updateAvatar(file));
    }
}