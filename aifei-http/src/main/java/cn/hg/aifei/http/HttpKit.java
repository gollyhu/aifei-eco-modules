/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.http;

import cn.hg.aifei.http.internal.HttpHolder;

/**
 * 出站 HTTP 的静态门面：供工具方法、脚本等拿不到注入点的场景取用已装配的客户端。
 *
 * <p>这是<b>有状态门面</b>——实例由装配插件在启动时写入，未装配或已停止时调用即失败（抛
 * {@link HttpException}，不静默返回 {@code null}）。</p>
 *
 * <p>公共面只有两个方法：{@link #use()} 取已装配的客户端（统一入口名，与 {@code OssKit.use()} 同口径），
 * {@link #exec(HttpRequest)} 发送请求。全部方法只做转发：不重复校验、不转换异常、不加默认头。</p>
 */
public final class HttpKit {

    /**
     * 禁止创建工具类实例。
     */
    private HttpKit() {
    }

    /**
     * 取当前已装配的客户端（静态门面取用实例的统一入口）。
     *
     * @return 客户端实例，与 {@code @Inject HttpClient} 注入的是同一个对象
     * @throws HttpException 未装配或已停止
     */
    public static HttpClient use() {
        return HttpHolder.client();
    }

    /**
     * 发送一次逻辑请求。
     *
     * @param request 请求构建器
     * @return 响应快照
     * @throws HttpException 未装配、已停止或传输层失败
     */
    public static HttpResponse exec(HttpRequest request) {
        return use().exec(request);
    }
}
