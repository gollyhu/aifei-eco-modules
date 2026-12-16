/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.mask;

import java.util.function.UnaryOperator;

import cn.hg.aifei.tools.mask.internal.MaskRegistry;

/**
 * 脱敏规则注册表门面：新增、覆盖、按名取用规则，并提供九条默认规则的具名脱敏方法。
 *
 * <p>九条默认规则初始即在册、不可删除但可覆盖；具名脱敏方法等价于
 * {@code use(规则名).apply(value)}，因此 {@link MaskKit#replace} 覆盖规则后自动跟随新实现。</p>
 */
public final class MaskKit {

    private MaskKit() {
    }

    /**
     * 注册新规则，同名已存在时失败。
     *
     * @param name 规则名
     * @param fn 脱敏函数
     * @throws MaskException 参数为空或同名已存在
     */
    public static void register(String name, UnaryOperator<String> fn) {
        MaskRegistry.register(name, fn);
    }

    /**
     * 覆盖已有规则，未注册时失败。
     *
     * @param name 规则名
     * @param fn 脱敏函数
     * @throws MaskException 参数为空或规则未注册
     */
    public static void replace(String name, UnaryOperator<String> fn) {
        MaskRegistry.replace(name, fn);
    }

    /**
     * 按名取规则。
     *
     * @param name 规则名
     * @return 脱敏函数
     * @throws MaskException 参数为空或规则未注册
     */
    public static UnaryOperator<String> use(String name) {
        return MaskRegistry.use(name);
    }

    /**
     * 手机号脱敏：前 3 后 4。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskPhone(String value) {
        return MaskKit.use("phone").apply(value);
    }

    /**
     * 身份证号脱敏：前 6 后 4。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskIdCard(String value) {
        return MaskKit.use("idCard").apply(value);
    }

    /**
     * 银行卡号脱敏：前 6 后 4。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskBankCard(String value) {
        return MaskKit.use("bankCard").apply(value);
    }

    /**
     * 邮箱脱敏：@ 前保留首尾各 1 位，域名保留。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskEmail(String value) {
        return MaskKit.use("email").apply(value);
    }

    /**
     * 姓名脱敏：保留姓氏。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskName(String value) {
        return MaskKit.use("name").apply(value);
    }

    /**
     * 座机脱敏：保留区号（含 -）与后 4 位，无 - 时保留前 4 后 4。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskFixedPhone(String value) {
        return MaskKit.use("fixedPhone").apply(value);
    }

    /**
     * 密码脱敏：恒定六位掩码，不保留原长度。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskPassword(String value) {
        return MaskKit.use("password").apply(value);
    }

    /**
     * 地址脱敏：保留前 6 字符，其余等长掩码；长度不超过 6 时全打码。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskAddress(String value) {
        return MaskKit.use("address").apply(value);
    }

    /**
     * IP 脱敏：保留首段，其余每段一个掩码；按点或冒号分段，无分隔符时保留首字符。
     *
     * @param value 原值
     * @return 脱敏结果
     */
    public static String maskIp(String value) {
        return MaskKit.use("ip").apply(value);
    }
}
