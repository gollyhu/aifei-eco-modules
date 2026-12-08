/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.msg;

import cn.hg.aifei.weixin.WxConsts;

/**
 * 文本回复
 */
public class OutTextMsg extends OutMsg {

    private String content;

    public OutTextMsg() {
        super(WxConsts.ReplyType.TEXT);
    }

    public OutTextMsg(String content) {
        this();
        this.content = content;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}
