/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel.support;

import java.math.BigDecimal;

/**
 * 业务视角的订单行模型：订单号与金额；供 `.xls` / `.xlsx` 读取回归与模板导出用例共用。
 */
public class OrderRow {

    private String orderNo;
    private BigDecimal amount;

    public OrderRow() {
    }

    public OrderRow(String orderNo, BigDecimal amount) {
        this.orderNo = orderNo;
        this.amount = amount;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }
}
