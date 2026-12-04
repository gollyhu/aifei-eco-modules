/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.arch;

/**
 * OutCode：业务状态码（demo 简化版，只保留设计 §3.1 的六项）。
 *
 * <pre>
 * 设计：
 * 1: 面向业务层，而非 HTTP 协议层，业务语义完全由 code 决定。
 * 2: HTTP Status 始终 200，避免中间件误判失败；0 为成功状态的唯一表达。
 * </pre>
 */
public enum OutCode {

    /** 唯一正确状态码。 */
    OK(0, "OK"),

    /** 入参缺失 / 格式非法 / 内容不合规。 */
    PARAM_INVALID(10001, "请求参数错误"),

    /** 路由未命中。 */
    NOT_FOUND(10004, "资源不存在"),

    /** 未捕获异常兜底。 */
    SERVER_ERROR(20000, "服务端错误"),

    /** 工具业务失败（非入参格式问题）。 */
    TOOL_FAIL(90000, "操作失败"),

    /** 能力不可用。 */
    UNAVAILABLE(90001, "能力不可用");

    private final int code;
    private final String msg;

    OutCode(int code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    /**
     * 错误码数值。
     *
     * @return 错误码
     */
    public int code() {
        return code;
    }

    /**
     * 默认文案。
     *
     * @return 文案
     */
    public String msg() {
        return msg;
    }
}
