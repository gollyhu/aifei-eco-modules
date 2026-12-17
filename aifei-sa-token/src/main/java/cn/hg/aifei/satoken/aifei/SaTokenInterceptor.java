/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.satoken.aifei;

import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.hg.aifei.satoken.internal.PathPatternMatcher;
import cn.hg.aifei.satoken.spi.SaTokenAuthChecker;
import cn.hg.aifei.satoken.spi.SaTokenErrorHandler;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.exception.StopMatchException;
import cn.dev33.satoken.strategy.SaAnnotationStrategy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sa-Token 鉴权拦截器（模块唯一）：按方法注解与路径规则执行鉴权。
 *
 * <p>默认承担两层鉴权：方法注解（{@code @SaCheckLogin} / {@code @SaCheckRole} /
 * {@code @SaCheckPermission} 等，标注 {@code @SaIgnore} 或无注解时放行）与路径规则
 * （{@code addInclude} / {@code addExclude} 命中，且注解层未要求跳过时执行 {@link SaTokenAuthChecker}）。
 * 只做注解鉴权时不调用 {@code addInclude} 与 {@code setAuth}；只做路径鉴权时用
 * {@link #setAnnotationCheck(boolean)} 关闭注解层。</p>
 *
 * <p>典型装配：</p>
 * <pre>
 * routes.scan("cn.demo.service", new SaTokenInterceptor(SaTokenUndertowErrorHandler.defaultHandler())
 *         .addInclude("/**")
 *         .addExclude("/auth/login")
 *         .setAuth(() -&gt; StpUtil.checkLogin()));
 * </pre>
 */
public class SaTokenInterceptor implements Interceptor {

    private final List<String> includeList = new ArrayList<>();
    private final List<String> excludeList = new ArrayList<>();
    private final SaTokenErrorHandler errorHandler;

    private SaTokenAuthChecker auth = () -> {};

    private boolean annotationCheck = true;

    /**
     * 创建路径鉴权拦截器。
     *
     * @param errorHandler 鉴权失败策略，不能为空
     * @throws IllegalArgumentException errorHandler 为空
     */
    public SaTokenInterceptor(SaTokenErrorHandler errorHandler) {
        if (errorHandler == null) {
            throw new IllegalArgumentException("errorHandler can not be null.");
        }
        this.errorHandler = errorHandler;
    }

    @Override
    public void intercept(Invocation inv) throws Exception {
        try {
            if (matched() && checkAnnotation(inv)) {
                auth.check();
            }
            inv.invoke();
        } catch (Exception e) {
            if (!SaTokenErrorUtil.translate(inv, e, errorHandler)) {
                throw e;
            }
        }
    }

    /**
     * 追加纳入鉴权的路径规则。
     *
     * @param paths Ant 风格路径表达式
     * @return 当前拦截器实例
     */
    public SaTokenInterceptor addInclude(String... paths) {
        includeList.addAll(Arrays.asList(paths));
        return this;
    }

    /**
     * 追加排除鉴权的路径规则。
     *
     * @param paths Ant 风格路径表达式
     * @return 当前拦截器实例
     */
    public SaTokenInterceptor addExclude(String... paths) {
        excludeList.addAll(Arrays.asList(paths));
        return this;
    }

    /**
     * 设置路径命中后执行的鉴权动作。
     *
     * @param auth 鉴权动作，不能为空；默认什么都不做
     * @return 当前拦截器实例
     * @throws IllegalArgumentException auth 为空
     */
    public SaTokenInterceptor setAuth(SaTokenAuthChecker auth) {
        if (auth == null) {
            throw new IllegalArgumentException("auth can not be null.");
        }
        this.auth = auth;
        return this;
    }

    /**
     * 设置是否在路径命中后继续执行方法注解校验。
     *
     * @param annotationCheck false 时只按路径鉴权，不做方法注解校验
     * @return 当前拦截器实例
     */
    public SaTokenInterceptor setAnnotationCheck(boolean annotationCheck) {
        this.annotationCheck = annotationCheck;
        return this;
    }

    /** 当前请求路径是否命中 include 且未命中 exclude */
    private boolean matched() {
        String path = SaHolder.getRequest().getRequestPath();
        if (path == null) {
            return false;
        }
        return (includeList.isEmpty() || anyMatch(includeList, path)) && !anyMatch(excludeList, path);
    }

    /** 校验方法注解；返回 false 表示注解层要求跳过后续鉴权 */
    private boolean checkAnnotation(Invocation inv) {
        if (!annotationCheck) {
            return true;
        }
        try {
            SaAnnotationStrategy.instance.checkMethodAnnotation.accept(inv.getMethod());
            return true;
        } catch (StopMatchException ignored) {
            return false;
        }
    }

    private static boolean anyMatch(List<String> patterns, String path) {
        for (String pattern : patterns) {
            if (PathPatternMatcher.of(pattern).matches(path)) {
                return true;
            }
        }
        return false;
    }
}
