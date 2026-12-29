/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms;

/**
 * 发送结果值对象（不可变）：承载通道标识、厂商流水号与厂商描述。
 *
 * <p>发送失败一律抛 {@link SmsException}，故本对象只表达厂商已受理时的结果。</p>
 */
public final class SmsResult {

    private final String channelName;
    private final String requestId;
    private final String message;

    /**
     * 构造发送结果。
     *
     * @param channelName 通道标识
     * @param requestId   厂商流水号 / 回执 ID，可空
     * @param message     厂商描述，可空
     */
    public SmsResult(String channelName, String requestId, String message) {
        this.channelName = channelName;
        this.requestId = requestId;
        this.message = message;
    }

    /**
     * @return 通道标识
     */
    public String channelName() {
        return channelName;
    }

    /**
     * @return 厂商流水号 / 回执 ID，可空
     */
    public String requestId() {
        return requestId;
    }

    /**
     * @return 厂商描述，可空
     */
    public String message() {
        return message;
    }
}
