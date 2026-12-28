/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.http;

import cn.hg.aifei.http.internal.HttpCodec;
import cn.hg.aifei.http.internal.HttpRetry;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 一次逻辑请求的<b>可变构建器</b>：方法、URL、query 参数、请求头、请求体、显式资源名、逐请求超时与重试。
 *
 * <p>可变是为让拦截器能在 {@code before} 阶段补鉴权头（见 {@link HttpInterceptor}）；代价是<b>非线程安全</b>，
 * 不应跨线程共享。一次 {@link HttpClient#exec(HttpRequest)} 返回后对象可安全复用。</p>
 *
 * <p>请求头只有<b>覆盖</b>语义（{@link #header(String, String...)}），没有追加方法：同名头只保留本次写入的一组取值。
 * 头表大小写不敏感，键序为大小写不敏感的字母序，同名头只存一个键且键的大小写取首次写入的写法。</p>
 *
 * <p>URL 不在此解析：{@link #url()} 只做字符串拼接，资源名推导与建连均在模块内部完成。</p>
 */
public final class HttpRequest {

    /**
     * query 参数起始符。
     */
    private static final String QUERY_PREFIX = "?";

    /**
     * query 参数与路径 / 其它参数的连接符。
     */
    private static final String QUERY_SEPARATOR = "&";

    /**
     * query 参数键值分隔符。
     */
    private static final char QUERY_ASSIGN = '=';

    /**
     * Content-Type 头名。
     */
    private static final String CONTENT_TYPE = "Content-Type";

    private final String method;

    private final String rawUrl;

    /**
     * 已编码的 query 片段，形如 {@code name=value}，按追加顺序保序。
     */
    private final List<String> queryPairs = new ArrayList<>();

    /**
     * 请求头：键为头名（大小写不敏感，键的大小写取首次写入的写法），值为该头的全部取值。
     */
    private final Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    private String textBody;

    private byte[] binaryBody;

    private String explicitResource;

    private int connectMillis;

    private int readMillis;

    private int retryTimes;

    private HttpRequest(String method, String url) {
        this.method = method;
        this.rawUrl = url;
    }

    /**
     * 构造请求。
     *
     * @param method 请求方法，归一为大写
     * @param url    请求 URL，去除首尾空白后原样保存（不校验合法性——URL 解析在 internal）
     * @return 请求构建器
     * @throws IllegalArgumentException {@code method} 或 {@code url} 为空白
     */
    public static HttpRequest of(String method, String url) {
        requireText(method, "method");
        requireText(url, "url");
        return new HttpRequest(method.toUpperCase(Locale.ROOT), url.trim());
    }

    /**
     * 构造 GET 请求。
     *
     * @param url 请求 URL
     * @return 请求构建器
     * @throws IllegalArgumentException {@code url} 为空白
     */
    public static HttpRequest get(String url) {
        return of("GET", url);
    }

    /**
     * 构造 POST 请求。
     *
     * @param url 请求 URL
     * @return 请求构建器
     * @throws IllegalArgumentException {@code url} 为空白
     */
    public static HttpRequest post(String url) {
        return of("POST", url);
    }

    /**
     * 构造 PUT 请求。
     *
     * @param url 请求 URL
     * @return 请求构建器
     * @throws IllegalArgumentException {@code url} 为空白
     */
    public static HttpRequest put(String url) {
        return of("PUT", url);
    }

    /**
     * 构造 DELETE 请求。
     *
     * @param url 请求 URL
     * @return 请求构建器
     * @throws IllegalArgumentException {@code url} 为空白
     */
    public static HttpRequest delete(String url) {
        return of("DELETE", url);
    }

    /**
     * 构造 HEAD 请求。
     *
     * @param url 请求 URL
     * @return 请求构建器
     * @throws IllegalArgumentException {@code url} 为空白
     */
    public static HttpRequest head(String url) {
        return of("HEAD", url);
    }

    /**
     * 追加一个 query 参数，不覆盖同名参数；名称与取值均按 UTF-8 编码。
     *
     * @param name  参数名
     * @param value 参数值，{@code null} 视为空串
     * @return 本构建器
     * @throws IllegalArgumentException {@code name} 为空白
     */
    public HttpRequest query(String name, Object value) {
        requireText(name, "query name");
        String encodedValue = value == null ? "" : String.valueOf(value);
        this.queryPairs.add(encode(name) + QUERY_ASSIGN + encode(encodedValue));
        return this;
    }

    /**
     * 覆盖同名请求头（头名大小写不敏感）：先移除该头的全部既有取值，再按给定值写入（多值保序）。
     *
     * <p>不传值或传 {@code null} 数组等价于移除该头；空串 {@code ""} 表示写入空值，不是移除。
     * 同名头只保留本次写入的一组取值，重复调用是覆盖而非累加。</p>
     *
     * @param name   头名
     * @param values 头值；无值或 {@code null} 数组表示移除该头
     * @return 本构建器
     * @throws IllegalArgumentException {@code name} 为空白，或取值数组中任一元素为 {@code null}
     */
    public HttpRequest header(String name, String... values) {
        requireText(name, "header name");
        if (values == null || values.length == 0) {
            this.headers.remove(name);
            return this;
        }
        List<String> copied = new ArrayList<>(values.length);
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null) {
                throw new IllegalArgumentException("header value 不能为 null: " + name);
            }
            copied.add(values[i]);
        }
        this.headers.put(name, copied);
        return this;
    }

    /**
     * 设置 {@code Content-Type}，同时决定文本请求体编码与响应体解码所用的 charset。
     *
     * @param contentType 媒体类型
     * @return 本构建器
     * @throws IllegalArgumentException {@code contentType} 为空白
     */
    public HttpRequest contentType(String contentType) {
        requireText(contentType, "contentType");
        return header(CONTENT_TYPE, contentType.trim());
    }

    /**
     * 设置文本请求体；编码推迟到读取 {@link #body()} 时按当时的 {@code Content-Type} charset 执行。
     *
     * <p>直接传 {@code null} 字面量会与 {@link #body(byte[])} 二义而无法编译，需写 {@code (String) null}。</p>
     *
     * @param text 文本体；{@code null} 表示清除请求体
     * @return 本构建器
     */
    public HttpRequest body(String text) {
        this.textBody = text;
        this.binaryBody = null;
        return this;
    }

    /**
     * 设置二进制请求体，入参做防御性拷贝。
     *
     * <p>直接传 {@code null} 字面量会与 {@link #body(String)} 二义而无法编译，需写 {@code (byte[]) null}。</p>
     *
     * @param bytes 字节体；{@code null} 表示清除请求体
     * @return 本构建器
     */
    public HttpRequest body(byte[] bytes) {
        this.binaryBody = bytes == null ? null : bytes.clone();
        this.textBody = null;
        return this;
    }

    /**
     * 设置显式资源名，完全替代默认推导。
     *
     * @param resource 资源名
     * @return 本构建器
     * @throws IllegalArgumentException {@code resource} 为空白
     */
    public HttpRequest resource(String resource) {
        requireText(resource, "resource");
        this.explicitResource = resource.trim();
        return this;
    }

    /**
     * 逐请求覆盖建连超时。
     *
     * @param millis 毫秒数
     * @return 本构建器
     * @throws IllegalArgumentException {@code millis} 小于 1
     */
    public HttpRequest connectTimeout(int millis) {
        requirePositive(millis, "connect timeout");
        this.connectMillis = millis;
        return this;
    }

    /**
     * 逐请求覆盖读超时。
     *
     * @param millis 毫秒数
     * @return 本构建器
     * @throws IllegalArgumentException {@code millis} 小于 1
     */
    public HttpRequest readTimeout(int millis) {
        requirePositive(millis, "read timeout");
        this.readMillis = millis;
        return this;
    }

    /**
     * 开启重试；重试间隔固定取配置 {@code http.retry-interval}，无逐请求间隔。
     *
     * <p>仅幂等方法（{@code GET} / {@code HEAD}）可调用，其它方法当场拒绝，不静默忽略。</p>
     *
     * @param times 重试次数
     * @return 本构建器
     * @throws IllegalArgumentException {@code times} 为负数，或方法非幂等
     */
    public HttpRequest retry(int times) {
        if (times < 0) {
            throw new IllegalArgumentException("retry times 不能为负数: " + times);
        }
        HttpRetry.requireIdempotent(this.method);
        this.retryTimes = times;
        return this;
    }

    /**
     * 请求方法，大写。
     *
     * @return 方法名
     */
    public String method() {
        return method;
    }

    /**
     * 完整请求 URL（原始 URL 与已编码 query 拼接结果）。
     *
     * @return 完整 URL
     */
    public String url() {
        if (queryPairs.isEmpty()) {
            return rawUrl;
        }
        StringBuilder builder = new StringBuilder(rawUrl);
        builder.append(rawUrl.indexOf('?') >= 0 ? QUERY_SEPARATOR : QUERY_PREFIX);
        for (int i = 0; i < queryPairs.size(); i++) {
            if (i > 0) {
                builder.append(QUERY_SEPARATOR);
            }
            builder.append(queryPairs.get(i));
        }
        return builder.toString();
    }

    /**
     * 显式资源名。
     *
     * @return 显式资源名；未设置时返回 {@code null}
     */
    public String explicitResource() {
        return explicitResource;
    }

    /**
     * 请求头不可变视图：头名大小写不敏感、键序为大小写不敏感字母序，同名头只占一个键。
     *
     * @return 头名到不可变取值列表的不可变映射
     */
    public Map<String, List<String>> headers() {
        Map<String, List<String>> snapshot = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            snapshot.put(entry.getKey(), Collections.unmodifiableList(new ArrayList<>(entry.getValue())));
        }
        return Collections.unmodifiableMap(snapshot);
    }

    /**
     * 请求体字节。
     *
     * @return 无请求体时返回 {@code null}；文本体按当前 {@code Content-Type} 的 charset 编码后返回
     */
    public byte[] body() {
        if (binaryBody != null) {
            return binaryBody.clone();
        }
        if (textBody == null) {
            return null;
        }
        return HttpCodec.encode(textBody, firstHeader(CONTENT_TYPE));
    }

    /**
     * 逐请求建连超时。
     *
     * @return 毫秒数；未设置时返回 0（继承全局默认）
     */
    public int connectTimeout() {
        return connectMillis;
    }

    /**
     * 逐请求读超时。
     *
     * @return 毫秒数；未设置时返回 0（继承全局默认）
     */
    public int readTimeout() {
        return readMillis;
    }

    /**
     * 逐请求重试次数。
     *
     * @return 重试次数；未设置时返回 0（表示不重试）
     */
    public int retryTimes() {
        return retryTimes;
    }

    /**
     * 大小写不敏感地取首个同名头的取值。
     *
     * @param name 头名
     * @return 首个取值；不存在时返回 {@code null}
     */
    private String firstHeader(String name) {
        List<String> values = this.headers.get(name);
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    /**
     * 按 UTF-8 编码 query 片段。
     *
     * @param text 原文
     * @return 编码结果
     */
    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, HttpCodec.DEFAULT_CHARSET);
        } catch (UnsupportedEncodingException e) {
            throw new HttpException("请求参数编码失败: " + text, e);
        }
    }

    /**
     * 校验文本参数非空白。
     *
     * @param text  取值
     * @param field 字段名（用于失败消息）
     * @throws IllegalArgumentException {@code text} 为 {@code null} 或空白
     */
    private static void requireText(String text, String field) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }

    /**
     * 校验正整数参数。
     *
     * @param value 取值
     * @param field 字段名（用于失败消息）
     * @throws IllegalArgumentException {@code value} 小于 1
     */
    private static void requirePositive(int value, String field) {
        if (value <= 0) {
            throw new IllegalArgumentException(field + " 必须 >= 1，实际为 " + value);
        }
    }
}
