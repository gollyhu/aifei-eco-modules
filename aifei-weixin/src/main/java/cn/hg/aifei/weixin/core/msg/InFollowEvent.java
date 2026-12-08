/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.msg;

/**
 * 关注事件（Event = subscribe）。扫码关注时携带 eventKey(带 qrscene_ 前缀) 与 ticket。
 */
public class InFollowEvent extends InEvent {

    private String ticket;

    public String getTicket() {
        return ticket;
    }

    public void setTicket(String ticket) {
        this.ticket = ticket;
    }
}
