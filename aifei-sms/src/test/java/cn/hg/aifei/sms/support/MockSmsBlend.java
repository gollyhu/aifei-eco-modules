/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.support;

import java.util.LinkedHashMap;
import java.util.List;
import org.dromara.sms4j.api.SmsBlend;
import org.dromara.sms4j.api.callback.CallBack;
import org.dromara.sms4j.api.entity.SmsResponse;

/**
 * 测试用 {@link SmsBlend} mock：同步发送返回预设响应或抛出预设异常，全程零外网。
 */
public final class MockSmsBlend implements SmsBlend {

    private final String configId;
    private final String supplier;
    private final SmsResponse response;
    private final RuntimeException failure;
    private int sendCount;

    /**
     * @param configId 通道标识
     * @param supplier 厂商字面量
     * @param response 预设发送响应
     */
    public MockSmsBlend(String configId, String supplier, SmsResponse response) {
        this.configId = configId;
        this.supplier = supplier;
        this.response = response;
        this.failure = null;
    }

    /**
     * @param configId 通道标识
     * @param supplier 厂商字面量
     * @param failure  同步发送时抛出的预设异常
     */
    public MockSmsBlend(String configId, String supplier, RuntimeException failure) {
        this.configId = configId;
        this.supplier = supplier;
        this.response = null;
        this.failure = failure;
    }

    /**
     * @return 已调用发送次数（用于断言重装配后新实例接手、旧实例不再被使用）
     */
    public int sendCount() {
        return sendCount;
    }

    /**
     * @return 通道标识
     */
    @Override
    public String getConfigId() {
        return configId;
    }

    /**
     * @return 厂商字面量
     */
    @Override
    public String getSupplier() {
        return supplier;
    }

    /**
     * 内容直发（本模块不调用，返回同一预设结果以保持接口完整）。
     *
     * @param phone   手机号
     * @param content 内容
     * @return 预设响应
     */
    @Override
    public SmsResponse sendMessage(String phone, String content) {
        return result();
    }

    /**
     * 无模板变量的发送（本模块不调用，返回同一预设结果以保持接口完整）。
     *
     * @param phone     手机号
     * @param variables 模板变量
     * @return 预设响应
     */
    @Override
    public SmsResponse sendMessage(String phone, LinkedHashMap<String, String> variables) {
        return result();
    }

    /**
     * 模板化发送（本模块实际调用的入口）。
     *
     * @param phone      手机号
     * @param templateId 模板 ID
     * @param variables  模板变量
     * @return 预设响应
     */
    @Override
    public SmsResponse sendMessage(String phone, String templateId, LinkedHashMap<String, String> variables) {
        return result();
    }

    /**
     * 群发内容（本模块不调用）。
     *
     * @param phones  手机号列表
     * @param content 内容
     * @return 预设响应
     */
    @Override
    public SmsResponse massTexting(List<String> phones, String content) {
        return result();
    }

    /**
     * 群发模板（本模块不调用）。
     *
     * @param phones     手机号列表
     * @param templateId 模板 ID
     * @param variables  模板变量
     * @return 预设响应
     */
    @Override
    public SmsResponse massTexting(List<String> phones, String templateId, LinkedHashMap<String, String> variables) {
        return result();
    }

    /**
     * 异步内容直发（本模块不调用）。
     *
     * @param phone    手机号
     * @param content  内容
     * @param callback 回调
     */
    @Override
    public void sendMessageAsync(String phone, String content, CallBack callback) {
        result();
    }

    /**
     * 异步内容直发（本模块不调用）。
     *
     * @param phone   手机号
     * @param content 内容
     */
    @Override
    public void sendMessageAsync(String phone, String content) {
        result();
    }

    /**
     * 异步模板发送（本模块不调用）。
     *
     * @param phone      手机号
     * @param templateId 模板 ID
     * @param variables  模板变量
     * @param callback   回调
     */
    @Override
    public void sendMessageAsync(String phone, String templateId,
                                 LinkedHashMap<String, String> variables, CallBack callback) {
        result();
    }

    /**
     * 异步模板发送（本模块不调用）。
     *
     * @param phone      手机号
     * @param templateId 模板 ID
     * @param variables  模板变量
     */
    @Override
    public void sendMessageAsync(String phone, String templateId, LinkedHashMap<String, String> variables) {
        result();
    }

    /**
     * 延时内容直发（本模块不调用）。
     *
     * @param phone     手机号
     * @param content   内容
     * @param delayTime 延时秒数
     */
    @Override
    public void delayedMessage(String phone, String content, Long delayTime) {
        result();
    }

    /**
     * 延时模板发送（本模块不调用）。
     *
     * @param phone      手机号
     * @param templateId 模板 ID
     * @param variables  模板变量
     * @param delayTime  延时秒数
     */
    @Override
    public void delayedMessage(String phone, String templateId,
                               LinkedHashMap<String, String> variables, Long delayTime) {
        result();
    }

    /**
     * 延时群发内容（本模块不调用）。
     *
     * @param phones    手机号列表
     * @param content   内容
     * @param delayTime 延时秒数
     */
    @Override
    public void delayMassTexting(List<String> phones, String content, Long delayTime) {
        result();
    }

    /**
     * 延时群发模板（本模块不调用）。
     *
     * @param phones     手机号列表
     * @param templateId 模板 ID
     * @param variables  模板变量
     * @param delayTime  延时秒数
     */
    @Override
    public void delayMassTexting(List<String> phones, String templateId,
                                 LinkedHashMap<String, String> variables, Long delayTime) {
        result();
    }

    /**
     * 记录一次调用并按配置返回预设响应或抛出预设异常。
     *
     * @return 预设响应
     */
    private SmsResponse result() {
        sendCount++;
        if (failure != null) {
            throw failure;
        }
        return response;
    }
}
