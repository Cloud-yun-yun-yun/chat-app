package com.yun.chatapp.modules.friend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.chatapp.modules.friend.dao.FriendMapper;
import com.yun.chatapp.modules.friend.dao.FriendRequestMapper;
import com.yun.chatapp.modules.friend.dao.PrivateMessageMapper;
import com.yun.chatapp.modules.friend.model.FriendRequest;
import com.yun.chatapp.modules.friend.model.PrivateMessage;
import com.yun.chatapp.modules.user.dao.UserMapper;
import com.yun.chatapp.modules.user.model.User;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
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
class FriendFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private FriendRequestMapper friendRequestMapper;

    @Autowired
    private FriendMapper friendMapper;

    @Autowired
    private PrivateMessageMapper privateMessageMapper;

    private final List<String> phones = new ArrayList<>();

    private final List<String> tokens = new ArrayList<>();

    private final List<Long> cleanupUserIds = new ArrayList<>();

    private record TestUser(String token, Long userId) {
    }

    @AfterEach
    void tearDown() {
        for (TestUser u : createdUsers) {
            friendRequestMapper.delete(new LambdaQueryWrapper<FriendRequest>()
                    .eq(FriendRequest::getFromUserId, u.userId())
                    .or()
                    .eq(FriendRequest::getToUserId, u.userId()));
            friendMapper.delete(new LambdaQueryWrapper<com.yun.chatapp.modules.friend.model.Friend>()
                    .eq(com.yun.chatapp.modules.friend.model.Friend::getUserId, u.userId())
                    .or()
                    .eq(com.yun.chatapp.modules.friend.model.Friend::getFriendId, u.userId()));
            privateMessageMapper.delete(new LambdaQueryWrapper<PrivateMessage>()
                    .eq(PrivateMessage::getFromUserId, u.userId())
                    .or()
                    .eq(PrivateMessage::getToUserId, u.userId()));
        }
        for (String phone : phones) {
            userMapper.delete(new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
            stringRedisTemplate.delete("sms:code:" + phone);
            stringRedisTemplate.delete("sms:code:limit:" + phone);
        }
        for (String token : tokens) {
            stringRedisTemplate.delete("login:token:" + token);
        }
    }

    private final List<TestUser> createdUsers = new ArrayList<>();

    /**
     * 完整链路：
     * 申请方 A 发送申请（落库 to_user_read=0）→ 接收方 B 申请列表看到 IN + 未读
     * → B 标记已读（to_user_read=1）→ B 同意 → 双向好友建立 + 默认打招呼消息
     * 走私聊链路（from=B, to=A）→ A 的好友列表中出现该消息且未读=1
     */
    @Test
    void friendRequest_fullFlow_acceptSendsGreeting() throws Exception {
        TestUser a = newUser();
        TestUser b = newUser();
        String bPhone = phoneOf(b.userId());

        // 1. A 发送好友申请给 B
        mockMvc.perform(post("/api/friend/request")
                        .header("Authorization", "Bearer " + a.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + bPhone + "\",\"message\":\"我是A\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        // 2. 落库校验：status=0、to_user_read=0
        FriendRequest saved = friendRequestMapper.selectOne(
                new LambdaQueryWrapper<FriendRequest>()
                        .eq(FriendRequest::getFromUserId, a.userId())
                        .eq(FriendRequest::getToUserId, b.userId()));
        Assertions.assertNotNull(saved);
        Assertions.assertEquals(0, saved.getStatus());
        Assertions.assertEquals(0, saved.getToUserRead());

        // 3. B 的申请列表：IN + 未读
        mockMvc.perform(get("/api/friend/request/list")
                        .header("Authorization", "Bearer " + b.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data[0].direction").value("IN"))
                .andExpect(jsonPath("$.data[0].toUserRead").value(0))
                .andExpect(jsonPath("$.data[0].status").value(0));

        // 4. B 标记已读
        mockMvc.perform(put("/api/friend/request/read")
                        .header("Authorization", "Bearer " + b.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        FriendRequest read = friendRequestMapper.selectById(saved.getId());
        Assertions.assertEquals(1, read.getToUserRead());

        // 5. B 同意申请
        mockMvc.perform(post("/api/friend/request/handle")
                        .header("Authorization", "Bearer " + b.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestId\":" + saved.getId() + ",\"accept\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        // 6. 双向好友关系已建立
        Long ab = friendMapper.selectCount(new LambdaQueryWrapper<com.yun.chatapp.modules.friend.model.Friend>()
                .eq(com.yun.chatapp.modules.friend.model.Friend::getUserId, a.userId())
                .eq(com.yun.chatapp.modules.friend.model.Friend::getFriendId, b.userId()));
        Long ba = friendMapper.selectCount(new LambdaQueryWrapper<com.yun.chatapp.modules.friend.model.Friend>()
                .eq(com.yun.chatapp.modules.friend.model.Friend::getUserId, b.userId())
                .eq(com.yun.chatapp.modules.friend.model.Friend::getFriendId, a.userId()));
        Assertions.assertEquals(1L, ab);
        Assertions.assertEquals(1L, ba);

        // 7. 默认打招呼消息已走私聊链路落库：from=B(接收方) to=A(申请方)
        List<PrivateMessage> greetings = privateMessageMapper.selectList(
                new LambdaQueryWrapper<PrivateMessage>()
                        .eq(PrivateMessage::getFromUserId, b.userId())
                        .eq(PrivateMessage::getToUserId, a.userId()));
        Assertions.assertEquals(1, greetings.size());
        PrivateMessage greeting = greetings.get(0);
        Assertions.assertEquals("我们已成功添加为好友，现在可以开始聊天啦~", greeting.getContent());
        Assertions.assertEquals(PrivateMessage.MSG_TYPE_TEXT, greeting.getMsgType());

        // 8. A 的好友列表出现该会话，消息未读=1
        mockMvc.perform(get("/api/friend/list")
                        .header("Authorization", "Bearer " + a.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data[0].friendId").value(b.userId()))
                .andExpect(jsonPath("$.data[0].lastMessage").value("我们已成功添加为好友，现在可以开始聊天啦~"))
                .andExpect(jsonPath("$.data[0].unreadCount").value(1));
    }

    /**
     * 拒绝申请：不建立好友关系，不发送默认消息
     */
    @Test
    void friendRequest_reject_doesNotSendGreeting() throws Exception {
        TestUser a = newUser();
        TestUser b = newUser();

        mockMvc.perform(post("/api/friend/request")
                        .header("Authorization", "Bearer " + a.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phoneOf(b.userId()) + "\"}"))
                .andExpect(status().isOk());

        FriendRequest saved = friendRequestMapper.selectOne(
                new LambdaQueryWrapper<FriendRequest>()
                        .eq(FriendRequest::getFromUserId, a.userId())
                        .eq(FriendRequest::getToUserId, b.userId()));

        mockMvc.perform(post("/api/friend/request/handle")
                        .header("Authorization", "Bearer " + b.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestId\":" + saved.getId() + ",\"accept\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        Long ab = friendMapper.selectCount(new LambdaQueryWrapper<com.yun.chatapp.modules.friend.model.Friend>()
                .eq(com.yun.chatapp.modules.friend.model.Friend::getUserId, a.userId())
                .eq(com.yun.chatapp.modules.friend.model.Friend::getFriendId, b.userId()));
        Assertions.assertEquals(0L, ab);
        Long greetings = privateMessageMapper.selectCount(
                new LambdaQueryWrapper<PrivateMessage>()
                        .eq(PrivateMessage::getFromUserId, b.userId())
                        .eq(PrivateMessage::getToUserId, a.userId()));
        Assertions.assertEquals(0L, greetings);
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

        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
        TestUser u = new TestUser(token, user.getId());
        phones.add(phone);
        tokens.add(token);
        createdUsers.add(u);
        return u;
    }

    private String phoneOf(Long userId) {
        User user = userMapper.selectById(userId);
        return user.getPhone();
    }

    private String dataAsText(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").asText();
    }
}