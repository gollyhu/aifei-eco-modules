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
     * 未登记任何实例时按名取生产者与消费者都抛 {@link IllegalStateException}。
     */
    @Test
    public void shouldFailWhenNotRegistered() {
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.producer(MqConfig.MAIN_INSTANCE_NAME));
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.consumer(MqConfig.MAIN_INSTANCE_NAME));
    }

    /**
     * 登记后按名取到同一实例，且各实例互不串场。
     */
    @Test
    public void shouldReturnRegisteredInstances() {
        Producer producer = new StubProducer();
        Consumer consumer = new StubConsumer();
        Producer namedProducer = new StubProducer();
        Consumer namedConsumer = new StubConsumer();
        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, producer, consumer);
        MqInstanceManager.register(NAMED, namedProducer, namedConsumer);

        assertSame(producer, MqInstanceManager.producer(MqConfig.MAIN_INSTANCE_NAME));
        assertSame(consumer, MqInstanceManager.consumer(MqConfig.MAIN_INSTANCE_NAME));
        assertSame(namedProducer, MqInstanceManager.producer(NAMED));
        assertSame(namedConsumer, MqInstanceManager.consumer(NAMED));
    }

    /**
     * 清除后取用立即失败。
     */
    @Test
    public void shouldFailAfterClear() {
        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, new StubProducer(), new StubConsumer());
        MqInstanceManager.register(NAMED, new StubProducer(), new StubConsumer());

        MqInstanceManager.clear();

        assertThrows(IllegalStateException.class, () -> MqInstanceManager.producer(MqConfig.MAIN_INSTANCE_NAME));
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.consumer(MqConfig.MAIN_INSTANCE_NAME));
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.producer(NAMED));
    }

    /**
     * 登记时实例名非法或生产 / 消费者为 {@code null} 都失败。
     */
    @Test
    public void shouldRejectNullArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, null, new StubConsumer()));
        assertThrows(IllegalArgumentException.class,
                () -> MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, new StubProducer(), null));
        assertThrows(IllegalArgumentException.class,
                () -> MqInstanceManager.register("", new StubProducer(), new StubConsumer()));
    }

    /**
     * 取用期判定顺序为先状态、后参数：未登记前实例名非法也抛状态异常，登记后未注册才抛参数异常。
     */
    @Test
    public void shouldJudgeStateBeforeInstanceName() {
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.producer(""));
        assertThrows(IllegalStateException.class, () -> MqInstanceManager.consumer("a.b"));

        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, new StubProducer(), new StubConsumer());

        assertThrows(IllegalArgumentException.class, () -> MqInstanceManager.producer(""));
        assertThrows(IllegalArgumentException.class, () -> MqInstanceManager.producer("a b"));
        assertThrows(IllegalArgumentException.class, () -> MqInstanceManager.producer("payments"));
        assertThrows(IllegalArgumentException.class, () -> MqInstanceManager.consumer("payments"));
    }

    /**
     * 仅用于登记测试的最小生产者。
     */
    private static final class StubProducer implements Producer {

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
    }

    /**
     * 仅用于登记测试的最小消费者。
     */
    private static final class StubConsumer implements Consumer {

        @Override
        public void subscribe(String topic, MessageListener listener) {
        }

        @Override
        public void unsubscribe(String topic, MessageListener listener) {
        }
    }
}
