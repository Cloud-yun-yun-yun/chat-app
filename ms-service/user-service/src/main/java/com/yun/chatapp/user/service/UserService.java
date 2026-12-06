package com.yun.chatapp.user.service;

import cn.hutool.core.util.DesensitizedUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.common.model.InternalUploadRequest;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.common.model.UploadVO;
import com.yun.chatapp.user.dao.UserMapper;
import com.yun.chatapp.user.feign.FileServiceClient;
import com.yun.chatapp.user.model.SmsCodeDTO;
import com.yun.chatapp.user.model.SmsLoginDTO;
import com.yun.chatapp.user.model.UpdateUserDTO;
import com.yun.chatapp.user.model.User;
import com.yun.chatapp.user.model.UserBriefVO;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService extends ServiceImpl<UserMapper, User> {

    private static final String TOKEN_PREFIX = "login:token:";
    private static final String SMS_CODE_PREFIX = "sms:code:";
    private static final String SMS_LIMIT_PREFIX = "sms:code:limit:";
    private static final long TOKEN_TTL_DAYS = 7L;
    private static final long SMS_CODE_TTL_MINUTES = 5L;
    private static final long SMS_LIMIT_TTL_SECONDS = 60L;
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1\\d{10}$");

    private final StringRedisTemplate stringRedisTemplate;

    private final FileServiceClient fileServiceClient;

    public String sendSmsCode(SmsCodeDTO dto) {
        String phone = dto.phone();
        validatePhone(phone);
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(SMS_LIMIT_PREFIX + phone))) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "发送过于频繁，请稍后再试");
        }

        String code = String.format("%06d", ThreadLocalRandom.current().nextInt(1000000));
        stringRedisTemplate.opsForValue().set(SMS_CODE_PREFIX + phone, code, SMS_CODE_TTL_MINUTES, TimeUnit.MINUTES);
        stringRedisTemplate.opsForValue().set(SMS_LIMIT_PREFIX + phone, "1", SMS_LIMIT_TTL_SECONDS, TimeUnit.SECONDS);
        return code;
    }

    public String loginBySms(SmsLoginDTO dto) {
        String phone = dto.phone();
        validatePhone(phone);

        String storedCode = stringRedisTemplate.opsForValue().get(SMS_CODE_PREFIX + phone);
        if (storedCode == null || !storedCode.equals(dto.code())) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "验证码错误或已过期");
        }
        stringRedisTemplate.delete(SMS_CODE_PREFIX + phone);

        User user = getOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone));
        if (user == null) {
            user = User.builder()
                    .phone(phone)
                    .nickname("成员" + UUID.randomUUID().toString().replace("-", "").substring(0, 8))
                    .avatar("")
                    .createTime(LocalDateTime.now())
                    .build();
            save(user);
        }
        return issueToken(user.getId());
    }

    private void validatePhone(String phone) {
        if (phone == null || !PHONE_PATTERN.matcher(phone).matches()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "手机号格式不正确");
        }
    }

    private String issueToken(Long userId) {
        String token = UUID.randomUUID().toString().replace("-", "");
        stringRedisTemplate.opsForValue().set(
                TOKEN_PREFIX + token,
                String.valueOf(userId),
                TOKEN_TTL_DAYS,
                TimeUnit.DAYS);
        BaseContext.setCurrentId(userId);
        return token;
    }

    public User getCurrentUser() {
        Long currentId = BaseContext.getCurrentId();
        User user = getById(currentId);
        if (user != null) {
            user.setPhone(DesensitizedUtil.mobilePhone(user.getPhone()));
        }
        return user;
    }

    public void updateCurrentUser(UpdateUserDTO dto) {
        String avatar = dto.avatar();
        String nickname = dto.nickname();
        String phone = dto.phone();
        if (!StringUtils.hasText(avatar)
                && !StringUtils.hasText(nickname)
                && !StringUtils.hasText(phone)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "头像、昵称、电话至少填写一项");
        }

        Long currentId = BaseContext.getCurrentId();
        User update = new User();
        update.setId(currentId);
        if (StringUtils.hasText(avatar)) {
            update.setAvatar(avatar);
        }
        if (StringUtils.hasText(nickname)) {
            update.setNickname(nickname);
        }
        if (StringUtils.hasText(phone)) {
            update.setPhone(phone);
        }
        updateById(update);
    }

    public void logout(String token) {
        if (token != null) {
            stringRedisTemplate.delete(TOKEN_PREFIX + token);
        }
        BaseContext.removeCurrentId();
    }

    /**
     * 上传头像：文件字节经 OpenFeign 交给 file-service 通用存储能力，保存到 avatar/{userId}/ 目录，
     * 回显路径（/files/{key}）落库。与拆分前业务语义完全一致，只是存储能力下沉到独立服务。
     */
    public String updateAvatar(MultipartFile file) {
        Long currentId = BaseContext.getCurrentId();
        InternalUploadRequest request = new InternalUploadRequest();
        request.setDir("avatar/" + currentId);
        request.setContentType(file.getContentType());

        try {
            request.setData(Base64.getEncoder().encodeToString(file.getBytes()));
        } catch (IOException e) {
            log.error("头像文件读取失败, userId={}", currentId, e);
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件读取失败", e);
        }

        Result<UploadVO> result = fileServiceClient.uploadInternal(request);
        if (result == null || !Integer.valueOf(1).equals(result.getCode()) || result.getData() == null) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,
                    result != null && result.getMsg() != null ? result.getMsg() : "头像上传失败");
        }

        String avatar = result.getData().getUrl();
        User update = new User();
        update.setId(currentId);
        update.setAvatar(avatar);
        updateById(update);
        return avatar;
    }

    /**
     * 按 id 批量查询用户简要信息（昵称/头像），供关系/群聊等消费方经 Feign 统一获取
     */
    public Map<Long, UserBriefVO> listBriefByUserIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return listByIds(userIds).stream()
                .collect(Collectors.toMap(
                        User::getId,
                        u -> UserBriefVO.builder()
                                .id(u.getId())
                                .nickname(u.getNickname())
                                .avatar(u.getAvatar())
                                .build(),
                        (a, b) -> a));
    }

    /**
     * 按手机号精确查询用户简要信息（内部接口）：供关系服务按手机号搜人 / 发好友申请时定位目标用户。
     * 未找到返回 null，由调用方决定是抛"未找到"还是给出空态。
     */
    public UserBriefVO getBriefByPhone(String phone) {
        if (!StringUtils.hasText(phone)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "请输入手机号");
        }
        User user = getOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone));
        if (user == null) {
            return null;
        }
        return UserBriefVO.builder()
                .id(user.getId())
                .nickname(user.getNickname())
                .avatar(user.getAvatar())
                .build();
    }
}