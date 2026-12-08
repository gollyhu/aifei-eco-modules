/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.msg;

import cn.hg.aifei.weixin.WxConsts;

/**
 * 图片回复
 */
public class OutImageMsg extends OutMsg {

    private String mediaId;

    public OutImageMsg() {
        super(WxConsts.ReplyType.IMAGE);
    }

    public OutImageMsg(String mediaId) {
        this();
        this.mediaId = mediaId;
    }

    public String getMediaId() {
        return mediaId;
    }

    public void setMediaId(String mediaId) {
        this.mediaId = mediaId;
    }
}
