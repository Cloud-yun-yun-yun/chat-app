package com.yun.chatapp.modules.user.service;

import cn.hutool.core.util.DesensitizedUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.modules.objectStorge.service.ObjectStorageService;
import com.yun.chatapp.modules.user.dao.UserMapper;
import com.yun.chatapp.modules.user.model.SmsCodeDTO;
import com.yun.chatapp.modules.user.model.SmsLoginDTO;
import com.yun.chatapp.modules.user.model.UpdateUserDTO;
import com.yun.chatapp.modules.user.model.User;
import com.yun.chatapp.modules.user.model.UserBriefVO;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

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

    private final ObjectStorageService objectStorageService;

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
     * 上传头像：对象存储通用能力保存到 avatar/{userId}/ 目录，回显路径（/files/{key}）落库。
     */
    public String updateAvatar(MultipartFile file) {
        Long currentId = BaseContext.getCurrentId();
        String key = objectStorageService.upload(file, "avatar/" + currentId);
        String avatar = "/files/" + key;
        User update = new User();
        update.setId(currentId);
        update.setAvatar(avatar);
        updateById(update);
        return avatar;
    }

    /**
     * 按 id 批量查询用户简要信息（昵称/头像），供聊天页渲染消息气泡时一次性拉取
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
}