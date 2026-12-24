/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import com.ijpay.fuiyou.enums.FuiYouApiEnum;
import java.util.Map;

/**
 * 富友通道客户端：透传 {@code FuiYouPayApi#execution(FuiYouApiEnum, Map)} 显式入口。
 *
 * <p>不使用 {@code FuiYouPayApi} 读取进程级配置的便捷方法；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；IJPay 原生异常原样外抛。</p>
 */
public interface FuiyouClient extends IjpayClient {

    /**
     * 执行富友接口调用。
     *
     * @param api    渠道接口枚举（取值见 {@code FuiYouApiType}）
     * @param params 原生请求参数
     * @return 渠道原生响应文本
     */
    String execution(FuiYouApiEnum api, Map<String, String> params);
}
