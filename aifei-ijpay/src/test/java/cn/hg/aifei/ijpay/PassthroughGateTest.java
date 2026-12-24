/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * 透传契约门禁：主源码不得出现交易结果值对象、结果映射与金额换算；公共方法签名类型必须在白名单与
 * 模块公共类型之内。
 *
 * <p>扫描前剥离注释；路径为模块根相对路径，测试必须在模块根目录执行。</p>
 */
public class PassthroughGateTest {

    /**
     * 主源码根目录，相对模块根。
     */
    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_DIR = "cn/hg/aifei/ijpay/";

    /**
     * 通道实现目录（相对 {@code src/main/java}）。
     */
    private static final String CHANNELS_DIR = ROOT_DIR + "internal/channels/";

    /**
     * 交易结果值对象族名式。
     */
    private static final Pattern RESULT_VALUE_OBJECT =
            Pattern.compile("\\b\\w*(OrderResult|QueryResult|RefundResult)\\b");

    /**
     * 结果类声明式。
     */
    private static final Pattern RESULT_CLASS = Pattern.compile("\\bclass\\s+\\w*Result\\b");

    /**
     * 主源码禁止出现的映射 / 换算 / 响应归一片段。
     */
    private static final String[] FORBIDDEN_TOKENS = {
            "BigDecimal",
            "Long.parseLong",
            "Double.parseDouble",
            "doubleValue",
            "fenToYuan",
            "yuanToFen",
            "xmlToMap",
            "parseObj",
            "toOrderResult",
            "toQueryResult",
            "toRefundResult"
    };

    /**
     * 通道实现内禁止出现的 Map 原地改写片段。
     */
    private static final String[] CHANNEL_FORBIDDEN_TOKENS = {
            "put(",
            "putIfAbsent(",
            ".remove("
    };

    /**
     * 公共面允许的 JDK 类型。
     */
    private static final Set<String> ALLOWED_JDK = new LinkedHashSet<String>(Arrays.asList(
            "java.lang.String",
            "java.lang.Class",
            "java.lang.Throwable",
            "java.util.Map",
            "java.util.Set",
            "boolean",
            "int",
            "void"
    ));

    /**
     * 公共面允许出现的第三方类型（登记白名单，精确 24 项）。
     */
    private static final Set<String> THIRD_PARTY_WHITELIST = new LinkedHashSet<String>(Arrays.asList(
            "com.alipay.v3.ApiException",
            "com.alipay.v3.model.AlipayTradePrecreateModel",
            "com.alipay.v3.model.AlipayTradePrecreateResponseModel",
            "com.alipay.v3.model.AlipayTradeQueryModel",
            "com.alipay.v3.model.AlipayTradeQueryResponseModel",
            "com.alipay.v3.model.AlipayTradeRefundModel",
            "com.alipay.v3.model.AlipayTradeRefundResponseModel",
            "com.alipay.api.AlipayApiException",
            "com.alipay.api.domain.AlipayTradePrecreateModel",
            "com.alipay.api.response.AlipayTradePrecreateResponse",
            "com.alipay.api.domain.AlipayTradeQueryModel",
            "com.alipay.api.response.AlipayTradeQueryResponse",
            "com.alipay.api.domain.AlipayTradeRefundModel",
            "com.alipay.api.response.AlipayTradeRefundResponse",
            "com.alipay.api.domain.AlipayTradeWapPayModel",
            "com.alipay.api.domain.AlipayTradePagePayModel",
            "com.stripe.exception.StripeException",
            "com.stripe.model.PaymentIntent",
            "com.stripe.model.Refund",
            "com.stripe.param.PaymentIntentCreateParams",
            "com.stripe.param.RefundCreateParams",
            "com.ijpay.core.IJPayHttpResponse",
            "com.ijpay.xpay.PayUrl",
            "com.ijpay.fuiyou.enums.FuiYouApiEnum"
    ));

    /**
     * 公共类型全限定名（根包 4 + client 9 + spi 2）。
     */
    private static final String[] PUBLIC_FQNS = {
            "cn.hg.aifei.ijpay.IjpayClient",
            "cn.hg.aifei.ijpay.IjpayException",
            "cn.hg.aifei.ijpay.IjpayKit",
            "cn.hg.aifei.ijpay.IjpayNotifyKit",
            "cn.hg.aifei.ijpay.client.Alipay2Client",
            "cn.hg.aifei.ijpay.client.Alipay3Client",
            "cn.hg.aifei.ijpay.client.FuiyouClient",
            "cn.hg.aifei.ijpay.client.JdpayClient",
            "cn.hg.aifei.ijpay.client.PaypalClient",
            "cn.hg.aifei.ijpay.client.QqClient",
            "cn.hg.aifei.ijpay.client.StripeClient",
            "cn.hg.aifei.ijpay.client.UnionpayClient",
            "cn.hg.aifei.ijpay.client.XpayClient",
            "cn.hg.aifei.ijpay.spi.IjpayNotify",
            "cn.hg.aifei.ijpay.spi.IjpayNotifyListener"
    };

    /**
     * 主源码不得存在交易结果值对象族、结果映射、金额换算与响应归一工具；通道实现内不得原地改写 Map。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void g07NoResultValueObjectsNoMappingNoConversion() throws IOException {
        List<String> offenders = new ArrayList<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = stripComments(read(file));
            Matcher family = RESULT_VALUE_OBJECT.matcher(code);
            if (family.find()) {
                offenders.add(path + " -> " + family.group());
            }
            Matcher resultClass = RESULT_CLASS.matcher(code);
            if (resultClass.find()) {
                offenders.add(path + " -> " + resultClass.group());
            }
            for (String token : FORBIDDEN_TOKENS) {
                if (code.contains(token)) {
                    offenders.add(path + " -> " + token);
                }
            }
            if (path.contains(CHANNELS_DIR)) {
                for (String token : CHANNEL_FORBIDDEN_TOKENS) {
                    if (code.contains(token)) {
                        offenders.add(path + " -> " + token);
                    }
                }
            }
        }
        assertTrue("不得存在交易结果值对象、结果映射、金额换算、响应归一或通道内 Map 改写，违规：" + offenders,
                offenders.isEmpty());
    }

    /**
     * 公共类型的所有 public 方法参数、返回值、异常类型只能是登记白名单、允许的 JDK 类型或模块公共类型；
     * 不得出现裸 {@code Object}、{@code JSONObject}、{@code okhttp3.*}、{@code internal.*}。
     */
    @Test
    public void g08PublicSignatureTypes() {
        List<String> offenders = new ArrayList<String>();
        for (String fqn : PUBLIC_FQNS) {
            Class<?> type = load(fqn);
            if (!type.isEnum()) {
                for (Method method : type.getDeclaredMethods()) {
                    if (!Modifier.isPublic(method.getModifiers()) || method.isSynthetic() || method.isBridge()) {
                        continue;
                    }
                    checkDeclaration(fqn + "#" + method.getName(), method.toGenericString(),
                            method.getGenericReturnType(), method.getGenericParameterTypes(),
                            method.getGenericExceptionTypes(), offenders);
                }
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                if (!Modifier.isPublic(constructor.getModifiers())) {
                    continue;
                }
                checkDeclaration(fqn + "#<init>", constructor.toGenericString(), null,
                        constructor.getGenericParameterTypes(), constructor.getGenericExceptionTypes(), offenders);
            }
        }
        assertTrue("公共方法签名类型必须在白名单与模块公共类型之内，违规：" + offenders, offenders.isEmpty());
    }

    /**
     * 校验一个方法或构造器的签名类型。
     *
     * @param owner           所属类型与方法名（仅用于断言消息）
     * @param genericString   泛型字符串（用于禁止片段检查）
     * @param returnType      返回类型，构造器为 {@code null}
     * @param parameterTypes  参数类型
     * @param exceptionTypes  异常类型
     * @param offenders       违规列表
     */
    private static void checkDeclaration(String owner, String genericString, Type returnType, Type[] parameterTypes,
                                         Type[] exceptionTypes, List<String> offenders) {
        String lowered = genericString;
        for (String forbidden : new String[]{"ijpay.internal.", "JSONObject", "okhttp3"}) {
            if (lowered.contains(forbidden)) {
                offenders.add(owner + " -> 禁止类型片段 " + forbidden);
            }
        }
        List<Class<?>> rawTypes = new ArrayList<Class<?>>();
        List<Boolean> topLevels = new ArrayList<Boolean>();
        if (returnType != null) {
            collectRawTypes(returnType, true, rawTypes, topLevels);
        }
        for (Type parameterType : parameterTypes) {
            collectRawTypes(parameterType, true, rawTypes, topLevels);
        }
        for (Type exceptionType : exceptionTypes) {
            collectRawTypes(exceptionType, true, rawTypes, topLevels);
        }
        for (int i = 0; i < rawTypes.size(); i++) {
            Class<?> raw = rawTypes.get(i);
            boolean topLevel = topLevels.get(i);
            if (raw == Object.class) {
                if (topLevel) {
                    offenders.add(owner + " -> 裸 Object 类型");
                }
                continue;
            }
            if (!isAllowedType(raw)) {
                offenders.add(owner + " -> " + raw.getName());
            }
        }
    }

    /**
     * 判断类型是否允许出现在公共签名中。
     *
     * @param raw 原始类型
     * @return 允许时 {@code true}
     */
    private static boolean isAllowedType(Class<?> raw) {
        String name = raw.getName();
        if (name.startsWith("com.")) {
            return THIRD_PARTY_WHITELIST.contains(name);
        }
        if (name.startsWith("cn.hg.aifei.ijpay.")) {
            return !name.startsWith("cn.hg.aifei.ijpay.internal.")
                    && !name.startsWith("cn.hg.aifei.ijpay.aifei.");
        }
        return ALLOWED_JDK.contains(name);
    }

    /**
     * 递归收集一个泛型类型包含的全部原始类型及其层级标记。
     *
     * @param type      泛型类型
     * @param topLevel  是否为方法签名顶层的直接类型
     * @param rawTypes  收集到的原始类型
     * @param topLevels 对应的层级标记
     */
    private static void collectRawTypes(Type type, boolean topLevel, List<Class<?>> rawTypes,
                                        List<Boolean> topLevels) {
        if (type instanceof Class) {
            Class<?> clazz = (Class<?>) type;
            if (clazz.isArray()) {
                rawTypes.add(clazz);
                topLevels.add(Boolean.valueOf(topLevel));
                collectRawTypes(clazz.getComponentType(), false, rawTypes, topLevels);
                return;
            }
            rawTypes.add(clazz);
            topLevels.add(Boolean.valueOf(topLevel));
            return;
        }
        if (type instanceof ParameterizedType) {
            ParameterizedType parameterized = (ParameterizedType) type;
            collectRawTypes(parameterized.getRawType(), topLevel, rawTypes, topLevels);
            for (Type argument : parameterized.getActualTypeArguments()) {
                collectRawTypes(argument, false, rawTypes, topLevels);
            }
            return;
        }
        if (type instanceof TypeVariable) {
            TypeVariable<?> variable = (TypeVariable<?>) type;
            for (Type bound : variable.getBounds()) {
                collectRawTypes(bound, topLevel, rawTypes, topLevels);
            }
            return;
        }
        if (type instanceof WildcardType) {
            WildcardType wildcard = (WildcardType) type;
            for (Type upper : wildcard.getUpperBounds()) {
                collectRawTypes(upper, topLevel, rawTypes, topLevels);
            }
            return;
        }
        if (type instanceof GenericArrayType) {
            collectRawTypes(((GenericArrayType) type).getGenericComponentType(), false, rawTypes, topLevels);
        }
    }

    /**
     * 收集指定根目录下全部 Java 文件。
     *
     * @param root 源码根目录
     * @return Java 源码文件列表
     * @throws IOException 遍历目录失败
     */
    private static List<Path> javaFiles(Path root) throws IOException {
        assertTrue("源码目录不存在，测试需在模块根目录执行：" + root.toAbsolutePath(), Files.exists(root));
        List<Path> files = new ArrayList<Path>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(p -> p.toString().endsWith(".java")).filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        assertTrue("应至少扫描到一个源码文件", !files.isEmpty());
        return files;
    }

    /**
     * 归一化路径分隔符。
     *
     * @param path 路径
     * @return 以 {@code /} 分隔的路径
     */
    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    /**
     * 反射加载类型。
     *
     * @param fqn 全限定名
     * @return 类型对象
     */
    private static Class<?> load(String fqn) {
        try {
            return Class.forName(fqn);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("类型不存在：" + fqn, e);
        }
    }

    /**
     * 以状态机剥离注释，保留字符串与字符字面量原文。
     *
     * @param content 源码全文
     * @return 去掉注释后的文本
     */
    private static String stripComments(String content) {
        StringBuilder code = new StringBuilder(content.length());
        int state = 0;
        int index = 0;
        int length = content.length();
        while (index < length) {
            char current = content.charAt(index);
            char next = index + 1 < length ? content.charAt(index + 1) : '\0';
            if (state == 0) {
                if (current == '/' && next == '/') {
                    state = 1;
                    index += 2;
                } else if (current == '/' && next == '*') {
                    state = 2;
                    index += 2;
                } else if (current == '"') {
                    state = 3;
                    code.append(current);
                    index++;
                } else if (current == '\'') {
                    state = 4;
                    code.append(current);
                    index++;
                } else {
                    code.append(current);
                    index++;
                }
            } else if (state == 1) {
                if (current == '\n') {
                    state = 0;
                    code.append(current);
                }
                index++;
            } else if (state == 2) {
                if (current == '*' && next == '/') {
                    state = 0;
                    index += 2;
                } else {
                    if (current == '\n') {
                        code.append(current);
                    }
                    index++;
                }
            } else {
                char terminator = state == 3 ? '"' : '\'';
                code.append(current);
                index++;
                if (current == '\\' && index < length) {
                    code.append(content.charAt(index));
                    index++;
                } else if (current == terminator) {
                    state = 0;
                }
            }
        }
        return code.toString();
    }

    /**
     * 以 UTF-8 读取文本文件。
     *
     * @param path 文件路径
     * @return 文件全文
     * @throws IOException 读取失败
     */
    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
