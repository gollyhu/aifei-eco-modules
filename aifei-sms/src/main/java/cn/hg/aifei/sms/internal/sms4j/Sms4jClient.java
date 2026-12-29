/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.hg.aifei.sms.SmsClient;
import cn.hg.aifei.sms.SmsException;
import cn.hg.aifei.sms.SmsResult;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import cn.hg.aifei.sms.internal.SmsErrors;
import java.util.LinkedHashMap;
import java.util.Map;
import org.dromara.sms4j.api.SmsBlend;
import org.dromara.sms4j.api.entity.SmsResponse;

/**
 * {@link SmsClient} 的发送实现（适配层）：校验 → 装配状态校验 → 调 sms4j {@link SmsBlend}
 * → 结果 / 异常翻译。
 *
 * <p>无可变共享状态，可并发调用；底层 {@code SmsBlend} 的线程安全由 sms4j 保证，模块不额外加锁。
 * 模板变量先复制为 {@code LinkedHashMap} 再交给 sms4j，不修改调用方传入的 {@code Map}。</p>
 */
public final class Sms4jClient implements SmsClient {

    /** 厂商数据中的流水号字段，按优先级排列。 */
    private static final String[] REQUEST_ID_KEYS = {"BizId", "MessageId", "RequestId", "bizId", "messageId"};

    private final String channelName;
    private final SmsBlend blend;

    /**
     * @param channelName 通道标识
     * @param blend       sms4j 发送实例
     */
    public Sms4jClient(String channelName, SmsBlend blend) {
        this.channelName = channelName;
        this.blend = blend;
    }

    /**
     * 模板化发送：校验参数与装配状态后调 sms4j 发送，成功翻译为结果、失败翻译为模块异常。
     *
     * @param phoneNumber 手机号
     * @param templateId  模板 ID
     * @param variables   模板变量（可为 {@code null} 或空 Map）
     * @return 发送结果
     */
    @Override
    public SmsResult send(String phoneNumber, String templateId, Map<String, String> variables) {
        requireNotBlank(phoneNumber, true);
        requireNotBlank(templateId, false);
        if (!SmsChannelRegistry.isStarted()) {
            throw SmsErrors.notStarted();
        }
        try {
            LinkedHashMap<String, String> vars = variables == null
                    ? null : new LinkedHashMap<String, String>(variables);
            return resultOf(blend.sendMessage(phoneNumber, templateId, vars));
        } catch (RuntimeException e) {
            throw translate(e);
        }
    }

    /**
     * @return 本实例绑定的通道标识
     */
    @Override
    public String channelName() {
        return channelName;
    }

    /**
     * 校验手机号或模板 ID 非空白，按失败字段抛对应异常。
     *
     * @param value 待校验文本
     * @param phone 是否手机号字段
     */
    private void requireNotBlank(String value, boolean phone) {
        if (value == null || value.trim().isEmpty()) {
            throw phone ? SmsErrors.blankPhoneNumber() : SmsErrors.blankTemplateId();
        }
    }

    /**
     * 把 sms4j 响应翻译为发送结果：响应为空或厂商判失败时抛厂商错误，否则取流水号与厂商描述。
     *
     * @param response sms4j 响应
     * @return 发送结果
     */
    private SmsResult resultOf(SmsResponse response) {
        Object data = response == null ? null : response.getData();
        if (response == null || !response.isSuccess()) {
            throw SmsErrors.supplierError(channelName, fieldOf(data, "Code"), messageOf(data), null);
        }
        return new SmsResult(channelName, requestIdOf(data), messageOf(data));
    }

    /**
     * 翻译底层异常：已是模块异常则原样上抛，其余按网络异常包装并保留 cause。
     *
     * @param e 底层异常
     * @return 待抛出的模块异常
     */
    private RuntimeException translate(RuntimeException e) {
        if (e instanceof SmsException) {
            return e;
        }
        return SmsErrors.networkError(channelName, e);
    }

    /**
     * 在厂商数据（Map 形态）中取指定字段，非 Map 或字段缺失返回 {@code null}。
     *
     * @param data 厂商数据
     * @param key  字段名
     * @return 字段文本，缺失时为 {@code null}
     */
    private static String fieldOf(Object data, String key) {
        if (!(data instanceof Map)) {
            return null;
        }
        Object value = ((Map<?, ?>) data).get(key);
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 取厂商描述：优先 Map 中的 {@code Message}，否则按文本形式返回原始数据。
     *
     * @param data 厂商数据
     * @return 厂商描述，可为 {@code null}
     */
    private static String messageOf(Object data) {
        String message = fieldOf(data, "Message");
        if (message != null) {
            return message;
        }
        return data == null ? null : String.valueOf(data);
    }

    /**
     * 取厂商流水号：在 Map 形态的厂商数据中按 {@link #REQUEST_ID_KEYS} 顺序取首个非空白值。
     *
     * @param data 厂商数据
     * @return 厂商流水号，缺失时为 {@code null}
     */
    private static String requestIdOf(Object data) {
        for (String key : REQUEST_ID_KEYS) {
            String value = fieldOf(data, key);
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return null;
    }
}
