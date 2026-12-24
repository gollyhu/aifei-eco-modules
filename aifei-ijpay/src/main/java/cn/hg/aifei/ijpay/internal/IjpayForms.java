/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.hg.aifei.ijpay.spi.IjpayNotify;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 回调报文参数解析、Map 防御性拷贝与请求头大小写不敏感取值的唯一入口。
 *
 * <p>表单报文（{@code application/x-www-form-urlencoded}）按 UTF-8 解码为参数表；以 {@code <} 开头的
 * XML 报文按扁平元素名 / 文本解析为参数表；其余形态按表单解析。</p>
 */
public final class IjpayForms {

    /**
     * 解码字符集。
     */
    private static final String ENCODING = "UTF-8";

    /**
     * 键值对分隔符。
     */
    private static final char PAIR_SEPARATOR = '&';

    /**
     * 键值分隔符。
     */
    private static final char VALUE_SEPARATOR = '=';

    /**
     * 扁平 XML 元素抽取式：{@code <tag>text</tag>}。
     */
    private static final Pattern XML_ELEMENT = Pattern.compile("<([A-Za-z_][\\w.-]*)(?:\\s[^>]*)?>([^<]*)</\\1>");

    private IjpayForms() {
    }

    /**
     * 解析回调报文为参数表。
     *
     * @param body 报文文本，可为 {@code null} / 空白
     * @return 新的可变 Map（保持出现顺序），永不为 {@code null}
     * @throws IllegalArgumentException 表单报文含非法转义
     */
    public static Map<String, String> parse(String body) {
        Map<String, String> params = new LinkedHashMap<String, String>();
        if (body == null || body.trim().isEmpty()) {
            return params;
        }
        String text = body.trim();
        if (text.startsWith("<")) {
            parseXml(params, text);
            return params;
        }
        int start = 0;
        while (start <= text.length()) {
            int end = text.indexOf(PAIR_SEPARATOR, start);
            String pair = end < 0 ? text.substring(start) : text.substring(start, end);
            putPair(params, pair);
            if (end < 0) {
                break;
            }
            start = end + 1;
        }
        return params;
    }

    /**
     * 防御性拷贝：上游 {@code getSignCheckContentV1} 会原地 {@code remove("sign")} /
     * {@code remove("sign_type")}，故每次验签前都必须用新的可变副本。
     *
     * @param params 原始参数，可为 {@code null}
     * @return 新的可变 Map；{@code null} 键跳过、空值保留
     */
    public static Map<String, String> copy(Map<String, String> params) {
        Map<String, String> copy = new LinkedHashMap<String, String>();
        if (params == null) {
            return copy;
        }
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (entry.getKey() != null) {
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        return copy;
    }

    /**
     * 大小写不敏感地取请求头值。
     *
     * @param headers 请求头表，可为 {@code null}
     * @param name    请求头名，可为 {@code null}
     * @return 请求头值；缺失或值为 {@code null} 时为空串
     */
    public static String header(Map<String, String> headers, String name) {
        if (headers == null || name == null) {
            return "";
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue() == null ? "" : entry.getValue();
            }
        }
        return "";
    }

    /**
     * 解析扁平 XML 元素为参数表。
     *
     * @param params 目标参数表
     * @param text   XML 文本
     */
    private static void parseXml(Map<String, String> params, String text) {
        Matcher matcher = XML_ELEMENT.matcher(text);
        while (matcher.find()) {
            params.put(matcher.group(1), matcher.group(2).trim());
        }
    }

    /**
     * 解析并写入单个键值对。
     *
     * @param params 目标 Map
     * @param pair   形如 {@code key=value} 的片段
     */
    private static void putPair(Map<String, String> params, String pair) {
        if (pair.isEmpty()) {
            return;
        }
        int separator = pair.indexOf(VALUE_SEPARATOR);
        String key = separator < 0 ? pair : pair.substring(0, separator);
        String value = separator < 0 ? "" : pair.substring(separator + 1);
        if (key.isEmpty()) {
            return;
        }
        params.put(decode(key), decode(value));
    }

    /**
     * 按 UTF-8 解码。
     *
     * @param value 编码后的文本
     * @return 解码结果
     */
    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, ENCODING);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("不支持 " + ENCODING + " 编码", e);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("回调报文不是合法的 urlencoded 格式", e);
        }
    }
}

/**
 * 统一回调事件字段读取的唯一定义点：从标准键 {@code out_trade_no} / {@code out_request_no} /
 * {@code trade_status} / {@code total_amount} 构造 {@link IjpayNotify}，并按通道类型判定事件类型。
 *
 * <p>字段缺失一律归一为空串；事件类型判定：{@code stripe} 看事件 {@code type} 是否以 {@code refund.}
 * 开头，{@code paypal} 看 {@code event_type} 是否包含 {@code REFUND}，其余渠道看 {@code refund_fee}
 * 键是否存在或 {@code out_request_no} 是否非空。</p>
 */
final class IjpayNotifies {

    /**
     * 参数键：商户订单号。
     */
    private static final String PARAM_OUT_TRADE_NO = "out_trade_no";

    /**
     * 参数键：退款请求号。
     */
    private static final String PARAM_OUT_REQUEST_NO = "out_request_no";

    /**
     * 参数键：交易状态。
     */
    private static final String PARAM_TRADE_STATUS = "trade_status";

    /**
     * 参数键：订单金额。
     */
    private static final String PARAM_TOTAL_AMOUNT = "total_amount";

    /**
     * 参数键：退款金额。
     */
    private static final String PARAM_REFUND_FEE = "refund_fee";

    private IjpayNotifies() {
    }

    /**
     * 构造统一回调事件。
     *
     * @param channelName 通道名
     * @param type        通道类型
     * @param body        验签所用原始报文
     * @param params      验签通过的参数表（标准键已就位），可为 {@code null}
     * @return 统一回调事件
     */
    static IjpayNotify of(String channelName, String type, String body, Map<String, String> params) {
        Map<String, String> source = params == null ? Collections.<String, String>emptyMap() : params;
        return new IjpayNotify(channelName, typeOf(type, source), value(source, PARAM_OUT_TRADE_NO),
                value(source, PARAM_OUT_REQUEST_NO), value(source, PARAM_TRADE_STATUS),
                value(source, PARAM_TOTAL_AMOUNT), body, source);
    }

    /**
     * 按通道类型判定事件类型。
     *
     * @param type   通道类型
     * @param params 参数表
     * @return 事件类型
     */
    private static IjpayNotify.Type typeOf(String type, Map<String, String> params) {
        if (IjpayTypes.STRIPE.equals(type)) {
            String event = params.get("type");
            return event != null && event.startsWith("refund.") ? IjpayNotify.Type.REFUND : IjpayNotify.Type.TRADE;
        }
        if (IjpayTypes.PAYPAL.equals(type)) {
            String event = params.get("event_type");
            return event != null && event.toUpperCase(Locale.ROOT).contains("REFUND")
                    ? IjpayNotify.Type.REFUND : IjpayNotify.Type.TRADE;
        }
        if (params.containsKey(PARAM_REFUND_FEE) || !IjpayConfig.isBlank(params.get(PARAM_OUT_REQUEST_NO))) {
            return IjpayNotify.Type.REFUND;
        }
        return IjpayNotify.Type.TRADE;
    }

    /**
     * 取标准键值，缺失为空串。
     *
     * @param params 参数表
     * @param key    键名
     * @return 值或空串
     */
    private static String value(Map<String, String> params, String key) {
        String text = params.get(key);
        return text == null ? "" : text;
    }
}
