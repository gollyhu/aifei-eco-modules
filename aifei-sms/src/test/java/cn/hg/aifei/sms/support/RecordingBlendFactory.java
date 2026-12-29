/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.support;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.dromara.sms4j.aliyun.config.AlibabaConfig;
import org.dromara.sms4j.api.SmsBlend;
import org.dromara.sms4j.api.entity.SmsResponse;
import org.dromara.sms4j.api.universal.SupplierConfig;

/**
 * 测试辅助：按装配请求逐次构建 {@link MockSmsBlend} 并记录，响应描述里带出该次装配的凭据标识。
 *
 * <p>凭据标识取阿里云配置的 {@code accessKeyId}，故断言响应可判定「本次发送由哪一次装配的发送器完成」；
 * 每次 {@link #apply} 都新建实例，便于按凭据查回对应实例并核对调用次数。</p>
 */
public final class RecordingBlendFactory implements Function<SupplierConfig, SmsBlend> {

    private final List<MockSmsBlend> blends = new ArrayList<MockSmsBlend>();
    private final List<String> credentials = new ArrayList<String>();

    /**
     * 为一次装配构建发送器：响应描述携带该次装配的凭据标识。
     *
     * @param config sms4j 配置对象
     * @return 新的 mock 发送器
     */
    @Override
    public SmsBlend apply(SupplierConfig config) {
        String credential = credentialOf(config);
        SmsResponse response = new SmsResponse();
        response.setSuccess(true);
        response.setData("OK:" + credential);
        MockSmsBlend blend = new MockSmsBlend(config.getConfigId(), config.getSupplier(), response);
        blends.add(blend);
        credentials.add(credential);
        return blend;
    }

    /**
     * @return 已构建的发送器数量（每次装配每个通道各一次）
     */
    public int created() {
        return blends.size();
    }

    /**
     * @param credential 装配时的凭据标识
     * @return 该次装配构建的发送器
     */
    public MockSmsBlend blendFor(String credential) {
        int index = credentials.indexOf(credential);
        if (index < 0) {
            throw new IllegalStateException("no blend built for credential: " + credential);
        }
        return blends.get(index);
    }

    /**
     * 取配置对象中的凭据标识（阿里云取 AccessKeyId，其它配置取 configId）。
     *
     * @param config sms4j 配置对象
     * @return 凭据标识
     */
    private static String credentialOf(SupplierConfig config) {
        if (config instanceof AlibabaConfig) {
            return ((AlibabaConfig) config).getAccessKeyId();
        }
        return config.getConfigId();
    }
}
