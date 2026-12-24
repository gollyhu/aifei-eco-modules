/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * 架构门禁：以源码文本扫描 + 产物字节码断言保证公共面大小、包边界、Java 8 基线与离线纪律。
 *
 * <p>扫描对象为 {@code src/main/java}（文档禁用词与离线用例另扫测试源码与文档），扫描前统一剥离注释，
 * 避免版权头与说明文字误报。路径均为模块根相对路径，因此本测试必须在模块根目录执行。</p>
 */
public class ArchitectureBoundaryTest {

    /**
     * 主源码根目录，相对模块根。
     */
    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    /**
     * 测试源码根目录，相对模块根。
     */
    private static final Path TEST_ROOT = Paths.get("src/test/java");

    /**
     * 模块根目录。
     */
    private static final Path MODULE_ROOT = Paths.get(".");

    /**
     * 编译产物目录，相对模块根。
     */
    private static final Path CLASSES_ROOT = Paths.get("target/classes");

    /**
     * 构建文件路径。
     */
    private static final Path POM = Paths.get("pom.xml");

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_PACKAGE = "cn/hg/aifei/ijpay";

    /**
     * 根包目录（带尾斜杠）。
     */
    private static final String ROOT_DIR = ROOT_PACKAGE + "/";

    /**
     * 客户端接口包目录（带尾斜杠）。
     */
    private static final String CLIENT_DIR = ROOT_DIR + "client/";

    /**
     * SPI 包目录（带尾斜杠）。
     */
    private static final String SPI_DIR = ROOT_DIR + "spi/";

    /**
     * 框架接入包目录（带尾斜杠）。
     */
    private static final String AIFEI_DIR = ROOT_DIR + "aifei/";

    /**
     * 内部实现包目录（带尾斜杠）。
     */
    private static final String INTERNAL_DIR = ROOT_DIR + "internal/";

    /**
     * 主源码根前缀（模块根相对路径）。
     */
    private static final String MAIN_SOURCE_PREFIX = "src/main/java/";

    /**
     * 根包公共类型的期望文件名集合。
     */
    private static final Set<String> EXPECTED_ROOT_TYPES = new LinkedHashSet<String>(Arrays.asList(
            "IjpayClient.java",
            "IjpayException.java",
            "IjpayKit.java",
            "IjpayNotifyKit.java"
    ));

    /**
     * 通道客户端接口的期望文件名集合。
     */
    private static final Set<String> EXPECTED_CLIENT_TYPES = new LinkedHashSet<String>(Arrays.asList(
            "Alipay2Client.java",
            "Alipay3Client.java",
            "FuiyouClient.java",
            "JdpayClient.java",
            "PaypalClient.java",
            "QqClient.java",
            "StripeClient.java",
            "UnionpayClient.java",
            "XpayClient.java"
    ));

    /**
     * SPI 包的期望文件名集合。
     */
    private static final Set<String> EXPECTED_SPI_TYPES = new LinkedHashSet<String>(Arrays.asList(
            "IjpayNotify.java",
            "IjpayNotifyListener.java"
    ));

    /**
     * 公共类型全限定名：根包、客户端接口与 SPI。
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
     * 必须为 public 嵌套枚举的嵌套类型全限定名。
     */
    private static final String[] NESTED_ENUMS = {
            "cn.hg.aifei.ijpay.spi.IjpayNotify$Type"
    };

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
     * 禁止出现在公共面的框架类型前缀。
     */
    private static final String[] PUBLIC_FORBIDDEN_PREFIXES = {
            "cn.aifei.",
            "java.util.function."
    };

    /**
     * 禁止的跨模块渠道前缀：与 aifei-weixin / aifei-pay 零代码依赖。
     */
    private static final String[] OTHER_CHANNEL_PREFIXES = {
            "cn.aifei.weixin",
            "cn.aifei.pay"
    };

    /**
     * 禁止的渠道构件名片段。
     */
    private static final String[] OTHER_CHANNEL_ARTIFACTS = {
            "IJPay-Servlet-",
            "IJPay-WxPay"
    };

    /**
     * {@code cn.aifei.*} 的例外登记表：文件（模块根相对路径）→ 允许的包前缀。
     */
    private static final Map<String, String> FRAMEWORK_EXCEPTIONS = new LinkedHashMap<String, String>();

    /**
     * 第三方包前缀 → 允许出现该前缀的内部文件（相对 {@code internal/} 的路径）。
     */
    private static final Map<String, Set<String>> THIRD_PARTY_ALLOWED = new LinkedHashMap<String, Set<String>>();

    /**
     * 第三方包前缀 → 实际出现该前缀的文件集合。
     */
    private static final Map<String, Set<String>> THIRD_PARTY_ACTUAL = new LinkedHashMap<String, Set<String>>();

    static {
        FRAMEWORK_EXCEPTIONS.put(MAIN_SOURCE_PREFIX + INTERNAL_DIR + "IjpayLog.java", "cn.aifei.log.");
        allow("com.alipay.v3.", "channels/Alipay3Channel.java");
        allow("com.alipay.api.", "channels/Alipay2Channel.java");
        allow("com.stripe.", "channels/StripeChannel.java");
        allow("com.ijpay.stripe.", "channels/StripeChannel.java");
        allow("com.ijpay.alipay.", "channels/Alipay3Channel.java", "channels/Alipay2Channel.java");
        allow("com.ijpay.qqpay.", "channels/QqChannel.java");
        allow("com.ijpay.jdpay.", "channels/JdpayChannel.java");
        allow("com.ijpay.unionpay.", "channels/UnionpayChannel.java");
        allow("com.ijpay.fuiyou.", "channels/FuiyouChannel.java");
        allow("com.ijpay.xpay.", "channels/XpayChannel.java");
        allow("com.ijpay.paypal.", "channels/PaypalChannel.java");
        allow("com.ijpay.core.", "channels/XpayChannel.java", "channels/QqChannel.java",
                "channels/UnionpayChannel.java", "channels/FuiyouChannel.java", "channels/PaypalChannel.java");
        allow("com.alibaba.fastjson.", "IjpayJson.java");
    }

    /**
     * 登记一个第三方包前缀及其允许出现的内部文件。
     *
     * @param prefix 包前缀
     * @param files  内部文件相对路径
     */
    private static void allow(String prefix, String... files) {
        Set<String> allowed = new LinkedHashSet<String>();
        for (String file : files) {
            allowed.add(MAIN_SOURCE_PREFIX + INTERNAL_DIR + file);
        }
        THIRD_PARTY_ALLOWED.put(prefix, allowed);
        THIRD_PARTY_ACTUAL.put(prefix, new LinkedHashSet<String>());
    }

    /**
     * 允许引用 {@code internal.*} 的公共面文件（门面转发）。
     */
    private static final Set<String> INTERNAL_REFERENCE_ALLOWED = new LinkedHashSet<String>(Arrays.asList(
            MAIN_SOURCE_PREFIX + ROOT_DIR + "IjpayKit.java",
            MAIN_SOURCE_PREFIX + ROOT_DIR + "IjpayNotifyKit.java"
    ));

    /**
     * Java 8 之后才有的语法 / 集合工厂片段。
     */
    private static final String[] POST_JAVA8_FRAGMENTS = {
            "List.of(",
            "Map.of(",
            "Set.of(",
            "record ",
            "var ",
            "\"\"\"",
            "sealed "
    };

    /**
     * 继承第三方内核类型的片段。
     */
    private static final String[] INHERITANCE_FORBIDDEN = {
            "extends com.ijpay.",
            "extends com.alipay.",
            "extends com.stripe.",
            "implements com.ijpay.",
            "implements com.alipay.",
            "implements com.stripe."
    };

    /**
     * {@code instanceof} 模式匹配（类型后紧跟绑定变量名）。
     */
    private static final Pattern INSTANCEOF_PATTERN =
            Pattern.compile("instanceof\\s+[\\w.$]+\\s+[A-Za-z_$]");

    /**
     * 全限定第三方类型引用（含 import 与代码中的直接引用）。
     */
    private static final Pattern COMMERCIAL_FQN = Pattern.compile("\\bcom\\.[A-Za-z_][A-Za-z0-9_.]*");

    /**
     * 期望的直接依赖集合。
     */
    private static final Set<String> EXPECTED_DEPENDENCIES = new LinkedHashSet<String>(Arrays.asList(
            "cn.aifei:aifei:provided",
            "com.github.javen205:IJPay-AliPay-V3:optional",
            "com.alipay.sdk:alipay-sdk-java-v3:optional",
            "com.github.javen205:IJPay-AliPay:optional",
            "com.alipay.sdk:alipay-sdk-java:optional",
            "com.alibaba:fastjson:optional",
            "com.squareup.okhttp3:okhttp:optional",
            "org.dom4j:dom4j:optional",
            "org.bouncycastle:bcprov-jdk18on:optional",
            "com.github.javen205:IJPay-QQ:optional",
            "com.github.javen205:IJPay-JDPay:optional",
            "com.github.javen205:IJPay-UnionPay:optional",
            "com.github.javen205:IJPay-PayPal:optional",
            "com.github.javen205:IJPay-Stripe:optional",
            "com.stripe:stripe-java:optional",
            "com.github.javen205:IJPay-FuiYou:optional",
            "com.github.javen205:IJPay-XPay:optional",
            "junit:junit:test"
    ));

    /**
     * 期望的 SDK 依赖 exclusion 集合。
     */
    private static final Set<String> EXPECTED_EXCLUSIONS = new LinkedHashSet<String>(Arrays.asList(
            "dom4j:dom4j",
            "org.bouncycastle:bcprov-jdk15on",
            "org.openapitools:jackson-databind-nullable",
            "com.alibaba:fastjson",
            "com.squareup.okhttp3:okhttp",
            "com.squareup.okio:okio"
    ));

    /**
     * 日志门面 / 绑定的坐标片段。
     */
    private static final String[] LOGGING_FRAGMENTS = {
            "slf4j",
            "logback",
            "log4j",
            "commons-logging",
            "tinylog"
    };

    /**
     * 禁止出现的进程级可变全局状态片段（适用于全部主源码）。
     */
    private static final String[] GLOBAL_STATE_FRAGMENTS = {
            "Configuration.setDefaultApiClient",
            "Configuration.getDefaultApiClient",
            "Security.addProvider",
            "System.setProperty",
            "System.getProperties().put",
            "Stripe.apiKey",
            "ThreadLocal",
            "AccessTokenKit",
            "setThreadLocalApiConfig",
            "setThreadLocalClientId",
            "removeThreadLocalApiConfig",
            "removeThreadLocalClientId"
    };

    /**
     * {@code *ApiConfigKit} 类型或方法引用。
     */
    private static final Pattern API_CONFIG_KIT_TOKEN = Pattern.compile("\\b\\w*ApiConfigKit\\b");

    /**
     * {@code *ApiConfigKit.method} 调用式。
     */
    private static final Pattern API_CONFIG_KIT_CALL = Pattern.compile("\\b(\\w*ApiConfigKit)\\s*\\.\\s*(\\w+)");

    /**
     * PayPal 通道唯一允许调用的注册表方法名。
     */
    private static final Set<String> PAYPAL_KIT_ALLOWED_METHODS = new LinkedHashSet<String>(Arrays.asList(
            "putApiConfig", "removeApiConfig", "getApiConfig"));

    /**
     * 唯一允许调用 {@code PayPalApiConfigKit} 的通道文件。
     */
    private static final String PAYPAL_CHANNEL_FILE =
            MAIN_SOURCE_PREFIX + INTERNAL_DIR + "channels/PaypalChannel.java";

    /**
     * 唯一允许出现网关字面量的主源码文件。
     */
    private static final String GATEWAY_CONSTANTS_FILE = MAIN_SOURCE_PREFIX + INTERNAL_DIR + "IjpayGateways.java";

    /**
     * 容器化产物文件名（大小写不敏感）。
     */
    private static final String[] CONTAINER_FILE_NAMES = {
            "Dockerfile",
            "docker-compose",
            "compose.yaml",
            "compose.yml"
    };

    /**
     * 容器化产物目录名（小写）。
     */
    private static final String[] CONTAINER_DIR_NAMES = {
            "k8s",
            "kubernetes",
            "helm",
            "charts"
    };

    /**
     * 主源码中不允许出现的入口方法声明。
     */
    private static final String MAIN_METHOD = "public static void main(String[";

    /**
     * 被禁词根（拼接构造，避免本文件自身命中检索）。
     */
    private static final String FORBIDDEN_WORD = "work" + "buddy";

    /**
     * 协议标记（拼接构造：本文件位于测试源码，不得出现完整协议字面量）。
     */
    private static final String HTTPS_MARK = "https" + "://";

    /**
     * 不安全协议标记（拼接构造）。
     */
    private static final String HTTP_MARK = "http" + "://";

    /**
     * 主 JAR 的期望 class major（Java 8）。
     */
    private static final int JAVA8_MAJOR = 52;

    /**
     * 剥离注释状态机的状态：普通代码。
     */
    private static final int STATE_CODE = 0;

    /**
     * 剥离注释状态机的状态：行注释。
     */
    private static final int STATE_LINE_COMMENT = 1;

    /**
     * 剥离注释状态机的状态：块注释。
     */
    private static final int STATE_BLOCK_COMMENT = 2;

    /**
     * 剥离注释状态机的状态：字符串字面量。
     */
    private static final int STATE_STRING = 3;

    /**
     * 剥离注释状态机的状态：字符字面量。
     */
    private static final int STATE_CHAR = 4;

    /**
     * 根包 4 类型、client 9 接口与 spi 2 类型集合精确相等且全部 public；仅根包两个门面允许 import
     * {@code internal.*}；公共面方法签名不出现 {@code internal.*} 类型。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void g01PublicSurfaceExact() throws IOException {
        Set<String> rootTypes = directJavaFileNames(SOURCE_ROOT.resolve(ROOT_DIR));
        assertEquals("根包公共类型应精确为 4 个，实际为 " + rootTypes, 4, rootTypes.size());
        assertEquals("根包文件名集合应精确匹配，实际为 " + rootTypes, EXPECTED_ROOT_TYPES, rootTypes);

        Set<String> clientTypes = directJavaFileNames(SOURCE_ROOT.resolve(CLIENT_DIR));
        assertEquals("client 包应精确为 9 个客户端接口，实际为 " + clientTypes, 9, clientTypes.size());
        assertEquals("client 接口集合应精确匹配，实际为 " + clientTypes, EXPECTED_CLIENT_TYPES, clientTypes);

        Set<String> spiTypes = directJavaFileNames(SOURCE_ROOT.resolve(SPI_DIR));
        assertEquals("spi 包应精确为 2 个类型，实际为 " + spiTypes, 2, spiTypes.size());
        assertEquals("spi 类型集合应精确匹配，实际为 " + spiTypes, EXPECTED_SPI_TYPES, spiTypes);

        for (String fqn : PUBLIC_FQNS) {
            assertTrue("公共类型必须为 public：" + fqn, Modifier.isPublic(load(fqn).getModifiers()));
        }
        for (String fqn : NESTED_ENUMS) {
            Class<?> type = load(fqn);
            assertTrue("嵌套类型必须为 public：" + fqn, Modifier.isPublic(type.getModifiers()));
            assertTrue("嵌套类型必须为枚举：" + fqn, type.isEnum());
        }

        List<String> signatureOffenders = new ArrayList<String>();
        for (String fqn : PUBLIC_FQNS) {
            Class<?> type = load(fqn);
            for (Method method : type.getDeclaredMethods()) {
                if (Modifier.isPublic(method.getModifiers()) && method.toGenericString().contains("ijpay.internal.")) {
                    signatureOffenders.add(fqn + " -> " + method.toGenericString());
                }
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                if (Modifier.isPublic(constructor.getModifiers())
                        && constructor.toGenericString().contains("ijpay.internal.")) {
                    signatureOffenders.add(fqn + " -> " + constructor.toGenericString());
                }
            }
        }
        assertTrue("公共面方法签名不得出现 internal.* 类型，违规：" + signatureOffenders, signatureOffenders.isEmpty());

        List<String> internalImportOffenders = new ArrayList<String>();
        Set<String> internalImportFiles = new LinkedHashSet<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            if (!isPublicSurface(path)) {
                continue;
            }
            for (String fqn : imports(stripComments(read(file)))) {
                if (fqn.startsWith("cn.hg.aifei.ijpay.internal.")) {
                    internalImportFiles.add(path);
                    if (!INTERNAL_REFERENCE_ALLOWED.contains(path)) {
                        internalImportOffenders.add(path + " -> " + fqn);
                    }
                }
            }
        }
        assertTrue("仅根包门面 IjpayKit / IjpayNotifyKit 允许 import internal.*，违规：" + internalImportOffenders,
                internalImportOffenders.isEmpty());
        assertTrue("根包门面应经 internal 转发，实际引用 internal 的文件：" + internalImportFiles,
                INTERNAL_REFERENCE_ALLOWED.containsAll(internalImportFiles));
    }

    /**
     * 公共面第三方类型集合精确等于登记白名单 24 项；{@code cn.aifei.*} 与 {@code java.util.function.*} 为零；
     * 不继承第三方类型。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void g02PublicSurfaceThirdPartyWhitelist() throws IOException {
        Set<String> actualThirdParty = new TreeSet<String>();
        List<String> forbidden = new ArrayList<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            if (!isPublicSurface(path)) {
                continue;
            }
            String code = stripComments(read(file));
            for (String fqn : imports(code)) {
                if (fqn.startsWith("com.")) {
                    actualThirdParty.add(fqn);
                }
                for (String prefix : PUBLIC_FORBIDDEN_PREFIXES) {
                    if (fqn.startsWith(prefix)) {
                        forbidden.add(path + " -> import " + fqn);
                    }
                }
            }
            Matcher matcher = COMMERCIAL_FQN.matcher(code);
            while (matcher.find()) {
                actualThirdParty.add(stripTrailingDots(matcher.group()));
            }
            for (String prefix : PUBLIC_FORBIDDEN_PREFIXES) {
                if (code.contains(prefix)) {
                    forbidden.add(path + " -> " + prefix);
                }
            }
            for (String fragment : new String[]{"extends com.", "implements com."}) {
                if (code.contains(fragment)) {
                    forbidden.add(path + " -> " + fragment);
                }
            }
        }
        assertEquals("公共面第三方类型集合必须精确等于登记白名单，实际为 " + actualThirdParty,
                THIRD_PARTY_WHITELIST, actualThirdParty);
        assertTrue("公共面不得出现 cn.aifei.* / java.util.function.*，也不得继承第三方类型，违规：" + forbidden,
                forbidden.isEmpty());
    }

    /**
     * 全模块零 JDBC、零 aifei-weixin / aifei-pay 代码依赖、零 Servlet / 微信支付构件引用。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void g03NoSqlNoWeixinNoPayNoWxpay() throws IOException {
        List<String> offenders = new ArrayList<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = stripComments(read(file));
            if (code.contains("import java.sql.")) {
                offenders.add(path + " -> import java.sql.");
            }
            for (String fqn : imports(code)) {
                for (String prefix : OTHER_CHANNEL_PREFIXES) {
                    if (fqn.startsWith(prefix)) {
                        offenders.add(path + " -> " + fqn);
                    }
                }
            }
            for (String artifact : OTHER_CHANNEL_ARTIFACTS) {
                if (code.contains(artifact)) {
                    offenders.add(path + " -> " + artifact);
                }
            }
        }
        String pomText = read(POM);
        for (String artifact : OTHER_CHANNEL_ARTIFACTS) {
            if (pomText.contains(artifact)) {
                offenders.add("pom.xml -> " + artifact);
            }
        }
        assertTrue("本模块零 DB、零 aifei-weixin / aifei-pay 依赖、零 Servlet / 微信支付构件引用，违规：" + offenders,
                offenders.isEmpty());
    }

    /**
     * 包边界：{@code cn.aifei.*} 仅在接入包与登记的日志例外文件；第三方类型只在登记的内部实现文件；
     * {@code internal.*} 只允许接入层、内部实现自身与根包两个门面引用。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void g04LayerBoundary() throws IOException {
        Map<String, String> frameworkActual = new LinkedHashMap<String, String>();
        List<String> offenders = new ArrayList<String>();
        Set<String> internalReferenceFiles = new LinkedHashSet<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = stripComments(read(file));
            boolean inAifei = path.contains("/" + AIFEI_DIR);
            boolean inInternal = path.contains("/" + INTERNAL_DIR);
            boolean publicSurface = isPublicSurface(path);
            for (String fqn : imports(code)) {
                if (fqn.startsWith("cn.aifei.")) {
                    if (!inAifei) {
                        String prefix = fqn.startsWith("cn.aifei.log.") ? "cn.aifei.log." : fqn;
                        frameworkActual.put(path, prefix);
                    }
                } else if (!fqn.startsWith("java.") && !fqn.startsWith("javax.")
                        && !fqn.startsWith("cn.hg.aifei.")) {
                    if (publicSurface) {
                        continue;
                    }
                    String matchedPrefix = null;
                    for (String prefix : THIRD_PARTY_ALLOWED.keySet()) {
                        if (fqn.startsWith(prefix)) {
                            matchedPrefix = prefix;
                            break;
                        }
                    }
                    if (matchedPrefix == null) {
                        offenders.add(path + " -> 未登记的第三方依赖 " + fqn);
                        continue;
                    }
                    THIRD_PARTY_ACTUAL.get(matchedPrefix).add(path);
                    if (!THIRD_PARTY_ALLOWED.get(matchedPrefix).contains(path)) {
                        offenders.add(path + " -> " + fqn + "（允许文件：" + THIRD_PARTY_ALLOWED.get(matchedPrefix)
                                + "）");
                    }
                    if (!inInternal) {
                        offenders.add(path + " -> 第三方 import 出现在 internal 之外：" + fqn);
                    }
                }
                if (fqn.startsWith("cn.hg.aifei.ijpay.internal.") && !inInternal && !inAifei) {
                    internalReferenceFiles.add(path);
                    if (!INTERNAL_REFERENCE_ALLOWED.contains(path)) {
                        offenders.add(path + " -> 不得引用 internal：" + fqn);
                    }
                }
            }
            if (!inInternal && !inAifei) {
                if (code.contains("cn.hg.aifei.ijpay.internal.")) {
                    internalReferenceFiles.add(path);
                }
                if (!INTERNAL_REFERENCE_ALLOWED.contains(path) && code.contains("cn.hg.aifei.ijpay.internal.")) {
                    offenders.add(path + " -> 代码中出现 internal 引用");
                }
            }
        }
        assertEquals("cn.aifei.* 的例外登记表必须精确相等，实际为 " + frameworkActual,
                FRAMEWORK_EXCEPTIONS, frameworkActual);
        for (Map.Entry<String, Set<String>> entry : THIRD_PARTY_ACTUAL.entrySet()) {
            String prefix = entry.getKey();
            List<String> excess = new ArrayList<String>();
            for (String path : entry.getValue()) {
                if (!THIRD_PARTY_ALLOWED.get(prefix).contains(path)) {
                    excess.add(path);
                }
            }
            assertTrue(prefix + " 只允许出现在 " + THIRD_PARTY_ALLOWED.get(prefix) + "，越界：" + excess, excess.isEmpty());
        }
        assertAllowedFiles("com.ijpay.paypal.", new LinkedHashSet<String>(Arrays.asList(PAYPAL_CHANNEL_FILE)));
        assertAllowedFiles("com.alibaba.fastjson.",
                new LinkedHashSet<String>(Arrays.asList(MAIN_SOURCE_PREFIX + INTERNAL_DIR + "IjpayJson.java")));
        assertPresent("com.alipay.v3.", MAIN_SOURCE_PREFIX + INTERNAL_DIR + "channels/Alipay3Channel.java");
        assertPresent("com.alipay.api.", MAIN_SOURCE_PREFIX + INTERNAL_DIR + "channels/Alipay2Channel.java");
        assertPresent("com.stripe.", MAIN_SOURCE_PREFIX + INTERNAL_DIR + "channels/StripeChannel.java");
        assertPresent("com.ijpay.paypal.", PAYPAL_CHANNEL_FILE);
        assertPresent("com.alibaba.fastjson.", MAIN_SOURCE_PREFIX + INTERNAL_DIR + "IjpayJson.java");
        assertTrue("internal 引用只允许出现在 " + INTERNAL_REFERENCE_ALLOWED + "，越界：" + offenders,
                offenders.isEmpty());
        assertTrue("门面应对 internal 做转发，实际引用文件：" + internalReferenceFiles,
                !internalReferenceFiles.isEmpty());
    }

    /**
     * 产物字节码 major == 52；源码无 Java 9+ 语法 / 集合工厂；不继承第三方内核类型。
     *
     * @throws IOException 读取源码或产物失败
     */
    @Test
    public void g05Java8AndBytecode() throws IOException {
        List<Path> classFiles = new ArrayList<Path>();
        try (Stream<Path> stream = Files.walk(CLASSES_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".class")).filter(Files::isRegularFile)
                    .forEach(classFiles::add);
        }
        assertFalse("未找到编译产物，测试需在 compile 之后执行：" + CLASSES_ROOT.toAbsolutePath(),
                classFiles.isEmpty());
        List<String> wrongMajor = new ArrayList<String>();
        for (Path classFile : classFiles) {
            int major = majorVersion(Files.readAllBytes(classFile));
            if (major != JAVA8_MAJOR) {
                wrongMajor.add(normalize(classFile) + " -> " + major);
            }
        }
        assertEquals("主 JAR 全部 class 的 major 必须为 " + JAVA8_MAJOR + "，违规：" + wrongMajor,
                new ArrayList<String>(), wrongMajor);

        List<String> offenders = new ArrayList<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = stripComments(read(file));
            for (String fragment : POST_JAVA8_FRAGMENTS) {
                if (code.contains(fragment)) {
                    offenders.add(path + " -> " + fragment);
                }
            }
            for (String fragment : INHERITANCE_FORBIDDEN) {
                if (code.contains(fragment)) {
                    offenders.add(path + " -> " + fragment);
                }
            }
            Matcher matcher = INSTANCEOF_PATTERN.matcher(code);
            if (matcher.find()) {
                offenders.add(path + " -> " + matcher.group());
            }
        }
        assertTrue("不得使用 Java 8 之后的语法 / API，也不得继承第三方内核类型，违规：" + offenders,
                offenders.isEmpty());
    }

    /**
     * 直接依赖集合精确 18 项、无日志门面依赖、exclusion 集合精确 6 项。
     *
     * @throws Exception 解析 pom 失败
     */
    @Test
    public void g06DependencyDiscipline() throws Exception {
        Element project = pomProject();
        Element dependencies = childElement(project, "dependencies");
        assertTrue("pom.xml 必须声明 <dependencies>", dependencies != null);

        Set<String> actual = new LinkedHashSet<String>();
        Set<String> excluded = new LinkedHashSet<String>();
        for (Element dependency : childElements(dependencies, "dependency")) {
            String groupId = childText(dependency, "groupId");
            String artifactId = childText(dependency, "artifactId");
            String scope = childText(dependency, "scope");
            boolean optional = "true".equalsIgnoreCase(childText(dependency, "optional"));
            String effective = scope != null ? scope : (optional ? "optional" : "compile");
            String coordinate = groupId + ":" + artifactId;
            actual.add(coordinate + ":" + effective);
            for (Element exclusions : childElements(dependency, "exclusions")) {
                for (Element exclusion : childElements(exclusions, "exclusion")) {
                    excluded.add(childText(exclusion, "groupId") + ":" + childText(exclusion, "artifactId"));
                }
            }
        }
        assertEquals("直接依赖集合必须精确匹配，实际为 " + actual, EXPECTED_DEPENDENCIES, actual);
        assertEquals("SDK 依赖的 exclusion 集合必须精确匹配，实际为 " + excluded, EXPECTED_EXCLUSIONS, excluded);

        List<String> logging = new ArrayList<String>();
        for (String coordinate : actual) {
            String lower = coordinate.toLowerCase(Locale.ROOT);
            for (String fragment : LOGGING_FRAGMENTS) {
                if (lower.contains(fragment)) {
                    logging.add(coordinate);
                }
            }
        }
        assertTrue("不得直接依赖任何日志门面 / 绑定，违规：" + logging, logging.isEmpty());
    }

    /**
     * 模块内不得出现容器化产物，主源码不得出现入口方法。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void a01NoContainerArtifacts() throws IOException {
        List<String> offenders = new ArrayList<String>();
        try (Stream<Path> stream = Files.walk(MODULE_ROOT)) {
            List<Path> all = new ArrayList<Path>();
            stream.forEach(all::add);
            for (Path path : all) {
                String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
                if (Files.isDirectory(path)) {
                    if (Arrays.asList(CONTAINER_DIR_NAMES).contains(name)) {
                        offenders.add(normalize(path) + "（容器编排目录）");
                    }
                    continue;
                }
                for (String containerFile : CONTAINER_FILE_NAMES) {
                    String marker = containerFile.toLowerCase(Locale.ROOT);
                    if (name.equals(marker) || name.startsWith(marker + "-")
                            || name.startsWith(marker + ".")) {
                        offenders.add(normalize(path));
                    }
                }
                if (name.endsWith(".dockerfile")) {
                    offenders.add(normalize(path));
                }
            }
        }
        assertTrue("不得产出任何容器化产物，违规：" + offenders, offenders.isEmpty());

        List<String> mains = new ArrayList<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            if (stripComments(read(file)).contains(MAIN_METHOD)) {
                mains.add(normalize(file));
            }
        }
        assertTrue("库模块的主源码不得包含入口方法，违规：" + mains, mains.isEmpty());
    }

    /**
     * README / AGENTS / docs 不得包含项目禁用词根。
     *
     * @throws IOException 读取文档失败
     */
    @Test
    public void a02NoForbiddenDocWord() throws IOException {
        List<Path> docs = new ArrayList<Path>();
        docs.add(Paths.get("README.md"));
        docs.add(Paths.get("AGENTS.md"));
        Path docsDir = Paths.get("docs");
        if (Files.isDirectory(docsDir)) {
            try (Stream<Path> stream = Files.walk(docsDir)) {
                stream.filter(p -> p.toString().endsWith(".md")).filter(Files::isRegularFile).forEach(docs::add);
            }
        }
        List<String> offenders = new ArrayList<String>();
        for (Path doc : docs) {
            if (!Files.isRegularFile(doc)) {
                continue;
            }
            String content = read(doc).toLowerCase(Locale.ROOT);
            if (content.contains(FORBIDDEN_WORD)) {
                offenders.add(normalize(doc));
            }
        }
        assertTrue("文档不得包含项目禁用词根，违规：" + offenders, offenders.isEmpty());
    }

    /**
     * 进程级可变全局状态：仅 PayPal 通道文件允许调用 {@code PayPalApiConfigKit} 的登记 / 注销 / 读取方法，
     * 其余主源码不得出现任何 {@code *ApiConfigKit}、{@code ThreadLocal}、默认客户端设置等。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void a03NoGlobalMutableState() throws IOException {
        List<String> offenders = new ArrayList<String>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = maskStringLiterals(stripComments(read(file)));
            for (String fragment : GLOBAL_STATE_FRAGMENTS) {
                if (code.contains(fragment)) {
                    offenders.add(path + " -> " + fragment);
                }
            }
            if (PAYPAL_CHANNEL_FILE.equals(path)) {
                Matcher call = API_CONFIG_KIT_CALL.matcher(code);
                while (call.find()) {
                    String method = call.group(2);
                    if (!PAYPAL_KIT_ALLOWED_METHODS.contains(method)) {
                        offenders.add(path + " -> 不允许的调用 " + call.group());
                    }
                }
            } else {
                Matcher token = API_CONFIG_KIT_TOKEN.matcher(code);
                if (token.find()) {
                    offenders.add(path + " -> " + token.group());
                }
            }
        }
        assertTrue("不得使用进程级可变全局状态（仅 PayPal 通道允许登记 / 注销 / 读取自身配置），违规：" + offenders,
                offenders.isEmpty());
    }

    /**
     * 测试源码零协议地址字面量；主源码的协议地址字面量只允许出现在网关常量文件。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void a04OfflineOnly() throws IOException {
        List<String> testOffenders = new ArrayList<String>();
        for (Path file : javaFiles(TEST_ROOT)) {
            String code = stripComments(read(file)).toLowerCase(Locale.ROOT);
            if (code.contains(HTTPS_MARK) || code.contains(HTTP_MARK)) {
                testOffenders.add(normalize(file));
            }
        }
        assertTrue("测试源码不得出现任何协议地址字面量（单测零联网），违规：" + testOffenders,
                testOffenders.isEmpty());

        List<String> mainOffenders = new ArrayList<String>();
        int gatewayConstants = 0;
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = stripComments(read(file)).toLowerCase(Locale.ROOT);
            int count = countOccurrences(code, HTTPS_MARK);
            if (count == 0) {
                continue;
            }
            if (path.endsWith(GATEWAY_CONSTANTS_FILE)) {
                gatewayConstants = count;
            } else {
                mainOffenders.add(path + " -> " + count);
            }
        }
        assertTrue("主源码的协议地址字面量只允许出现在 " + GATEWAY_CONSTANTS_FILE + "，违规：" + mainOffenders,
                mainOffenders.isEmpty());
        assertEquals("网关常量应恰好两个（沙箱与生产）", 2, gatewayConstants);
    }

    /**
     * 断言某第三方前缀实际出现的文件集合精确等于期望集合。
     *
     * @param prefix  包前缀
     * @param expected 期望文件集合
     */
    private static void assertAllowedFiles(String prefix, Set<String> expected) {
        assertEquals(prefix + " 只允许出现在 " + expected, expected, THIRD_PARTY_ACTUAL.get(prefix));
    }

    /**
     * 断言某第三方前缀确实被期望的文件引用。
     *
     * @param prefix  包前缀
     * @param file    期望出现的文件
     */
    private static void assertPresent(String prefix, String file) {
        Set<String> actual = THIRD_PARTY_ACTUAL.get(prefix);
        assertTrue(prefix + " 应出现在 " + file + "，实际为 " + actual, actual != null && actual.contains(file));
    }

    /**
     * 去掉字符串末尾多余的点号。
     *
     * @param token 原始 token
     * @return 去掉末尾点号后的 token
     */
    private static String stripTrailingDots(String token) {
        String value = token;
        while (value.endsWith(".")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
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
        assertFalse("未扫描到任何 Java 源码：" + root.toAbsolutePath(), files.isEmpty());
        return files;
    }

    /**
     * 列出目录下直接的 {@code .java} 文件名。
     *
     * @param dir 目录
     * @return 文件名集合
     * @throws IOException 遍历目录失败
     */
    private static Set<String> directJavaFileNames(Path dir) throws IOException {
        assertTrue("包目录不存在：" + dir.toAbsolutePath(), Files.isDirectory(dir));
        Set<String> names = new LinkedHashSet<String>();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile).map(p -> p.getFileName().toString())
                    .filter(name -> name.endsWith(".java")).forEach(names::add);
        }
        return names;
    }

    /**
     * 判断路径是否属于公共面（根包直接子文件、client 包或 spi 包的直接子文件）。
     *
     * @param path 归一化后的源码路径
     * @return 属于公共面时 {@code true}
     */
    private static boolean isPublicSurface(String path) {
        if (path.contains(CLIENT_DIR)) {
            return !path.substring(path.lastIndexOf(CLIENT_DIR) + CLIENT_DIR.length()).contains("/");
        }
        if (path.contains(SPI_DIR)) {
            return !path.substring(path.lastIndexOf(SPI_DIR) + SPI_DIR.length()).contains("/");
        }
        int rootIndex = path.lastIndexOf(ROOT_DIR);
        if (rootIndex < 0) {
            return false;
        }
        return !path.substring(rootIndex + ROOT_DIR.length()).contains("/");
    }

    /**
     * 从已剥离注释的代码文本提取全部 import 的全限定名（含 static import）。
     *
     * @param code 代码文本
     * @return 全限定名列表
     */
    private static List<String> imports(String code) {
        List<String> fqns = new ArrayList<String>();
        for (String raw : code.split("\n")) {
            String line = raw.trim();
            if (!line.startsWith("import ")) {
                continue;
            }
            String body = line.substring("import ".length()).trim();
            if (body.startsWith("static ")) {
                body = body.substring("static ".length()).trim();
            }
            int end = body.indexOf(';');
            fqns.add(end >= 0 ? body.substring(0, end).trim() : body);
        }
        return fqns;
    }

    /**
     * 归一化路径分隔符，使断言不受操作系统影响。
     *
     * @param path 路径
     * @return 以 {@code /} 分隔的路径
     */
    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    /**
     * 统计子串出现次数。
     *
     * @param text   文本
     * @param needle 子串
     * @return 次数
     */
    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int index = text.indexOf(needle);
        while (index >= 0) {
            count++;
            index = text.indexOf(needle, index + needle.length());
        }
        return count;
    }

    /**
     * 读取 class 文件的 major version。
     *
     * @param bytes class 文件内容
     * @return major version
     */
    private static int majorVersion(byte[] bytes) {
        assertTrue("class 文件长度异常", bytes.length > 8);
        assertEquals("class 文件魔数必须为 CAFEBABE", (byte) 0xCA, bytes[0]);
        assertEquals("class 文件魔数必须为 CAFEBABE", (byte) 0xFE, bytes[1]);
        return ((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF);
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
     * 解析构建文件。
     *
     * @return {@code <project>} 元素
     * @throws Exception 解析失败
     */
    private static Element pomProject() throws Exception {
        assertTrue("构建文件不存在：" + POM.toAbsolutePath(), Files.isRegularFile(POM));
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        Document document = builder.parse(new File(POM.toAbsolutePath().toString()));
        return document.getDocumentElement();
    }

    /**
     * 取父元素的第一个同名直接子元素。
     *
     * @param parent 父元素
     * @param name   子元素名
     * @return 子元素；不存在时 {@code null}
     */
    private static Element childElement(Element parent, String name) {
        List<Element> elements = childElements(parent, name);
        return elements.isEmpty() ? null : elements.get(0);
    }

    /**
     * 取父元素的全部同名直接子元素。
     *
     * @param parent 父元素
     * @param name   子元素名
     * @return 子元素列表
     */
    private static List<Element> childElements(Element parent, String name) {
        List<Element> elements = new ArrayList<Element>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE && name.equals(node.getNodeName())) {
                elements.add((Element) node);
            }
        }
        return elements;
    }

    /**
     * 取直接子元素的文本内容。
     *
     * @param parent 父元素
     * @param name   子元素名
     * @return 文本；不存在时 {@code null}
     */
    private static String childText(Element parent, String name) {
        Element element = childElement(parent, name);
        return element == null ? null : element.getTextContent().trim();
    }

    /**
     * 以状态机剥离注释，只保留代码文本（含字符串 / 字符字面量的原文）。
     *
     * @param content 源码全文
     * @return 去掉注释后的文本
     */
    private static String stripComments(String content) {
        StringBuilder code = new StringBuilder(content.length());
        int state = STATE_CODE;
        int index = 0;
        int length = content.length();
        while (index < length) {
            char current = content.charAt(index);
            char next = index + 1 < length ? content.charAt(index + 1) : '\0';
            switch (state) {
                case STATE_CODE:
                    if (current == '/' && next == '/') {
                        state = STATE_LINE_COMMENT;
                        index += 2;
                    } else if (current == '/' && next == '*') {
                        state = STATE_BLOCK_COMMENT;
                        index += 2;
                    } else if (current == '"') {
                        state = STATE_STRING;
                        code.append(current);
                        index++;
                    } else if (current == '\'') {
                        state = STATE_CHAR;
                        code.append(current);
                        index++;
                    } else {
                        code.append(current);
                        index++;
                    }
                    break;
                case STATE_LINE_COMMENT:
                    if (current == '\n') {
                        state = STATE_CODE;
                        code.append(current);
                    }
                    index++;
                    break;
                case STATE_BLOCK_COMMENT:
                    if (current == '*' && next == '/') {
                        state = STATE_CODE;
                        index += 2;
                    } else {
                        if (current == '\n') {
                            code.append(current);
                        }
                        index++;
                    }
                    break;
                case STATE_STRING:
                case STATE_CHAR:
                    char terminator = state == STATE_STRING ? '"' : '\'';
                    code.append(current);
                    index++;
                    if (current == '\\' && index < length) {
                        code.append(content.charAt(index));
                        index++;
                    } else if (current == terminator) {
                        state = STATE_CODE;
                    }
                    break;
                default:
                    code.append(current);
                    index++;
                    break;
            }
        }
        return code.toString();
    }

    /**
     * 把已剥离注释的代码中的字符串与字符字面量内容清空（保留引号），避免字面量中的类名或词根干扰扫描。
     *
     * @param code 已剥离注释的代码
     * @return 字面量内容被清空后的代码
     */
    private static String maskStringLiterals(String code) {
        StringBuilder masked = new StringBuilder(code.length());
        int state = STATE_CODE;
        int index = 0;
        int length = code.length();
        while (index < length) {
            char current = code.charAt(index);
            if (state == STATE_CODE) {
                if (current == '"') {
                    state = STATE_STRING;
                    masked.append('"');
                } else if (current == '\'') {
                    state = STATE_CHAR;
                    masked.append('\'');
                } else {
                    masked.append(current);
                }
                index++;
                continue;
            }
            char terminator = state == STATE_STRING ? '"' : '\'';
            index++;
            if (current == '\\' && state == STATE_STRING) {
                index++;
                continue;
            }
            if (current == terminator) {
                state = STATE_CODE;
                masked.append(terminator);
            }
        }
        return masked.toString();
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
