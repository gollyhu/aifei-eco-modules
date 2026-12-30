/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.aifei;

import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityRule;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import com.alibaba.csp.sentinel.slots.system.SystemRule;
import com.alibaba.csp.sentinel.slots.system.SystemRuleManager;
import com.alibaba.fastjson2.JSONException;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次性加载的入参校验与覆盖语义：
 *  - 空 / 空白 / {@code "null"} / 语法错误的输入统一拒绝为 {@link IllegalArgumentException}；
 *  - 某类规则的键存在即覆盖（空数组清空该类规则），键缺省保留该类规则现状；
 *  - fastjson2 缺失时给出可读异常而非 {@code NoClassDefFoundError}。
 *
 * <p>每个用例前后都把五类规则的注册表清空，故用例之间无顺序依赖，可重复执行。</p>
 */
public class SentinelRuleLoaderTest {

    private static final String RESOURCE = "sentinel.rule.loader.test";

    /** 每个用例前清空五类规则，避免用例间状态残留。 */
    @Before
    public void resetBeforeCase() {
        clearAllRules();
    }

    /** 每个用例后清空五类规则，避免用例间状态残留。 */
    @After
    public void resetAfterCase() {
        clearAllRules();
    }

    /** 空串与纯空白 JSON 一律拒绝。 */
    @Test
    public void blankJsonIsRejected() {
        assertRejected("");
        assertRejected("   ");
    }

    /** 字面量 {@code null} 解析结果为空，同样拒绝，不当作「无规则」静默放行。 */
    @Test
    public void nullLiteralJsonIsRejected() {
        assertRejected("null");
    }

    /**
     * 语法错误统一收敛为 {@link IllegalArgumentException}，底层解析异常只作为 cause 保留。
     */
    @Test
    public void malformedJsonIsRejected() {
        try {
            SentinelRuleLoader.load("not-a-json");
            Assert.fail("语法错误的 JSON 应被拒绝");
        } catch (IllegalArgumentException expected) {
            Assert.assertTrue("cause 应为底层 JSON 解析异常",
                    expected.getCause() instanceof JSONException);
        }
    }

    /** 某类规则键存在且为空数组时清空该类规则。 */
    @Test
    public void emptyFlowRuleArrayClearsExistingFlowRules() {
        SentinelRuleLoader.load(flowRulesJson(10));
        Assert.assertEquals("前置条件：应已加载 1 条 flowRules", 1, FlowRuleManager.getRules().size());

        SentinelRuleLoader.load("{\"flowRules\":[]}");

        Assert.assertTrue("空数组应清空该类规则", FlowRuleManager.getRules().isEmpty());
    }

    /** 键缺省时保留该类规则现状，键存在时覆盖该类规则。 */
    @Test
    public void missingKeyKeepsExistingRulesOfThatType() {
        List<DegradeRule> degradeRules = new ArrayList<DegradeRule>();
        degradeRules.add(new DegradeRule(RESOURCE)
                .setGrade(RuleConstant.DEGRADE_GRADE_EXCEPTION_COUNT)
                .setCount(5)
                .setTimeWindow(10));
        DegradeRuleManager.loadRules(degradeRules);
        Assert.assertEquals("前置条件：应已加载 1 条 degradeRules", 1, DegradeRuleManager.getRules().size());

        SentinelRuleLoader.load(flowRulesJson(10));

        Assert.assertEquals("键缺省时该类规则不得被清空", 1, DegradeRuleManager.getRules().size());
        Assert.assertEquals("键存在时该类规则应被加载", 1, FlowRuleManager.getRules().size());
    }

    /** 以不委托系统类加载器的类加载器模拟 fastjson2 缺失，应抛带依赖坐标提示的 IllegalStateException。 */
    @Test
    public void missingFastjsonFailsFastWithReadableMessage() {
        ClassLoader withoutFastjson = new ClassLoader((ClassLoader) null) {
        };
        try {
            SentinelRuleLoader.ensureFastjson(withoutFastjson);
            Assert.fail("缺少 fastjson2 应抛 IllegalStateException");
        } catch (IllegalStateException expected) {
            Assert.assertTrue("消息应提示 fastjson2，实际：" + expected.getMessage(),
                    expected.getMessage().contains("fastjson2"));
        }
    }

    /** 生成只含一条 flowRules 的规则 JSON。 */
    private static String flowRulesJson(double count) {
        return "{\"flowRules\":[{\"resource\":\"" + RESOURCE + "\",\"grade\":" + RuleConstant.FLOW_GRADE_QPS
                + ",\"count\":" + count + "}]}";
    }

    /** 断言非法 JSON 被拒绝且异常带消息。 */
    private static void assertRejected(String json) {
        try {
            SentinelRuleLoader.load(json);
            Assert.fail("应拒绝非法 JSON: [" + json + "]");
        } catch (IllegalArgumentException expected) {
            Assert.assertNotNull(expected.getMessage());
        }
    }

    /** 以空列表重置五类规则管理器。 */
    private static void clearAllRules() {
        FlowRuleManager.loadRules(new ArrayList<FlowRule>());
        DegradeRuleManager.loadRules(new ArrayList<DegradeRule>());
        SystemRuleManager.loadRules(new ArrayList<SystemRule>());
        ParamFlowRuleManager.loadRules(new ArrayList<ParamFlowRule>());
        AuthorityRuleManager.loadRules(new ArrayList<AuthorityRule>());
    }
}
