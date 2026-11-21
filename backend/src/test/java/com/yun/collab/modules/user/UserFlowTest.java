package com.yun.collab.modules.user;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.collab.modules.user.model.User;
import com.yun.collab.modules.user.service.UserService;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
class UserFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private UserService userService;

    @Autowired
    private ObjectMapper objectMapper;

    private String phone;

    @BeforeEach
    void setUp() {
        phone = randomPhone();
    }

    @AfterEach
    void tearDown() {
        userService.remove(new LambdaQueryWrapper<User>().eq(User::getPhone, phone));
        stringRedisTemplate.delete("sms:code:" + phone);
        stringRedisTemplate.delete("sms:code:limit:" + phone);
    }

    @Test
    void sendSmsCode_success() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/user/sms/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data").value(matchesPattern("\\d{6}")))
                .andReturn();

        String code = objectValue(result);
        org.junit.jupiter.api.Assertions.assertEquals(code,
                stringRedisTemplate.opsForValue().get("sms:code:" + phone));
    }

    @Test
    void sendSmsCode_invalidPhone_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/user/sms/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"12345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void sendSmsCode_withinLimit_returns429() throws Exception {
        mockMvc.perform(post("/api/user/sms/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/user/sms/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void smsLogin_autoRegister_thenViewAndUpdate() throws Exception {
        String code = sendCode(phone);

        String token = login(phone, code);

        mockMvc.perform(get("/api/msg")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1))
                .andExpect(jsonPath("$.data.phone").value(phone))
                .andExpect(jsonPath("$.data.nickname").value(matchesPattern("成员.*")))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        mockMvc.perform(post("/api/msg/update")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"新昵称\",\"avatar\":\"http://example.com/a.png\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        mockMvc.perform(get("/api/msg")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("新昵称"))
                .andExpect(jsonPath("$.data.avatar").value("http://example.com/a.png"));
    }

    @Test
    void smsLogin_wrongCode_returnsUnauthorized() throws Exception {
        sendCode(phone);

        mockMvc.perform(post("/api/user/sms/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"code\":\"000000\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void getCurrentUser_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/msg"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateCurrentUser_allEmpty_returns400() throws Exception {
        String code = sendCode(phone);
        String token = login(phone, code);

        mockMvc.perform(post("/api/msg/update")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"\",\"avatar\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void logout_invalidatesToken() throws Exception {
        String code = sendCode(phone);
        String token = login(phone, code);

        mockMvc.perform(post("/api/user/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1));

        mockMvc.perform(get("/api/msg")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    private String sendCode(String targetPhone) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/user/sms/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + targetPhone + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectValue(result);
    }

    private String login(String targetPhone, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/user/sms/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + targetPhone + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectValue(result);
    }

    private String objectValue(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        return objectMapper.readTree(body).path("data").asText();
    }

    private String randomPhone() {
        return "1" + String.format("%010d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }
}