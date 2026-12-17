/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.cache;

/**
 * access_token / jsapi_ticket 缓存抽象。
 *
 * <p>key 为 appId，jsapi_ticket 复用同一实例并以 {@code jsapi_ticket:{appId}} 为前缀。
 * 生产多实例部署须替换为共享实现（如接入 aifei-cache），否则会互相挤掉 token 并撞微信配额。
 */
public interface TokenCache {

    String get(String key);

    /**
     * @param key            缓存键（appId 或 {@code jsapi_ticket:{appId}}）
     * @param value          缓存值（access_token 或 jsapi_ticket）
     * @param expireAtMillis 绝对过期时间戳（由 SDK 计算 now + expiresIn*1000 - 5min）
     */
    void set(String key, String value, long expireAtMillis);

    void remove(String key);
}
