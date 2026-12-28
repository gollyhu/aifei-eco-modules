/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.mq.MqException;
import cn.hg.aifei.mq.memory.MemoryMessageBus;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Properties;
import org.junit.Test;

/**
 * {@link MqBusFactory} 的类型集合、按类型分派后端与未知类型的报错口径。
 */
public class MqBusFactoryTest {

    /**
     * 假配置中的凭据取值：异常消息里不得出现。
     */
    private static final String SECRET = "s3cr3t-p@ssw0rd";

    /**
     * 已知类型集合固定为 7 个后端且顺序稳定，且不可被外部修改。
     */
    @Test
    public void shouldExposeStableTypes() {
        assertEquals(Arrays.asList("memory", "rocketmq", "mqtt", "mqtt5", "rabbitmq", "kafka", "redisstream"),
                new ArrayList<>(MqBusFactory.types()));
        assertThrows("types() 不得被外部修改", UnsupportedOperationException.class,
                () -> MqBusFactory.types().add("nosuch"));
    }

    /**
     * 每个已知类型都分派到自己的后端：内存后端直接建成总线；其余后端在缺必填键时由自己的实现报出各自的
     * 必填键缺失，据此可确认分派目标（这些检查都发生在建连之前，故用例不触碰网络）。
     */
    @Test
    public void shouldDispatchEachTypeToItsBackend() {
        AbstractMessageBus memory = MqBusFactory.create(configOf(MqConfig.DEFAULT_TYPE));
        try {
            assertTrue("memory 类型应建成内存后端的总线",
                    memory instanceof MemoryMessageBus);
        } finally {
            memory.close();
        }

        assertRequiredKeyMissing("rocketmq", "rocketmq nameserver address is required");
        assertRequiredKeyMissing("mqtt", "mqtt broker url is required");
        assertRequiredKeyMissing("mqtt5", "mqtt5 broker url is required");
        assertRequiredKeyMissing("rabbitmq", "rabbitmq host is required");
        assertRequiredKeyMissing("kafka", "kafka bootstrap servers are required");
        assertRequiredKeyMissing("redisstream", "redisstream host is required");
    }

    /**
     * 类型没有对应后端时抛 {@link MqException}：消息含 {@code mq.type=<type>} 与补齐依赖的提示，并列出已知类型，
     * 不泄露任何配置取值。
     */
    @Test
    public void shouldFailWithoutLeakingCredentialsWhenTypeUnknown() {
        Properties properties = new Properties();
        properties.setProperty(MqConfig.TYPE_KEY, "nosuch");
        properties.setProperty("mq.nosuch.password", SECRET);
        properties.setProperty("mq.nosuch.username", SECRET);
        // 以「任意类型都合法」的白名单解析出类型为 nosuch 的配置：未知类型的判定落在工厂内
        MqConfig config = MqConfig.parse(properties, Collections.singleton("nosuch"),
                MqConfig.MAIN_INSTANCE_NAME);

        MqException failure = assertThrows(MqException.class, () -> MqBusFactory.create(config));

        String message = failure.getMessage();
        assertTrue("消息应含 mq.type=nosuch，实际：" + message, message.contains("mq.type=nosuch"));
        assertTrue("消息应提示排查取值与客户端依赖，实际：" + message,
                message.contains("check mq.type and add the matching client dependency"));
        assertTrue("消息应列出已知类型，实际：" + message,
                message.contains("known types: " + MqBusFactory.types()));
        assertFalse("消息不得泄露配置取值，实际：" + message, message.contains(SECRET));
    }

    /**
     * 配置对象为 {@code null} 时失败。
     */
    @Test
    public void shouldRejectNullConfig() {
        assertThrows(IllegalArgumentException.class, () -> MqBusFactory.create(null));
    }

    /**
     * 断言某类型在缺必填键时由该后端报出必填键缺失，据此确认工厂把它分派给了哪个后端。
     *
     * @param type 后端类型
     * @param expectedMessage 该后端必填键缺失时的异常消息片段
     */
    private static void assertRequiredKeyMissing(String type, String expectedMessage) {
        MqConfig config = configOf(type);

        MqException failure = assertThrows(MqException.class, () -> MqBusFactory.create(config));
        String message = failure.getMessage();
        assertTrue("类型 " + type + " 应分派到自己的后端，实际消息：" + message,
                message != null && message.contains(expectedMessage));
    }

    /**
     * 只声明后端类型、不含该后端任何配置键的配置对象。
     *
     * @param type 后端类型标识
     * @return 配置对象
     */
    private static MqConfig configOf(String type) {
        Properties properties = new Properties();
        properties.setProperty(MqConfig.TYPE_KEY, type);
        return MqConfig.parse(properties, MqBusFactory.types(), MqConfig.MAIN_INSTANCE_NAME);
    }
}
