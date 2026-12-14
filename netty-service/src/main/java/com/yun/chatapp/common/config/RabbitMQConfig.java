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
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 配置：队列/交换机拓扑与两版业务端完全同构（同一 vhost /chat）。
 * 本服务只消费，不生产。信任包覆盖单机版与微服务版两套契约包，
 * 靠 __TypeId__ 还原消息类型后由 @RabbitHandler 按载荷分发。
 */
@Configuration
@EnableRabbit
public class RabbitMQConfig {

    public static final String CHAT_EXCHANGE = "chat.exchange";
    public static final String DLQ_EXCHANGE = "chat.exchange.dlq";

    public static final String QUEUE_USER = "chat.user.q";
    public static final String ROUTING_USER = "chat.user";

    public static final String QUEUE_GROUP = "chat.group.q";
    public static final String ROUTING_GROUP = "chat.group";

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
    public Queue userQueue() { return chatQueue(QUEUE_USER); }

    @Bean
    public Queue groupQueue() { return chatQueue(QUEUE_GROUP); }

    @Bean
    public Queue noticeQueue() { return chatQueue(QUEUE_NOTICE); }

    @Bean
    public Queue userDlqQueue() { return QueueBuilder.durable(QUEUE_USER + ".dlq").build(); }

    @Bean
    public Queue groupDlqQueue() { return QueueBuilder.durable(QUEUE_GROUP + ".dlq").build(); }

    @Bean
    public Queue noticeDlqQueue() { return QueueBuilder.durable(QUEUE_NOTICE + ".dlq").build(); }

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
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        // 多 @RabbitHandler 按载荷分发时必须以 __TypeId__ 为准，不能被方法签名推断覆盖。
        typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.TYPE_ID);
        // 同时信任两版契约包：单机版 modules.*.model + 微服务版 common.model。
        // Spring AMQP 3.x 可信包为完整包名精确匹配，需逐个列出。
        typeMapper.addTrustedPackages(
                "com.yun.chatapp.common.model",
                "com.yun.chatapp.modules.friend.model",
                "com.yun.chatapp.modules.group.model");
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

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
