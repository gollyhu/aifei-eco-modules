/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.msg;

import cn.hg.aifei.weixin.WxConsts;

/**
 * 视频回复
 */
public class OutVideoMsg extends OutMsg {

    private String mediaId;
    private String title;
    private String description;

    public OutVideoMsg() {
        super(WxConsts.ReplyType.VIDEO);
    }

    public OutVideoMsg(String mediaId) {
        this();
        this.mediaId = mediaId;
    }

    public String getMediaId() {
        return mediaId;
    }

    public void setMediaId(String mediaId) {
        this.mediaId = mediaId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
