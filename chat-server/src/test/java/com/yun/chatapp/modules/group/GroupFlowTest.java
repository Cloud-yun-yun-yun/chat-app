package com.yun.chatapp.modules.group;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.chatapp.modules.group.dao.GroupInfoMapper;
import com.yun.chatapp.modules.group.dao.GroupMemberMapper;
import com.yun.chatapp.modules.group.dao.GroupMessageMapper;
import com.yun.chatapp.modules.group.model.GroupInfo;
import com.yun.chatapp.modules.group.model.GroupMember;
import com.yun.chatapp.modules.group.model.GroupMessage;
import com.yun.chatapp.modules.user.model.User;
import com.yun.chatapp.modules.user.service.UserService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class GroupFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private UserService userService;

    @Autowired
    private GroupInfoMapper groupInfoMapper;

    @Autowired
    private GroupMemberMapper groupMemberMapper;

    @Autowired
    private GroupMessageMapper groupMessageMapper;

    private final List<String> phones = new ArrayList<>();

    private final List<String> tokens = new ArrayList<>();

    private final List<String> inviteCodes = new ArrayList<>();

    private record TestUser(String token, Long userId) {
    }

    @AfterEach
    void tearDown() {
        for (String inviteCode : inviteCodes) {
            GroupInfo group = groupInfoMapper.selectOne(new LambdaQueryWrapper<GroupInfo>()
                    .eq(GroupInfo::getInviteCode, inviteCode));
            if (group != null) {
                groupMessageMapper.delete(new LambdaQueryWrapper<GroupMessage>()
                        .eq(GroupMessage::getGroupId, group.getId()));
                groupMemberMapper.delete(new LambdaQueryWrapper<GroupMember>()
                        .eq(GroupMember::getGroupId, group.getId()));
                groupInfoMapper.deleteById(group.getId());
            }
        }
        for (String phone : phones) {
            userService.remove(new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
            stringRedisTemplate.delete("sms:code:" + phone);
            stringRedisTemplate.delete("sms:code:limit:" + phone);
        }
        for (String token : tokens) {
            stringRedisTemplate.delete("login:token:" + token);
        }
    }

    @Test
    void createGroup_success_returnsGroupInfo() throws Exception {
        TestUser owner = newUser();
        String inviteCode = createGroup(owner.token(), "测试群");

        mockMvc.perform(post("/api/group/create")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupName\":\"测试群\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.groupName").value("测试群"))
                .andExpect(jsonPath("$.data.groupOwner").value(owner.userId()))
                .andExpect(jsonPath("$.data.inviteCode").value(matchesPattern("\\d{8}")));

        GroupInfo saved = groupInfoMapper.selectOne(new LambdaQueryWrapper<GroupInfo>()
                .eq(GroupInfo::getInviteCode, inviteCode));
        org.junit.jupiter.api.Assertions.assertNotNull(saved);
        Long memberCount = groupMemberMapper.selectCount(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, saved.getId())
                .eq(GroupMember::getUserId, owner.userId()));
        org.junit.jupiter.api.Assertions.assertEquals(1L, memberCount);
    }

    @Test
    void createGroup_emptyName_defaultsToUnnamed() throws Exception {
        TestUser owner = newUser();

        mockMvc.perform(post("/api/group/create")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groupName").value("未命名群聊"))
                .andExpect(jsonPath("$.data.inviteCode").value(matchesPattern("\\d{8}")));
    }

    @Test
    void createGroup_sensitiveName_returns400() throws Exception {
        TestUser owner = newUser();

        mockMvc.perform(post("/api/group/create")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupName\":\"赌博\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void createGroup_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/group/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupName\":\"测试群\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void joinGroup_success_syncsMemberTable() throws Exception {
        TestUser owner = newUser();
        TestUser member = newUser();
        String inviteCode = createGroup(owner.token(), "测试群");
        Long groupId = groupIdOf(inviteCode);

        mockMvc.perform(post("/api/group/join")
                        .header("Authorization", "Bearer " + member.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteCode\":\"" + inviteCode + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data").value("加入成功"));

        Long count = groupMemberMapper.selectCount(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getUserId, member.userId()));
        org.junit.jupiter.api.Assertions.assertEquals(1L, count);
    }

    @Test
    void joinGroup_ownerAlreadyInGroup_returns400() throws Exception {
        TestUser owner = newUser();
        String inviteCode = createGroup(owner.token(), "测试群");

        mockMvc.perform(post("/api/group/join")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteCode\":\"" + inviteCode + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void joinGroup_invalidInviteCode_returns400() throws Exception {
        TestUser member = newUser();

        mockMvc.perform(post("/api/group/join")
                        .header("Authorization", "Bearer " + member.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteCode\":\"00000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void quitGroup_memberOnly_removesMemberRecord() throws Exception {
        TestUser owner = newUser();
        TestUser member = newUser();
        String inviteCode = createGroup(owner.token(), "测试群");
        Long groupId = groupIdOf(inviteCode);
        joinGroup(member.token(), inviteCode);

        mockMvc.perform(post("/api/group/quit/{groupId}", groupId)
                        .header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data").value("退出群聊成功"));

        Long count = groupMemberMapper.selectCount(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getUserId, member.userId()));
        org.junit.jupiter.api.Assertions.assertEquals(0L, count);
        org.junit.jupiter.api.Assertions.assertNotNull(groupInfoMapper.selectById(groupId));
    }

    @Test
    void quitGroup_owner_dissolvesWholeGroup() throws Exception {
        TestUser owner = newUser();
        String inviteCode = createGroup(owner.token(), "测试群");
        Long groupId = groupIdOf(inviteCode);
        groupMessageMapper.insert(GroupMessage.builder()
                .groupId(groupId)
                .senderId(owner.userId())
                .content("测试消息")
                .createTime(LocalDateTime.now())
                .build());

        mockMvc.perform(post("/api/group/quit/{groupId}", groupId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data").value("群主已退出，群聊已解散"));

        org.junit.jupiter.api.Assertions.assertNull(groupInfoMapper.selectById(groupId));
        Long memberCount = groupMemberMapper.selectCount(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId));
        org.junit.jupiter.api.Assertions.assertEquals(0L, memberCount);
        Long messageCount = groupMessageMapper.selectCount(new LambdaQueryWrapper<GroupMessage>()
                .eq(GroupMessage::getGroupId, groupId));
        org.junit.jupiter.api.Assertions.assertEquals(0L, messageCount);
    }

    @Test
    void deleteGroup_nonOwner_returns403() throws Exception {
        TestUser owner = newUser();
        TestUser member = newUser();
        String inviteCode = createGroup(owner.token(), "测试群");
        Long groupId = groupIdOf(inviteCode);
        joinGroup(member.token(), inviteCode);

        mockMvc.perform(post("/api/group/delete/{groupId}", groupId)
                        .header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        org.junit.jupiter.api.Assertions.assertNotNull(groupInfoMapper.selectById(groupId));
    }

    @Test
    void deleteGroup_owner_success() throws Exception {
        TestUser owner = newUser();
        String inviteCode = createGroup(owner.token(), "测试群");
        Long groupId = groupIdOf(inviteCode);

        mockMvc.perform(post("/api/group/delete/{groupId}", groupId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data").value("群聊已解散"));

        org.junit.jupiter.api.Assertions.assertNull(groupInfoMapper.selectById(groupId));
    }

    private TestUser newUser() throws Exception {
        String phone = "1" + String.format("%010d", ThreadLocalRandom.current().nextInt(1_000_000_000));
        MvcResult codeResult = mockMvc.perform(post("/api/user/sms/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String code = dataAsText(codeResult);

        MvcResult loginResult = mockMvc.perform(post("/api/user/sms/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = dataAsText(loginResult);

        User user = userService.getOne(new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
        phones.add(phone);
        tokens.add(token);
        return new TestUser(token, user.getId());
    }

    private String createGroup(String token, String groupName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/group/create")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupName\":\"" + groupName + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String inviteCode = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("inviteCode").asText();
        inviteCodes.add(inviteCode);
        return inviteCode;
    }

    private void joinGroup(String token, String inviteCode) throws Exception {
        mockMvc.perform(post("/api/group/join")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteCode\":\"" + inviteCode + "\"}"))
                .andExpect(status().isOk());
    }

    private Long groupIdOf(String inviteCode) {
        GroupInfo group = groupInfoMapper.selectOne(new LambdaQueryWrapper<GroupInfo>()
                .eq(GroupInfo::getInviteCode, inviteCode));
        return group.getId();
    }

    private String dataAsText(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").asText();
    }
}