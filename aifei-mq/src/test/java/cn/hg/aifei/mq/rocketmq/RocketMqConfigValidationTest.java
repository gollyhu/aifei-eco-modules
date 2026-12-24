/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.rocketmq;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.mq.MqException;
import cn.hg.aifei.mq.internal.MqConfig;
import cn.hg.aifei.mq.internal.MqProviderManager;
import java.util.Properties;
import java.util.Set;
import org.junit.Test;

/**
 * rocketmq 后端的<b>配置校验</b>用例：缺少必填键 {@code namesrv-addr} 时，总线构造必须在<b>任何客户端创建 /
 * 建连动作之前</b>以 {@link MqException} 快速失败。
 *
 * <p>本类<b>默认执行</b>、<b>不建连</b>、<b>无 broker 依赖</b>：必填键校验位于创建生产者与消费者客户端之前，
 * 故缺键时用例立即失败而不阻塞，无须 nameserver 可达。</p>
 */
public class RocketMqConfigValidationTest {

    /**
     * 已注册类型集合，取真实注册表，保证断言与实现同步。
     */
    private static final Set<String> REGISTERED = MqProviderManager.types();

    /**
     * RocketMQ：缺 {@code namesrv-addr} 时构造立即抛 {@link MqException}（在创建客户端之前）。
     */
    @Test
    public void shouldFailFastWhenNamesrvAddrMissing() {
        MqConfig config = configOf(RocketMqProvider.TYPE);

        MqException failure = assertThrows(MqException.class, () -> new RocketMqMessageBus(config));
        assertTrue("异常消息应指明缺失的必填键 namesrv-addr，实际为：" + failure.getMessage(),
                failure.getMessage() != null && failure.getMessage().contains("namesrv-addr"));
    }

    /**
     * 构造只声明后端类型、<b>不含该后端任何必填键</b>的配置对象。
     *
     * @param type 后端类型标识
     * @return 仅含 {@code mq.type} 的配置对象
     */
    private static MqConfig configOf(String type) {
        Properties properties = new Properties();
        properties.setProperty(MqConfig.TYPE_KEY, type);
        return MqConfig.parse(properties, REGISTERED, MqConfig.MAIN_INSTANCE_NAME);
    }
}
