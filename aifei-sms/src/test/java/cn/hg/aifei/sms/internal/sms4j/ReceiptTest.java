/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.aifei.util.Prop;
import cn.hg.aifei.sms.SmsKit;
import cn.hg.aifei.sms.aifei.SmsHandler;
import cn.hg.aifei.sms.aifei.SmsPlugin;
import cn.hg.aifei.sms.internal.SmsChannelConfig;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import cn.hg.aifei.sms.spi.SmsIo;
import cn.hg.aifei.sms.spi.SmsReceipt;
import cn.hg.aifei.sms.spi.SmsReceiptListener;
import cn.hg.aifei.sms.support.MockSmsBlend;
import cn.hg.aifei.sms.support.RecordingReceiptListener;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.dromara.sms4j.api.entity.SmsResponse;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 回执测试：真实 SmsHandler 的验签分流、回执解析、监听器交付与响应契约，全程零外网。
 */
public class ReceiptTest {

    private static final String SECRET = "receipt-secret";

    private SmsPlugin plugin;
    private MemorySmsIo io;
    private RecordingReceiptListener listener;
    private SmsHandler<Input, Output> handler;

    /**
     * 装配阿里云通道（验签密钥复用 secret-key）并构造真实回执 Handler。
     */
    @Before
    public void setUp() {
        SmsResponse response = new SmsResponse();
        response.setSuccess(true);
        SmsBlendFactory.setBlendFactory(config -> new MockSmsBlend(config.getConfigId(), config.getSupplier(), response));
        Prop prop = new Prop();
        prop.getProperties().setProperty("sms.aliyun.type", "alibaba");
        prop.getProperties().setProperty("sms.aliyun.access-key", "ak");
        prop.getProperties().setProperty("sms.aliyun.secret-key", SECRET);
        prop.getProperties().setProperty("sms.aliyun.signature", "sig");
        plugin = new SmsPlugin(prop);
        plugin.start();
        io = new MemorySmsIo();
        listener = new RecordingReceiptListener();
        List<SmsReceiptListener> listeners = new ArrayList<SmsReceiptListener>();
        listeners.add(listener);
        handler = new SmsHandler<Input, Output>(io, listeners);
    }

    /**
     * 停止装配、清空注册表并恢复默认真实发送工厂。
     */
    @After
    public void tearDown() {
        if (plugin != null) {
            plugin.stop();
        }
        SmsChannelRegistry.clear();
        SmsBlendFactory.setBlendFactory(null);
    }

    /** 验签通过：回执解析出通道、状态、流水号、手机号与时间并交付监听器，应答 200 SUCCESS。 */
    @Test
    public void verifiedReceiptIsParsedAndDelivered() throws Exception {
        io.params = signedParams();
        io.body = "ResultCode=OK&MessageId=900619";
        handler.handle("/sms/callback/aliyun", null, null);

        assertEquals(200, io.status);
        assertEquals("{\"Status\":\"SUCCESS\"}", io.json);
        assertEquals(1, listener.receipts().size());
        SmsReceipt receipt = listener.receipts().get(0);
        assertEquals("aliyun", receipt.channelName());
        assertEquals("OK", receipt.status());
        assertEquals("900619", receipt.requestId());
        assertEquals("13800138000", receipt.phoneNumber());
        assertTrue(receipt.reportTime() > 0L);
    }

    /** 验签失败：应答 403 FAIL 且不交付监听器。 */
    @Test
    public void badSignatureIsRejectedWithoutDelivery() throws Exception {
        Map<String, String> params = signedParams();
        params.put("signature", "invalid-signature");
        io.params = params;
        io.body = "raw";
        handler.handle("/sms/callback/aliyun", null, null);

        assertEquals(403, io.status);
        assertEquals("{\"Status\":\"FAIL\"}", io.json);
        assertTrue(listener.receipts().isEmpty());
    }

    /** 通道配置缺验签密钥时，验签按失败处理，不交付监听器。 */
    @Test
    public void missingSecretIsRejected() throws Exception {
        Map<String, String> options = new LinkedHashMap<String, String>();
        options.put("access-key", "ak");
        options.put("signature", "sig");
        SmsChannelConfig config = new SmsChannelConfig("aliyun", "alibaba", options);
        SmsChannelRegistry.install(Collections.singletonMap("aliyun", SmsKit.use("aliyun")),
                Collections.singletonList(config), "aliyun");
        io.params = signedParams();
        io.body = "raw";
        handler.handle("/sms/callback/aliyun", null, null);

        assertEquals(403, io.status);
        assertTrue(listener.receipts().isEmpty());
    }

    /** 未知通道应答 404 FAIL 且不交付监听器。 */
    @Test
    public void unknownChannelReturns404() throws Exception {
        io.params = signedParams();
        io.body = "raw";
        handler.handle("/sms/callback/unknown", null, null);

        assertEquals(404, io.status);
        assertEquals("{\"Status\":\"FAIL\"}", io.json);
        assertTrue(listener.receipts().isEmpty());
    }

    /** 监听器抛异常时应答 500 FAIL 且不记录回执。 */
    @Test
    public void listenerFailureReturns500() throws Exception {
        io.params = signedParams();
        io.body = "raw";
        listener.setThrowOnReceipt(true);
        handler.handle("/sms/callback/aliyun", null, null);

        assertEquals(500, io.status);
        assertEquals("{\"Status\":\"FAIL\"}", io.json);
        assertTrue(listener.receipts().isEmpty());
    }

    /** 非回执路径不处理，也不写回执响应。 */
    @Test
    public void nonCallbackPathIsIgnored() throws Exception {
        handler.handle("/other/path", null, null);
        assertEquals("未命中回执路径不应写回执响应", 0, io.status);
    }

    /**
     * 构造按阿里云规范签名的回执参数。
     *
     * @return 带正确签名的回调参数
     * @throws Exception 本机不支持 HmacSHA1
     */
    private static Map<String, String> signedParams() throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("ResultCode", "OK");
        params.put("MessageId", "900619");
        params.put("PhoneNumber", "13800138000");
        params.put("ReportTime", "2026-01-01 10:00:00");
        params.put("signature", sign(params, SECRET));
        return params;
    }

    /**
     * 按阿里云规范计算签名：剔除 signature 后按键排序拼 key+value，HMAC-SHA1 后 Base64。
     *
     * @param params 回调参数
     * @param secret 验签密钥
     * @return Base64 签名文本
     * @throws Exception 本机不支持 HmacSHA1
     */
    private static String sign(Map<String, String> params, String secret) throws Exception {
        List<String> keys = new ArrayList<String>(params.keySet());
        keys.remove("signature");
        Collections.sort(keys);
        StringBuilder canonical = new StringBuilder();
        for (String key : keys) {
            canonical.append(key).append(params.get(key));
        }
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder().encodeToString(
                mac.doFinal(canonical.toString().getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * 内存传输桥接：不接触任何网络，直接记录响应状态码与响应体。
     */
    private static final class MemorySmsIo implements SmsIo<Input> {

        private Map<String, String> params;
        private String body;
        private int status;
        private String json;

        /**
         * @return 用例预设的回调参数
         */
        @Override
        public Map<String, String> params(Input in) {
            return params;
        }

        /**
         * @return 用例预设的原始报文
         */
        @Override
        public String body(Input in) {
            return body;
        }

        /**
         * 记录响应状态码与响应体。
         *
         * @param in     请求对象
         * @param status HTTP 状态码
         * @param json   响应体
         */
        @Override
        public void reply(Input in, int status, String json) {
            this.status = status;
            this.json = json;
        }
    }
}
