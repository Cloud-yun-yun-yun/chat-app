package com.yun.chatapp.common.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 公共配置：与单机版 backend common.config 完全一致的交换机/队列拓扑。
 * <p>
 * 微服务只拆服务不拆 MQ：relation-service / websocket-service（及后续 group-service）
 * 全部连到同一套交换机队列，配置只在此维护一份，需要 MQ 的服务配置好
 * spring.rabbitmq 连接即自动生效（由 @ConditionalOnProperty 控制，不配连接的服务不装配）。
 */
@Configuration
@EnableRabbit
@ConditionalOnProperty(prefix = "spring.rabbitmq", name = "host")
public class RabbitMQConfig {

    /** 聊天消息交换机（Topic） */
    public static final String CHAT_EXCHANGE = "chat.exchange";

    /** 死信交换机（Direct） */
    public static final String DLQ_EXCHANGE = "chat.exchange.dlq";

    /** 私聊队列与路由键 */
    public static final String QUEUE_USER = "chat.user.q";
    public static final String ROUTING_USER = "chat.user";

    /** 群聊队列与路由键 */
    public static final String QUEUE_GROUP = "chat.group.q";
    public static final String ROUTING_GROUP = "chat.group";

    /** 通知队列与路由键 */
    public static final String QUEUE_NOTICE = "chat.notice.q";
    public static final String ROUTING_NOTICE = "chat.notice";

    @Bean
    public TopicExchange chatExchange() {
        return ExchangeBuilder.topicExchange(CHAT_EXCHANGE).durable(true).build();
    }

    @Bean
    public DirectExchange chatDlqExchange() {
        return ExchangeBuilder.directExchange(DLQ_EXCHANGE).durable(true).build();
    }

    private Queue chatQueue(String name) {
        return QueueBuilder.durable(name)
                .withArgument("x-dead-letter-exchange", DLQ_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", name)
                .withArgument("x-single-active-consumer", true)
                .build();
    }

    @Bean
    public Queue userQueue() {
        return chatQueue(QUEUE_USER);
    }

    @Bean
    public Queue groupQueue() {
        return chatQueue(QUEUE_GROUP);
    }

    @Bean
    public Queue noticeQueue() {
        return chatQueue(QUEUE_NOTICE);
    }

    @Bean
    public Queue userDlqQueue() {
        return QueueBuilder.durable(QUEUE_USER + ".dlq").build();
    }

    @Bean
    public Queue groupDlqQueue() {
        return QueueBuilder.durable(QUEUE_GROUP + ".dlq").build();
    }

    @Bean
    public Queue noticeDlqQueue() {
        return QueueBuilder.durable(QUEUE_NOTICE + ".dlq").build();
    }

    @Bean
    public Binding userBinding() {
        return BindingBuilder.bind(userQueue()).to(chatExchange()).with(ROUTING_USER);
    }

    @Bean
    public Binding groupBinding() {
        return BindingBuilder.bind(groupQueue()).to(chatExchange()).with(ROUTING_GROUP);
    }

    @Bean
    public Binding noticeBinding() {
        return BindingBuilder.bind(noticeQueue()).to(chatExchange()).with(ROUTING_NOTICE);
    }

    @Bean
    public Binding userDlqBinding() {
        return BindingBuilder.bind(userDlqQueue()).to(chatDlqExchange()).with(QUEUE_USER);
    }

    @Bean
    public Binding groupDlqBinding() {
        return BindingBuilder.bind(groupDlqQueue()).to(chatDlqExchange()).with(QUEUE_GROUP);
    }

    @Bean
    public Binding noticeDlqBinding() {
        return BindingBuilder.bind(noticeDlqQueue()).to(chatDlqExchange()).with(QUEUE_NOTICE);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter();
        // 反序列化按消息头的 __TypeId__ 还原业务对象（PrivateMessage/MessageReadEvent/GroupMessage）
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        // 以 __TypeId__ 为准：监听方法按载荷类型分发时，推断类型为空，
        // 必须依赖消息头里的真实类型，不能被方法签名影响。
        typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.TYPE_ID);
        // 生产端与消费端共用 common 模型包（与单机版 __TypeId__ 契约同构，只是包名收拢到公共模块）
        typeMapper.addTrustedPackages("com.yun.chatapp.common.model");
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

    /**
     * 监听容器工厂：让 @RabbitListener 的消费端与 RabbitTemplate 发送端共用同一 JSON 转换器。
     * 缺省情况下容器工厂是 Spring Boot 装配的 SimpleRabbitListenerContainerFactory，
     * 但那套工厂不会自动套用自定义 MessageConverter，@RabbitListener 拿到的
     * 是原始 org.springframework.amqp.core.Message（payload 类型不匹配）。
     * 这里沿用 Boot 的 configurer 保留重试/确认等默认项，再显式覆盖消息转换器。
     */
    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory, MessageConverter jsonMessageConverter,
            SimpleRabbitListenerContainerFactoryConfigurer configurer) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setMessageConverter(jsonMessageConverter);
        return factory;
    }
}