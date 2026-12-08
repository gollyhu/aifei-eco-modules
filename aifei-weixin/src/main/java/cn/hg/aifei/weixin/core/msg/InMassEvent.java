/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.core.msg;

/**
 * 群发结果事件（Event = MASSSENDJOBFINISH）。
 *
 * <p>以下 getter / setter 均为对应字段的简单读写，语义同字段名，不逐方法重复说明。</p>
 */
public class InMassEvent extends InEvent {

    /** 对应 XML 中的 MsgID */
    private String messageId;
    /** sending / send success / send fail */
    private String status;
    private int totalCount;
    private int filterCount;
    private int sentCount;
    private int errorCount;

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(int totalCount) {
        this.totalCount = totalCount;
    }

    public int getFilterCount() {
        return filterCount;
    }

    public void setFilterCount(int filterCount) {
        this.filterCount = filterCount;
    }

    public int getSentCount() {
        return sentCount;
    }

    public void setSentCount(int sentCount) {
        this.sentCount = sentCount;
    }

    public int getErrorCount() {
        return errorCount;
    }

    public void setErrorCount(int errorCount) {
        this.errorCount = errorCount;
    }
}
