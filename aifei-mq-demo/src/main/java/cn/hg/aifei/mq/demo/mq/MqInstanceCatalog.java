/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.demo.mq;

import cn.aifei.eco.arch.Out;
import cn.aifei.eco.arch.OutCode;
import cn.hg.aifei.mq.MqClient;
import cn.hg.aifei.mq.MqKit;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * 实例清单：demo 侧唯一的实例枚举点，也是 {@code instance} 参数<b>唯一</b>的校验点。
 *
 * <p>实例清单 = 主实例 {@code __MAIN__}（恒在首位，配置走根级 {@code mq.*}）+ {@code mq.names} 声明的命名实例
 * （配置走 {@code mq.<name>.*}，按声明顺序）。清单与类型由 demo 自读自身配置得出（{@code mq.names} 按逗号切分、
 * {@code mq[.<name>].type} 未配置时按公开约定回落 {@code memory}），只用于展示；名字是否可用最终以公共
 * {@link MqKit#use(String)} 为准。</p>
 *
 * <p>错误码与文案也只在本类定义：参数非法（空白 / 含 {@code .}、{@code =}、{@code :}、空白字符 / 保留名 /
 * 未在清单中）为 {@code 10001}，应用未装配为 {@code 90000}。调用方（{@code MqDemoService}）只写
 * {@code if (!it.ok()) return it.toOut();}，不得自写校验。</p>
 */
public final class MqInstanceCatalog {

    /**
     * 主实例名；编译期常量，可直接用作 {@code @Para(defaultValue = ...)}。
     */
    public static final String MAIN = "__MAIN__";

    /**
     * 配置键根前缀（公开配置约定）：主实例为 {@code mq}，命名实例为 {@code mq.<name>}。
     */
    private static final String ROOT_PREFIX = "mq";

    /**
     * 声明命名实例的配置键，逗号分隔。
     */
    private static final String NAMES_KEY = ROOT_PREFIX + ".names";

    /**
     * 未配置后端类型时展示的默认类型（公开配置约定）。
     */
    private static final String DEFAULT_TYPE = "memory";

    /**
     * 全部配置项；由 {@link #init(Properties)} 在装配早期写入，之后只读。
     */
    private static volatile Properties properties;

    /**
     * 禁止创建工具类实例。
     */
    private MqInstanceCatalog() {
    }

    /**
     * 注入配置项；由 {@code DemoAppConfig.config(Settings)} 在注解装配阶段调用，重复调用即覆盖。
     *
     * @param props 全部配置项
     */
    public static void init(Properties props) {
        properties = props;
    }

    /**
     * 返回实例名清单：主实例在首，其后按 {@code mq.names} 声明顺序；未配置时只含主实例。
     *
     * @return 实例名副本；至少含主实例
     */
    public static List<String> names() {
        List<String> names = new ArrayList<String>();
        names.add(MAIN);
        Properties props = properties;
        if (props == null) {
            return names;
        }
        String raw = props.getProperty(NAMES_KEY);
        if (raw == null) {
            return names;
        }
        for (String item : raw.split(",")) {
            String name = item.trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return names;
    }

    /**
     * 返回实例明细清单；逐项判定类型与就绪状态，某实例未装配只体现为 {@code ready=false}。
     *
     * @return 实例明细副本；不为 {@code null}，不为空（至少含主实例）
     */
    public static List<Instance> list() {
        List<String> names = names();
        List<Instance> instances = new ArrayList<Instance>(names.size());
        for (String name : names) {
            instances.add(describe(name));
        }
        return instances;
    }

    /**
     * 校验并解析 {@code instance} 参数——本 demo 唯一的校验点。
     *
     * <p>{@code null} 视为省略参数，落到主实例；其余取值不在清单中即为非法，在清单中则经公共
     * {@link MqKit#use(String)} 取客户端判定是否已装配。</p>
     *
     * @param raw 请求传入的原始参数值；{@code null} 表示省略
     * @return 解析结果；失败时 {@link Instance#ok()} 为 {@code false}，由调用方直接回 {@link Instance#toOut()}
     */
    public static Instance resolve(String raw) {
        String name = raw == null ? MAIN : raw;
        if (!names().contains(name)) {
            return invalid(raw, name);
        }
        Instance instance = describe(name);
        if (!instance.ready) {
            instance.errorCode = OutCode.FAIL.code();
            instance.errorMsg = "MQ 尚未装配完成，请确认 config(Plugins) 已注册 MqPlugin";
        }
        return instance;
    }

    /**
     * 清空缓存的配置引用，仅供测试与重启演练。
     */
    public static void reset() {
        properties = null;
    }

    /**
     * 组装单个实例的明细；本方法不抛异常。
     *
     * @param name 实例名
     * @return 实例明细
     */
    private static Instance describe(String name) {
        Instance instance = new Instance(name);
        instance.type = typeOf(name);
        try {
            instance.client = MqKit.use(name);
        } catch (RuntimeException e) {
            instance.client = null;
        }
        instance.ready = instance.client != null;
        return instance;
    }

    /**
     * 组装一个参数校验失败的实例明细。
     *
     * @param raw 请求原始参数值
     * @param name 实际参与校验的实例名
     * @return 携带 {@code 10001} 的实例明细
     */
    private static Instance invalid(String raw, String name) {
        Instance instance = new Instance(raw == null ? MAIN : raw);
        instance.errorCode = OutCode.INVALID_PARAM.code();
        instance.errorMsg = "未知实例: " + name + "，可用实例: " + names();
        return instance;
    }

    /**
     * 读取某个实例配置的后端类型；未配置或只含空白时取默认类型。
     *
     * @param name 实例名
     * @return 后端类型；不为 {@code null}
     */
    private static String typeOf(String name) {
        Properties props = properties;
        if (props == null) {
            return DEFAULT_TYPE;
        }
        String raw = props.getProperty(prefixOf(name) + ".type");
        return (raw == null || raw.trim().isEmpty()) ? DEFAULT_TYPE : raw.trim();
    }

    /**
     * 由实例名派生配置键前缀：主实例为 {@code mq}，命名实例为 {@code mq.<name>}。
     *
     * @param name 实例名
     * @return 配置键前缀
     */
    private static String prefixOf(String name) {
        return MAIN.equals(name) ? ROOT_PREFIX : ROOT_PREFIX + "." + name;
    }

    /**
     * 单个实例的明细：实例名、配置前缀、后端类型、就绪状态与已装配的消息客户端。
     *
     * <p>失败时携带错误码与文案，由 {@link #toOut()} 直接转成端点响应，避免每个端点各写一套校验与文案。</p>
     */
    public static final class Instance {

        private final String instanceName;

        private String type;

        private final String configPrefix;

        private final boolean main;

        private boolean ready;

        private MqClient client;


        private int errorCode;

        private String errorMsg;

        private Instance(String instanceName) {
            this.instanceName = instanceName;
            this.configPrefix = prefixOf(instanceName);
            this.main = MAIN.equals(instanceName);
        }

        /**
         * 返回实例名。
         *
         * @return 实例名
         */
        public String instanceName() {
            return instanceName;
        }

        /**
         * 返回该实例配置的后端类型。
         *
         * @return 后端类型；配置异常时为 {@code null}
         */
        public String type() {
            return type;
        }

        /**
         * 返回该实例的配置键前缀。
         *
         * @return {@code mq}（主实例）或 {@code mq.<name>}
         */
        public String configPrefix() {
            return configPrefix;
        }

        /**
         * 是否主实例。
         *
         * @return 主实例返回 {@code true}
         */
        public boolean main() {
            return main;
        }

        /**
         * 是否已装配（消息客户端可取用）。
         *
         * @return 已装配返回 {@code true}
         */
        public boolean ready() {
            return ready;
        }

        /**
         * 返回该实例的消息客户端。
         *
         * @return 消息客户端；未装配时为 {@code null}
         */
        public MqClient client() {
            return client;
        }

        /**
         * 返回错误码。
         *
         * @return {@code 0} 表示可用；{@code 10001} 参数非法；{@code 90000} 未装配
         */
        public int errorCode() {
            return errorCode;
        }

        /**
         * 返回错误文案。
         *
         * @return 错误文案；可用时为 {@code null}
         */
        public String errorMsg() {
            return errorMsg;
        }

        /**
         * 是否可用。
         *
         * @return 校验通过且已装配返回 {@code true}
         */
        public boolean ok() {
            return errorCode == OutCode.OK.code();
        }

        /**
         * 把失败原因转成端点响应；仅在本实例不可用时调用。
         *
         * @return 携带错误码与文案的响应
         */
        public Out toOut() {
            if (errorCode == OutCode.INVALID_PARAM.code()) {
                return Out.fail(OutCode.INVALID_PARAM).msg(errorMsg);
            }
            return Out.fail(errorMsg);
        }
    }
}
