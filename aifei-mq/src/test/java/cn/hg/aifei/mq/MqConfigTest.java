/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.mq.internal.MqConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * {@link MqConfig} 的默认值、类型白名单校验、实例前缀与后端专有键读取（含取值区间校验），
 * {@code mq.names} 的解析与校验，以及「已删除的调优键不再被主源码读取」的源码扫描。
 */
public class MqConfigTest {

    /**
     * 白名单取本地字面集合：本类只验证校验逻辑，不依赖真实后端的类型全集。
     */
    private static final Set<String> REGISTERED =
            Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(MqConfig.DEFAULT_TYPE, "rocketmq")));

    /**
     * 主实例名，本类用例中反复用作实例名入参。
     */
    private static final String MAIN = MqConfig.MAIN_INSTANCE_NAME;

    /**
     * 扫描对象：主源码根目录，相对模块根（故本测试必须在 {@code aifei-mq} 根目录内执行）。
     */
    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    /**
     * 极简重设计后已删除的 22 个调优配置键中，kafka 的 {@code client-id} 由 {@link #CLIENT_ID_KEY} 单独校验；
     * 其余 21 处读取（{@code rabbitmq} 4 / {@code mqtt} 4 / {@code mqtt5} 5 / {@code kafka} 4 /
     * {@code redisstream} 4）按字面量去重后为下列 15 个。这些键不再被主源码读取，配置中残留时按未知键静默忽略，
     * 故其带引号的键字面量不得再出现在任何主源码文件中。
     */
    private static final Set<String> REMOVED_TUNING_KEYS = new LinkedHashSet<>(Arrays.asList(
            "connection-timeout-millis", "auto-reconnect", "network-recovery-interval-millis", "topology-recovery",
            "keep-alive-seconds", "connection-timeout-seconds", "reconnect-delay-max-millis",
            "reconnect-delay-millis", "request-timeout-ms", "reconnect-backoff-ms", "retry-backoff-ms",
            "poll-timeout-ms", "count", "block-ms", "timeout-millis"
    ));

    /**
     * 仍合法保留的后端键：{@code client-id} 是 MQTT 会话标识，只允许两个 MQTT 实现读取。
     */
    private static final String CLIENT_ID_KEY = "client-id";

    /**
     * {@code client-id} 键唯一允许出现的两个主源码文件（相对 {@code src/main/java}）。
     */
    private static final Set<String> CLIENT_ID_OWNERS = new LinkedHashSet<>(Arrays.asList(
            "cn/hg/aifei/mq/mqtt/MqttMessageBus.java",
            "cn/hg/aifei/mq/mqtt5/Mqtt5MessageBus.java"
    ));

    /**
     * 未配置 {@code mq.type} 时取默认内存后端；主实例前缀为根级 {@code mq}。
     */
    @Test
    public void shouldDefaultToMemoryWhenTypeAbsent() {
        MqConfig config = MqConfig.parse(new Properties(), REGISTERED, MAIN);

        assertEquals(MqConfig.DEFAULT_TYPE, config.type());
        assertEquals(MqConfig.ROOT_PREFIX, config.prefix());
    }

    /**
     * 显式配置后端类型时按配置取值。
     */
    @Test
    public void shouldUseConfiguredType() {
        MqConfig config = MqConfig.parse(props(MqConfig.TYPE_KEY, "memory"), REGISTERED, MAIN);

        assertEquals("memory", config.type());
        assertEquals("mq", config.prefix());
    }

    /**
     * {@code mq.type} 只含空白时视为未配置，回落到默认类型。
     */
    @Test
    public void shouldDefaultWhenTypeBlank() {
        MqConfig config = MqConfig.parse(props(MqConfig.TYPE_KEY, "   "), REGISTERED, MAIN);

        assertEquals(MqConfig.DEFAULT_TYPE, config.type());
    }

    /**
     * 命名实例读自己的 {@code mq.<name>.type}；未配置时同样回落到默认类型，前缀为 {@code mq.<name>}。
     */
    @Test
    public void shouldParseNamedInstance() {
        MqConfig defaulted = MqConfig.parse(new Properties(), REGISTERED, "orders");
        assertEquals(MqConfig.DEFAULT_TYPE, defaulted.type());
        assertEquals("mq.orders", defaulted.prefix());

        MqConfig configured = MqConfig.parse(
                props("mq.orders.type", "memory", "mq.orders.memory.endpoint", "orders-host"),
                REGISTERED, "orders");
        assertEquals("memory", configured.type());
        assertEquals("mq.orders", configured.prefix());
        assertEquals("orders-host", configured.get("endpoint"));
    }

    /**
     * 未注册的后端类型必须立即失败，主实例与命名实例同理；异常消息指明类型并给出补齐依赖的提示。
     */
    @Test
    public void shouldRejectUnregisteredType() {
        Properties properties = props(MqConfig.TYPE_KEY, "nosuch");
        Properties namedProperties = props("mq.orders.type", "nosuch");

        MqException main = assertThrows(MqException.class,
                () -> MqConfig.parse(properties, REGISTERED, MAIN));
        assertTrue("消息应含 mq.type=nosuch，实际：" + main.getMessage(),
                main.getMessage().contains("mq.type=nosuch"));
        assertTrue("消息应提示排查取值与客户端依赖，实际：" + main.getMessage(),
                main.getMessage().contains("client dependency"));

        assertThrows(MqException.class,
                () -> MqConfig.parse(properties, Collections.singleton("memory"), MAIN));
        assertThrows(MqException.class, () -> MqConfig.parse(namedProperties, REGISTERED, "orders"));
    }

    /**
     * 必填入参为 {@code null} 时失败。
     */
    @Test
    public void shouldRejectNullArguments() {
        assertThrows(IllegalArgumentException.class, () -> MqConfig.parse(null, REGISTERED, MAIN));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parse(new Properties(), null, MAIN));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parse(new Properties(), REGISTERED, null));
    }

    /**
     * 后端专有键经 {@code get} 读取，键名由实例前缀与类型拼装，未配置时返回 {@code null}。
     */
    @Test
    public void shouldReadBackendRelativeKeys() {
        MqConfig config = MqConfig.parse(props("mq.memory.endpoint", "local"), REGISTERED, MAIN);

        assertEquals("local", config.get("endpoint"));
        assertNull(config.get("missing"));
    }

    /**
     * 常量取值与设计契约一致。
     */
    @Test
    public void shouldExposeContractConstants() {
        assertEquals("mq", MqConfig.ROOT_PREFIX);
        assertEquals("mq.type", MqConfig.TYPE_KEY);
        assertEquals("mq.names", MqConfig.NAMES_KEY);
        assertEquals("memory", MqConfig.DEFAULT_TYPE);
        assertEquals("__MAIN__", MqConfig.MAIN_INSTANCE_NAME);
    }

    /**
     * {@code mq.names} 逐项去空白后按声明顺序解析；未配置时返回空列表。
     */
    @Test
    public void shouldParseInstanceNames() {
        assertTrue(MqConfig.parseInstanceNames(new Properties(), MqConfig.NAMES_KEY).isEmpty());
        assertTrue(MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "   "), MqConfig.NAMES_KEY).isEmpty());

        List<String> names = MqConfig.parseInstanceNames(
                props(MqConfig.NAMES_KEY, " orders , payments "), MqConfig.NAMES_KEY);

        assertEquals(2, names.size());
        assertEquals("orders", names.get(0));
        assertEquals("payments", names.get(1));
    }

    /**
     * {@code mq.names} 出现空白项、非法名、保留名、主实例名或重名时失败。
     */
    @Test
    public void shouldRejectInvalidInstanceNames() {
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "orders,,payments"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "orders,"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "orders,orders"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "type"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "names"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "__MAIN__"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "a.b"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "a:b"), MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(props(MqConfig.NAMES_KEY, "a b"), MqConfig.NAMES_KEY));
    }

    /**
     * {@code mq.names} 解析的入参为 {@code null} 时失败。
     */
    @Test
    public void shouldRejectNullArgumentsForInstanceNames() {
        assertThrows(IllegalArgumentException.class, () -> MqConfig.parseInstanceNames(null, MqConfig.NAMES_KEY));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(new Properties(), null));
        assertThrows(IllegalArgumentException.class,
                () -> MqConfig.parseInstanceNames(new Properties(), "  "));
    }

    /**
     * 类型化读取与取值校验：合法取值按字面量解析、缺省回落默认值或 {@code null}、非法取值与越界取值一律失败。
     */
    @Test
    public void shouldReadTypedValuesAndRejectIllegalOnes() {
        MqConfig config = MqConfig.parse(props(
                "mq.memory.text", "  hello  ",
                "mq.memory.blank", "   ",
                "mq.memory.on", "TRUE",
                "mq.memory.off", "false",
                "mq.memory.bad-flag", "yes",
                "mq.memory.number", "42",
                "mq.memory.bad-number", "4x",
                "mq.memory.big", "9000000000",
                "mq.memory.bad-big", "1.5",
                "mq.memory.negative", "-1"), REGISTERED, MAIN);

        assertEquals("hello", config.textValue("text"));
        assertNull(config.textValue("missing"));
        assertNull(config.textValue("blank"));
        assertEquals("fallback", config.stringValue("missing", "fallback"));
        assertEquals("hello", config.stringValue("text", "fallback"));
        assertTrue(config.booleanValue("on", false));
        assertFalse(config.booleanValue("off", true));
        assertTrue(config.booleanValue("missing", true));
        assertEquals(42, config.intValue("number", 0, 0, Integer.MAX_VALUE));
        assertEquals(7, config.intValue("missing", 7, 0, Integer.MAX_VALUE));
        assertEquals(9000000000L, config.longValue("big", 0L, 0L, Long.MAX_VALUE));
        assertEquals(7L, config.longValue("missing", 7L, 0L, Long.MAX_VALUE));

        assertThrows(IllegalArgumentException.class, () -> config.booleanValue("bad-flag", false));
        assertThrows(IllegalArgumentException.class, () -> config.intValue("bad-number", 0, 0, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> config.longValue("bad-big", 0L, 0L, Long.MAX_VALUE));

        IllegalArgumentException outOfIntRange = assertThrows(IllegalArgumentException.class,
                () -> config.intValue("number", 0, 50, 100));
        assertTrue("越界消息应含类型、区间与键值，实际：" + outOfIntRange.getMessage(),
                outOfIntRange.getMessage().contains("memory config value must be within 50-100: number=42"));
        assertThrows(IllegalArgumentException.class,
                () -> config.intValue("negative", 0, 0, Integer.MAX_VALUE));
        IllegalArgumentException outOfLongRange = assertThrows(IllegalArgumentException.class,
                () -> config.longValue("big", 0L, 1L, 100L));
        assertTrue("越界消息应含类型、区间与键值，实际：" + outOfLongRange.getMessage(),
                outOfLongRange.getMessage().contains("memory config value must be within 1-100: big=9000000000"));
    }

    /**
     * 已删除的调优键被静默忽略：扫描 {@code src/main/java} 下全部 {@code .java} 源码文本，这些键不得再以
     * 带引号的键字面量出现；唯一保留的 {@code client-id} 也只允许出现在两个 MQTT 实现里（{@code kafka} 等
     * 其它后端不得读取）。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void shouldNotReadRemovedTuningKeys() throws IOException {
        List<String> violations = new ArrayList<>();
        Set<String> clientIdOwners = new LinkedHashSet<>();
        for (Path file : sourceFiles()) {
            String code = read(file);
            String relative = relativePath(file);
            for (String key : REMOVED_TUNING_KEYS) {
                if (code.contains("\"" + key + "\"")) {
                    violations.add(relative + " 读取了已删除的调优键 " + key);
                }
            }
            if (code.contains("\"" + CLIENT_ID_KEY + "\"")) {
                if (CLIENT_ID_OWNERS.contains(relative)) {
                    clientIdOwners.add(relative);
                } else {
                    violations.add(relative + " 读取了仅属于 MQTT 实现的键 " + CLIENT_ID_KEY);
                }
            }
        }

        assertTrue("已删除的调优键不得再被主源码读取，违规：" + violations, violations.isEmpty());
        assertEquals("client-id 应仍只由两个 MQTT 实现读取，实际：" + clientIdOwners,
                CLIENT_ID_OWNERS, clientIdOwners);
    }

    /**
     * 收集主源码下全部 Java 文件，作为扫描对象。
     *
     * @return Java 源码文件列表
     * @throws IOException 遍历目录失败
     */
    private static List<Path> sourceFiles() throws IOException {
        assertTrue("源码目录不存在，测试需在模块根目录执行：" + SOURCE_ROOT.toAbsolutePath(),
                Files.exists(SOURCE_ROOT));
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(SOURCE_ROOT)) {
            stream.filter(path -> path.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        assertFalse("未扫描到任何 Java 源码", files.isEmpty());
        return files;
    }

    /**
     * 取源码文件相对 {@code src/main/java} 的路径，并统一以 {@code /} 分隔，使断言不受操作系统影响。
     *
     * @param file 源码文件
     * @return 归一化后的相对路径
     */
    private static String relativePath(Path file) {
        return SOURCE_ROOT.relativize(file).toString().replace('\\', '/');
    }

    /**
     * 以 UTF-8 读取源码文本。
     *
     * @param file 源码文件
     * @return 源码全文
     * @throws IOException 读取失败
     */
    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    /**
     * 构造键值对配置；交替出现的键与值。
     *
     * @param keyValues 交替出现的键与值
     * @return 配置
     */
    private static Properties props(String... keyValues) {
        Properties properties = new Properties();
        for (int i = 0; i < keyValues.length; i += 2) {
            properties.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return properties;
    }
}
