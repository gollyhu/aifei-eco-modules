/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/**
 * 公共 API 面的成员级契约：类型名单、回调全默认、方法签名集合与唯一异常类型都按契约冻结。
 *
 * <p>{@link ArchitectureBoundaryTest} 断言根包类型数量与名单，本类断言每个公共类型**只有**契约列出的成员，
 * 使「去掉 {@code state()} / {@code close(int, String)} / {@code onStart} / {@code onReconnect}」等收敛结果
 * 不被无意加回。</p>
 */
public class PublicApiSurfaceTest {

    /**
     * 客户端回调的 5 个方法签名：全部为 {@code default}，只覆写关心的事件。
     */
    @Test
    public void clientListenerCallbacksAreAllDefault() {
        Set<String> expected = new HashSet<String>(Arrays.asList(
                "onOpen()",
                "onText(String)",
                "onBinary(byte[])",
                "onClose(int,String)",
                "onError(Throwable)"));
        assertEquals("ClientListener 只应有 5 个回调", expected, declaredSignatures(ClientListener.class));
        for (Method method : ClientListener.class.getDeclaredMethods()) {
            assertTrue(method.getName() + " 应为 default 方法", method.isDefault());
        }
    }

    /**
     * 服务端回调的 5 个方法签名：全部为 {@code default}，且不存在 {@code onStart} / {@code onStop}。
     */
    @Test
    public void serverListenerCallbacksAreAllDefault() {
        Set<String> expected = new HashSet<String>(Arrays.asList(
                "onOpen(WebSocketSession)",
                "onText(WebSocketSession,String)",
                "onBinary(WebSocketSession,byte[])",
                "onClose(WebSocketSession,int,String)",
                "onError(WebSocketSession,Throwable)"));
        assertEquals("ServerListener 只应有 5 个回调", expected, declaredSignatures(ServerListener.class));
        for (Method method : ServerListener.class.getDeclaredMethods()) {
            assertTrue(method.getName() + " 应为 default 方法", method.isDefault());
        }
    }

    /**
     * 客户端接口只有连 / 断 / 两种发送 / 状态查询 5 个方法，无 {@code state()} 与 {@code close(int, String)}。
     */
    @Test
    public void webSocketClientDeclaresOnlyDocumentedMethods() {
        Set<String> expected = new HashSet<String>(Arrays.asList(
                "connect()",
                "close()",
                "send(String)",
                "send(byte[])",
                "isOpen()"));
        assertEquals("WebSocketClient 的方法集合应与契约一致",
                expected, declaredSignatures(WebSocketClient.class));
    }

    /**
     * 服务端接口只有启停 / 状态 / 端口 / 会话快照 / 两种广播 7 个方法。
     */
    @Test
    public void webSocketServerDeclaresOnlyDocumentedMethods() {
        Set<String> expected = new HashSet<String>(Arrays.asList(
                "start()",
                "stop()",
                "isStarted()",
                "port()",
                "sessions()",
                "broadcast(String)",
                "broadcast(byte[])"));
        assertEquals("WebSocketServer 的方法集合应与契约一致",
                expected, declaredSignatures(WebSocketServer.class));
    }

    /**
     * 会话接口只有标识 / 地址 / 状态 / 两种发送 / 关闭 6 个方法，无 {@code state()} 与 {@code close(int, String)}。
     */
    @Test
    public void webSocketSessionDeclaresOnlyDocumentedMethods() {
        Set<String> expected = new HashSet<String>(Arrays.asList(
                "id()",
                "remoteAddress()",
                "isOpen()",
                "send(String)",
                "send(byte[])",
                "close()"));
        assertEquals("WebSocketSession 的方法集合应与契约一致",
                expected, declaredSignatures(WebSocketSession.class));
    }

    /**
     * 工厂只暴露两个静态创建方法，且不提供实例化入口。
     */
    @Test
    public void utilExposesOnlyTwoStaticFactories() {
        Set<String> expected = new HashSet<String>(Arrays.asList(
                "createClient(ClientConfig,ClientListener)",
                "createServer(ServerConfig,ServerListener)"));
        assertEquals("WebSocketUtil 只应有两个工厂方法", expected, declaredSignatures(WebSocketUtil.class));
        for (Method method : WebSocketUtil.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers())) {
                assertTrue(method.getName() + " 应为 static 方法", Modifier.isStatic(method.getModifiers()));
            }
        }
    }

    /**
     * 两个配置类型各自只有契约列出的访问器，不再有任何历史配置项的 getter / setter。
     */
    @Test
    public void configTypesExposeOnlyDocumentedAccessors() {
        assertEquals("ClientConfig 的访问器集合应与契约一致",
                new HashSet<String>(Arrays.asList(
                        "of(String)",
                        "uri()",
                        "heartbeatSeconds()",
                        "setHeartbeatSeconds(int)",
                        "headers()",
                        "setHeaders(Map)")),
                declaredSignatures(ClientConfig.class));
        assertEquals("ServerConfig 的访问器集合应与契约一致",
                new HashSet<String>(Arrays.asList(
                        "of(int)",
                        "port()",
                        "heartbeatSeconds()",
                        "setHeartbeatSeconds(int)")),
                declaredSignatures(ServerConfig.class));
    }

    /**
     * 唯一的运行态异常类型：继承 {@code RuntimeException}，保留消息与原因。
     */
    @Test
    public void webSocketExceptionIsSingleRuntimeFailureType() {
        assertSame(RuntimeException.class, WebSocketException.class.getSuperclass());

        WebSocketException plain = new WebSocketException("boom");
        assertEquals("boom", plain.getMessage());

        IllegalStateException cause = new IllegalStateException("inner");
        WebSocketException wrapped = new WebSocketException("outer", cause);
        assertEquals("outer", wrapped.getMessage());
        assertSame(cause, wrapped.getCause());
    }

    /**
     * 收集类型自身声明的全部 public 方法签名（方法名加简单参数类型名）。
     *
     * @param type 待检查类型
     * @return 方法签名集合
     */
    private static Set<String> declaredSignatures(Class<?> type) {
        Set<String> signatures = new LinkedHashSet<String>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic()) {
                signatures.add(signatureOf(method));
            }
        }
        return signatures;
    }

    /**
     * 生成方法签名文本：{@code 名称(参数简单类型名, ...)}。
     *
     * @param method 方法
     * @return 签名文本
     */
    private static String signatureOf(Method method) {
        StringBuilder builder = new StringBuilder(method.getName()).append('(');
        Class<?>[] parameters = method.getParameterTypes();
        for (int i = 0; i < parameters.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(parameters[i].getSimpleName());
        }
        return builder.append(')').toString();
    }
}
