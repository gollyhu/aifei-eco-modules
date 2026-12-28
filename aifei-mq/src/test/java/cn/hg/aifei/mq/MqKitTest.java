/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import cn.hg.aifei.mq.internal.MqConfig;
import cn.hg.aifei.mq.internal.MqInstanceManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link MqKit} 的未启动状态异常、实例名参数校验与对已登记实例的转发。
 */
public class MqKitTest {

    /**
     * 命名实例名；主实例名用 {@link MqConfig#MAIN_INSTANCE_NAME}。
     */
    private static final String NAMED = "orders";

    /**
     * 每个用例前清空登记，模拟未启动。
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
     * 未启动时取实例与镜像方法都抛 {@link IllegalStateException}。
     */
    @Test
    public void shouldFailBeforeStart() {
        assertThrows(IllegalStateException.class, MqKit::use);
        assertThrows(IllegalStateException.class, () -> MqKit.use(NAMED));
        assertThrows(IllegalStateException.class, () -> MqKit.send("t", "x"));
        assertThrows(IllegalStateException.class, () -> MqKit.send("t", new byte[] {1}));
        assertThrows(IllegalStateException.class, () -> MqKit.send(Message.of("t", new byte[] {1})));
        assertThrows(IllegalStateException.class, () -> MqKit.subscribe("t", message -> {
        }));
        assertThrows(IllegalStateException.class, () -> MqKit.unsubscribe("t", message -> {
        }));
    }

    /**
     * 判定顺序为先状态、后参数：未启动时即使实例名非法也抛 {@link IllegalStateException}。
     */
    @Test
    public void shouldJudgeStateBeforeInstanceName() {
        assertThrows(IllegalStateException.class, () -> MqKit.use(""));
        assertThrows(IllegalStateException.class, () -> MqKit.use("a.b"));
        assertThrows(IllegalStateException.class, () -> MqKit.use("a:b"));
        assertThrows(IllegalStateException.class, () -> MqKit.use("names"));
    }

    /**
     * 已启动但实例名非法或未注册时抛 {@link IllegalArgumentException}。
     */
    @Test
    public void shouldRejectIllegalOrUnknownInstanceName() {
        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, new RecordingClient());

        assertThrows(IllegalArgumentException.class, () -> MqKit.use("payments"));
        assertThrows(IllegalArgumentException.class, () -> MqKit.use(null));
        assertThrows(IllegalArgumentException.class, () -> MqKit.use(""));
        assertThrows(IllegalArgumentException.class, () -> MqKit.use("a b"));
        assertThrows(IllegalArgumentException.class, () -> MqKit.use("names"));
    }

    /**
     * 已登记时只做转发，不重复校验、不改写参数；取到的就是登记的那个实例。
     */
    @Test
    public void shouldForwardToRegisteredInstances() {
        RecordingClient main = new RecordingClient();
        RecordingClient named = new RecordingClient();
        MqInstanceManager.register(MqConfig.MAIN_INSTANCE_NAME, main);
        MqInstanceManager.register(NAMED, named);

        SendResult textResult = MqKit.send("t1", "hello");
        assertEquals("t1", main.topic);
        assertEquals("hello", main.text);
        assertEquals("t1", textResult.topic());
        assertEquals(RecordingClient.MESSAGE_ID, textResult.messageId());

        MqKit.send("t2", new byte[] {1, 2});
        assertEquals("t2", main.topic);
        assertArrayEquals(new byte[] {1, 2}, main.payloadBytes);

        Message message = Message.of("t3", new byte[] {3});
        MqKit.send(message);
        assertSame(message, main.message);

        MessageListener listener = received -> {
        };
        MqKit.subscribe("s1", listener);
        assertEquals("s1", main.subscribedTopic);
        assertSame(listener, main.subscribedListener);

        MqKit.unsubscribe("s1", listener);
        assertEquals("s1", main.unsubscribedTopic);
        assertSame(listener, main.unsubscribedListener);

        assertSame(main, MqKit.use());
        assertSame(named, MqKit.use(NAMED));
        assertSame(main, MqKit.use());
    }

    /**
     * 记录调用的消息客户端。
     */
    private static final class RecordingClient implements MqClient {

        /**
         * 固定返回的消息标识。
         */
        private static final String MESSAGE_ID = "1";

        private String topic;

        private String text;

        private byte[] payloadBytes;

        private Message message;

        private String subscribedTopic;

        private MessageListener subscribedListener;

        private String unsubscribedTopic;

        private MessageListener unsubscribedListener;

        @Override
        public SendResult send(Message message) {
            this.message = message;
            return SendResult.of(message.topic(), MESSAGE_ID);
        }

        @Override
        public SendResult send(String topic, byte[] payload) {
            this.topic = topic;
            this.payloadBytes = payload;
            return SendResult.of(topic, MESSAGE_ID);
        }

        @Override
        public SendResult send(String topic, String text) {
            this.topic = topic;
            this.text = text;
            return SendResult.of(topic, MESSAGE_ID);
        }

        @Override
        public void subscribe(String topic, MessageListener listener) {
            this.subscribedTopic = topic;
            this.subscribedListener = listener;
        }

        @Override
        public void unsubscribe(String topic, MessageListener listener) {
            this.unsubscribedTopic = topic;
            this.unsubscribedListener = listener;
        }
    }
}
