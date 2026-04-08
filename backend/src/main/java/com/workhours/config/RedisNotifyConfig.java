package com.workhours.config;

import com.workhours.ws.WsSessionManager;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;

@Configuration
@ConditionalOnBean(RedisConnectionFactory.class)
public class RedisNotifyConfig {

    @Bean
    RedisMessageListenerContainer notifyRedisContainer(RedisConnectionFactory cf, WsSessionManager ws) {
        RedisMessageListenerContainer c = new RedisMessageListenerContainer();
        c.setConnectionFactory(cf);
        MessageListener listener = (Message message, byte[] pattern) -> {
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            try {
                long uid = Long.parseLong(body.trim());
                ws.sendToUser(uid, "{\"type\":\"notification\"}");
            } catch (Exception ignored) {
            }
        };
        c.addMessageListener(listener, new ChannelTopic("wh:notify"));
        return c;
    }
}
