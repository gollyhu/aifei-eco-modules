/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.demo.actor;

import cn.dev33.satoken.stp.StpUtil;
import java.util.function.Supplier;

/**
 * 操作人来源：从 Sa-Token 当前登录态取登录 id（示例工程行为，模块本身零 sa-token 依赖）。
 */
public final class SaTokenActorSupplier implements Supplier<String> {

    /**
     * @return 当前登录 id；未登录或登录态不可用时为 {@code null}
     */
    @Override
    public String get() {
        try {
            return StpUtil.isLogin() ? StpUtil.getLoginIdAsString() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
