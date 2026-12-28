/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import cn.hg.aifei.mq.internal.MqConfig;
import cn.hg.aifei.mq.internal.MqInstanceManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link MqInstanceManager} 的多实例登记、按名取用与清除，以及取用期的状态 / 参数异常。
 */
public class MqInstanceManagerTest {

    /**
     * 命名实例名；主实例名用 {@link MqConfig#MAIN_INSTANCE_NAME}。
     */
    private static final String NAMED = "orders";

    /**
     * 每个用例前清空登记，避免静态状态串场。
     */
    @Before
    public void setUp() {
        MqInstanceManager.clear();
    }

    /**
     * 每个用例后清空登记。
     */
    @After
    public void tearDown() {
        MqInstanceManager.clear();
    }

    /**
     * 未登记任何实例时按名取客户端抛 {@link IllegalStateException}。
     */
    @Test
    public void shouldFailWhenNotRegistered() {
        assertThrows(IllegalStateException.class,
                () -> MqInstanceManager.client(MqConfig.MAIN_INSTANCE_NAME));
    }

    /**
     * 登记后按名取到同一实例，且各实例互不串场。
     */
    @Test
    public void shouldReturnRegisteredInstances() {
        MqClient client = new StubClient();
        MqClient namedClient = new StubClient();
        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, client);
        MqInstanceManager.register(NAMED, namedClient);

        assertSame(client, MqInstanceManager.client(MqConfig.MAIN_INSTANCE_NAME));
        assertSame(namedClient, MqInstanceManager.client(NAMED));
    }

    /**
     * 清除后取用立即失败。
     */
    @Test
    public void shouldFailAfterClear() {
        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, new StubClient());
        MqInstanceManager.register(NAMED, new StubClient());

        MqInstanceManager.clear();

        assertThrows(IllegalStateException.class,
                () -> MqInstanceManager.client(MqConfig.MAIN_INSTANCE_NAME));
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.client(NAMED));
    }

    /**
     * 登记时实例名非法或客户端为 {@code null} 都失败。
     */
    @Test
    public void shouldRejectNullArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, null));
        assertThrows(IllegalArgumentException.class,
                () -> MqInstanceManager.register("", new StubClient()));
    }

    /**
     * 取用期判定顺序为先状态、后参数：未登记前实例名非法也抛状态异常，登记后未注册才抛参数异常。
     */
    @Test
    public void shouldJudgeStateBeforeInstanceName() {
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.client(""));
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.client("a.b"));

        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, new StubClient());

        assertThrows(IllegalArgumentException.class, () -> MqInstanceManager.client(""));
        assertThrows(IllegalArgumentException.class, () -> MqInstanceManager.client("a b"));
        assertThrows(IllegalArgumentException.class, () -> MqInstanceManager.client("payments"));
    }

    /**
     * 仅用于登记测试的最小消息客户端。
     */
    private static final class StubClient implements MqClient {

        @Override
        public SendResult send(Message message) {
            return null;
        }

        @Override
        public SendResult send(String topic, byte[] payload) {
            return null;
        }

        @Override
        public SendResult send(String topic, String text) {
            return null;
        }

        @Override
        public void subscribe(String topic, MessageListener listener) {
        }

        @Override
        public void unsubscribe(String topic, MessageListener listener) {
        }
    }
}
