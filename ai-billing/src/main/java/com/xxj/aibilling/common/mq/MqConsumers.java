package com.xxj.aibilling.common.mq;

import com.alibaba.fastjson.JSON;
import com.rabbitmq.client.Channel;
import com.xxj.aibilling.common.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

/**
 * MQ 消息消费者：手动ACK + 幂等去重。
 * 原依赖 ISettleService 做结算归档，随结算域删除已移除；保留消费框架与幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MqConsumers {

    private final MqIdempotentHelper idempotentHelper;

    @RabbitListener(queues = RabbitMQConfig.QUEUE_OUTPATIENT, autoStartup = "${mq.consumer.auto-startup:false}")
    public void onOutpatientSettle(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "门诊结算归档");
    }

    @RabbitListener(queues = RabbitMQConfig.QUEUE_REMOTE, autoStartup = "${mq.consumer.auto-startup:false}")
    public void onRemoteSettle(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "异地结算归档");
    }

    @RabbitListener(queues = RabbitMQConfig.QUEUE_RECONCILE, autoStartup = "${mq.consumer.auto-startup:false}")
    public void onReconcile(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "批量对账");
    }

    @RabbitListener(queues = RabbitMQConfig.QUEUE_NOTIFY, autoStartup = "${mq.consumer.auto-startup:false}")
    public void onNotify(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "审核通知");
    }

    private void processMessage(Message message, Channel channel, String bizName) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = JSON.parseObject(new String(message.getBody()), Map.class);
            String messageId = (String) body.get("messageId");

            // 幂等去重：复用 Redisson
            if (!idempotentHelper.tryConsume(messageId)) {
                channel.basicAck(deliveryTag, false);
                return;
            }

            log.info("[{}]消费成功: messageId={}", bizName, messageId);
            // 业务消费逻辑：归档/通知等异步任务在此扩展
            channel.basicAck(deliveryTag, false);

        } catch (Exception e) {
            log.error("[{}]消费异常", bizName, e);
            // 不requeue，由DLX处理
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
