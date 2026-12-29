/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.aifei;

import cn.aifei.core.Handler;
import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.hg.aifei.sms.internal.SmsChannelConfig;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import cn.hg.aifei.sms.internal.sms4j.SmsReceiptVerifier;
import cn.hg.aifei.sms.internal.sms4j.SmsSuppliers;
import cn.hg.aifei.sms.spi.SmsIo;
import cn.hg.aifei.sms.spi.SmsReceipt;
import cn.hg.aifei.sms.spi.SmsReceiptListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 回执接收 Handler：按 URL 路由通道 → 验签 → 解析 → 监听器交付 → 响应闭环。
 *
 * <p>回执路径固定为 {@code /sms/callback/{channel}}；匹配到该路径即经 {@link SmsIo} 自行读写响应并结束交换，
 * 不再调用 {@code next}，非回执路径交 {@code next}。注册顺序敏感：须注册在渲染首页的 Handler 之前。
 * 本类不落库、不做幂等去重；响应契约：验签通过 200 SUCCESS，验签失败 403 FAIL，未知通道 404 FAIL，
 * 解析或监听器异常 500 FAIL。</p>
 *
 * @param <I> 内核 Input 实现
 * @param <O> 内核 Output 实现
 */
public final class SmsHandler<I extends Input, O extends Output> extends Handler<I, O> {

    /** 回执路径固定前缀。 */
    private static final String PREFIX = "/sms/callback";

    private static final String SUCCESS_JSON = "{\"Status\":\"SUCCESS\"}";
    private static final String FAIL_JSON = "{\"Status\":\"FAIL\"}";

    /** 回执验签密钥配置项（复用发送凭据中的 AccessKeySecret）。 */
    private static final String SECRET_OPTION = "secret-key";

    private final SmsIo<I> io;
    private final List<SmsReceiptListener> listeners;
    private final SmsReceiptVerifier verifier = new SmsReceiptVerifier();

    /**
     * @param io        传输桥接
     * @param listeners 回执监听器列表（可为空列表，等价于只应答不交付）
     */
    public SmsHandler(SmsIo<I> io, List<SmsReceiptListener> listeners) {
        this.io = Objects.requireNonNull(io, "io can not be null");
        Objects.requireNonNull(listeners, "listeners can not be null");
        this.listeners = new ArrayList<SmsReceiptListener>(listeners);
    }

    /**
     * 处理一次请求：非回执路径交 {@code next}，回执路径完成验签、解析、交付与响应。
     *
     * @param path 请求路径
     * @param in   内核 Input
     * @param out  内核 Output
     * @throws Exception 交出 {@code next} 时由 {@code next} 抛出
     */
    @Override
    public void handle(String path, I in, O out) throws Exception {
        if (path == null || !path.startsWith(PREFIX + "/")) {
            if (next != null) {
                next.handle(path, in, out);
            }
            return;
        }
        String channel = channelOf(path);
        SmsChannelConfig config = SmsChannelRegistry.config(channel);
        if (config == null) {
            io.reply(in, 404, FAIL_JSON);
            return;
        }
        Map<String, String> params;
        try {
            params = io.params(in);
        } catch (RuntimeException e) {
            io.reply(in, 500, FAIL_JSON);
            return;
        }
        if (!verifier.verify(params, config.getOption(SECRET_OPTION))) {
            io.reply(in, 403, FAIL_JSON);
            return;
        }
        SmsReceipt receipt;
        try {
            receipt = SmsSuppliers.toReceipt(channel, params);
        } catch (RuntimeException e) {
            io.reply(in, 500, FAIL_JSON);
            return;
        }
        boolean listenerFailed = false;
        for (SmsReceiptListener listener : listeners) {
            try {
                listener.onReceipt(receipt);
            } catch (RuntimeException e) {
                // 单个监听器失败不阻断其余监听器，最终以 500 FAIL 让厂商重投，失败细节由监听器自行处理。
                listenerFailed = true;
            }
        }
        io.reply(in, listenerFailed ? 500 : 200, listenerFailed ? FAIL_JSON : SUCCESS_JSON);
    }

    /**
     * 从回执路径取通道标识（{@code /sms/callback/} 之后的第一段）。
     *
     * @param path 以固定前缀开头的请求路径
     * @return 通道标识，路径未给出通道段时返回 {@code null}
     */
    private static String channelOf(String path) {
        String rest = path.substring(PREFIX.length() + 1);
        int end = rest.indexOf('/');
        String channel = end < 0 ? rest : rest.substring(0, end);
        return channel.isEmpty() ? null : channel;
    }
}
