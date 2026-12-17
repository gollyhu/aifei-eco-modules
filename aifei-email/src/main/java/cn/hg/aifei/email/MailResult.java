/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

/**
 * 发送结果值对象（不可变）：承载发送成功的通道标识。
 *
 * <p>底层内核的发送方法无返回值，成功无异常即视为发送成功；发送失败一律抛 {@link MailException}，
 * 不返回失败结果对象，故结果对象只承载通道标识，不再冗余恒真的状态 / 描述字段。</p>
 */
public final class MailResult {

    private final String channelName;

    /**
     * 构造发送结果。
     *
     * @param channelName 通道标识
     */
    public MailResult(String channelName) {
        this.channelName = channelName;
    }

    /**
     * @return 通道标识
     */
    public String getChannelName() {
        return channelName;
    }
}
