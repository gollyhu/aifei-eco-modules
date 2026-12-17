/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.miniapp;

import cn.hg.aifei.weixin.common.ApiResult;
import cn.hg.aifei.weixin.common.WxApiException;

/**
 * code2Session 结果（不可变值对象）。
 *
 * <p>sessionKey 仅应在登录响应中交给应用层一次，应用不得落日志（会话密钥泄漏风险）。
 */
public class Code2SessionResult {

    private final String openid;
    private final String unionid;
    private final String sessionKey;

    private Code2SessionResult(String openid, String unionid, String sessionKey) {
        this.openid = openid;
        this.unionid = unionid;
        this.sessionKey = sessionKey;
    }

    /**
     * 业务失败（errcode != 0）或缺少 openid / session_key 时抛 {@link WxApiException}
     */
    static Code2SessionResult parse(ApiResult result) {
        if (!result.isSuccess()) {
            throw new WxApiException("code2session 失败：" + result.getErrorCode() + " " + result.getErrorMsg());
        }
        String openid = result.getJsonObject().getString("openid");
        String sessionKey = result.getJsonObject().getString("session_key");
        if (openid == null || openid.isEmpty()) {
            throw new WxApiException("code2session 失败：响应缺少 openid");
        }
        if (sessionKey == null || sessionKey.isEmpty()) {
            throw new WxApiException("code2session 失败：响应缺少 session_key");
        }
        return new Code2SessionResult(openid, result.getJsonObject().getString("unionid"), sessionKey);
    }

    public String getOpenId() {
        return openid;
    }

    /** 未绑定开放平台账号时为 null */
    public String getUnionId() {
        return unionid;
    }

    public String getSessionKey() {
        return sessionKey;
    }

    @Override
    public String toString() {
        // sessionKey 不进 toString
        return "Code2SessionResult{openid=" + openid + ", unionid=" + unionid + "}";
    }
}
