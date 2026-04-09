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

        MessageListener mandatoryListener = (Message message, byte[] pattern) -> {
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            try {
                long uid = Long.parseLong(body.trim());
                ws.sendToUser(uid, "{\"type\":\"mandatory_announcement\"}");
            } catch (Exception ignored) {
            }
        };
        c.addMessageListener(mandatoryListener, new ChannelTopic("wh:mandatory"));

        MessageListener myTasksListener = (Message message, byte[] pattern) -> {
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            try {
                long uid = Long.parseLong(body.trim());
                ws.sendToUser(uid, "{\"type\":\"my_tasks\"}");
            } catch (Exception ignored) {
            }
        };
        c.addMessageListener(myTasksListener, new ChannelTopic("wh:my_tasks"));
        return c;
    }
}
