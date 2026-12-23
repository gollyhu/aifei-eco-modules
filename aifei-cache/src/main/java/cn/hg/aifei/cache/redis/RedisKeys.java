/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.redis;

import java.nio.charset.StandardCharsets;

/**
 * redis 包内的 key 文本工具：glob 转义与 UTF-8 字节转换。
 *
 * <p>包内可见，不构成公共 API；缓存与计数实现共用这一份，不得在实现类内各自声明。</p>
 */
final class RedisKeys {

    /**
     * 禁止创建工具类实例。
     */
    private RedisKeys() {
    }

    /**
     * 转义 Redis glob 匹配模式中的特殊字符：{@code *}、{@code ?}、{@code [}、{@code ]}、
     * {@code \} 逐字符前置 {@code \}；冒号不是 glob 特殊字符，不转义。
     */
    static String escapeGlob(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character == '*' || character == '?'
                    || character == '[' || character == ']' || character == '\\') {
                escaped.append('\\');
            }
            escaped.append(character);
        }
        return escaped.toString();
    }

    /**
     * 按 UTF-8 编码为字节，语义等价 {@code String#getBytes(StandardCharsets.UTF_8)}。
     */
    static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
