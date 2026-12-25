/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.redis;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.resps.ScanResult;

/**
 * redis 包内的 key 文本与扫描工具：glob 转义、UTF-8 字节转换与 SCAN 分页遍历。
 *
 * <p>包内可见，不构成公共 API；缓存与计数实现共用这一份，不得在实现类内各自声明。</p>
 */
final class RedisKeys {

    /**
     * 每轮 SCAN 的工作量提示，不保证每页返回数量；缓存与计数的全部 SCAN 遍历共用此值。
     */
    private static final int SCAN_COUNT = 1_000;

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

    /**
     * 用 {@code SCAN MATCH} 逐页遍历匹配的物理 key，把每个非空页交给 {@code pageConsumer}；
     * 游标取尽才结束，不一次性取全部 key。
     *
     * @param client Redis 客户端
     * @param pattern 已转义的 glob 匹配模式（字节形态）
     * @param pageConsumer 每页 key 列表的消费逻辑
     */
    static void scan(RedisClient client, byte[] pattern, Consumer<List<byte[]>> pageConsumer) {
        byte[] cursor = ScanParams.SCAN_POINTER_START_BINARY;
        ScanParams scanParams = new ScanParams().match(pattern).count(SCAN_COUNT);
        ScanResult<byte[]> page;
        do {
            page = client.scan(cursor, scanParams);
            List<byte[]> keys = page.getResult();
            if (!keys.isEmpty()) {
                pageConsumer.accept(keys);
            }
            cursor = page.getCursorAsBytes();
        } while (!page.isCompleteIteration());
    }

    /**
     * 用 {@code UNLINK} 删除给定的一页物理 key。
     *
     * @param client Redis 客户端
     * @param keys 一页物理 key
     */
    static void unlink(RedisClient client, List<byte[]> keys) {
        client.unlink(keys.toArray(new byte[keys.size()][]));
    }
}
