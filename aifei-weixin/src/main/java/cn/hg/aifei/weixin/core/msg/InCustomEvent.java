/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.msg;

/**
 * 客服会话事件（Event = kf_create_session / kf_close_session / kf_switch_session）
 */
public class InCustomEvent extends InEvent {

    private String fromKfAccount;
    private String toKfAccount;

    public String getFromKfAccount() {
        return fromKfAccount;
    }

    public void setFromKfAccount(String fromKfAccount) {
        this.fromKfAccount = fromKfAccount;
    }

    public String getToKfAccount() {
        return toKfAccount;
    }

    public void setToKfAccount(String toKfAccount) {
        this.toKfAccount = toKfAccount;
    }
}
