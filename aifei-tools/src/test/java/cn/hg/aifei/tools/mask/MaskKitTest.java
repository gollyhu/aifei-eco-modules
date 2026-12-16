/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.mask;

import org.junit.Test;

import java.util.function.UnaryOperator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 脱敏注册表门面测试。
 *
 * <p>覆盖：register/replace/use 三态、默认规则初始在册且不可删、name/fn 为 null 抛异常、
 * 九条具名默认规则全部示例与 null/空串口径、replace 后具名方法跟随新规则。</p>
 */
public class MaskKitTest {

    @Test
    public void register_thenUse_appliesNewRule() {
        String name = "qa_rule_register";
        UnaryOperator<String> fn = new UnaryOperator<String>() {
            public String apply(String v) {
                return "<" + v + ">";
            }
        };
        MaskKit.register(name, fn);
        assertEquals("<abc>", MaskKit.use(name).apply("abc"));
    }

    @Test
    public void register_duplicateName_throws() {
        String name = "qa_rule_dup";
        MaskKit.register(name, new UnaryOperator<String>() {
            public String apply(String v) { return v; }
        });
        try {
            MaskKit.register(name, new UnaryOperator<String>() {
                public String apply(String v) { return v; }
            });
            fail("重复 register 应抛 MaskException");
        } catch (MaskException e) {
            assertEquals("mask: rule \"" + name + "\" already registered", e.getMessage());
        }
    }

    @Test
    public void replace_missingRule_throws() {
        try {
            MaskKit.replace("qa_no_such_rule", new UnaryOperator<String>() {
                public String apply(String v) { return v; }
            });
            fail("replace 不存在的规则应抛 MaskException");
        } catch (MaskException e) {
            assertEquals("mask: rule \"qa_no_such_rule\" is not registered", e.getMessage());
        }
    }

    @Test
    public void use_missingRule_throws() {
        try {
            MaskKit.use("qa_never_registered");
            fail("use 未注册规则应抛 MaskException");
        } catch (MaskException e) {
            assertEquals("mask: rule \"qa_never_registered\" is not registered", e.getMessage());
        }
    }

    @Test
    public void defaultRules_registeredAndCannotBeReRegistered() {
        String[] defaults = {"phone", "idCard", "bankCard", "email", "name",
                "fixedPhone", "password", "address", "ip"};
        for (String name : defaults) {
            assertNotNull("默认规则须初始在册: " + name, MaskKit.use(name));
        }
        // 默认规则不可删：再次 register 同名必然冲突失败
        try {
            MaskKit.register("phone", new UnaryOperator<String>() {
                public String apply(String v) { return v; }
            });
            fail("默认规则不可重复注册（不可删）");
        } catch (MaskException e) {
            assertEquals("mask: rule \"phone\" already registered", e.getMessage());
        }
    }

    @Test
    public void nullNameOrFunction_throws() {
        UnaryOperator<String> fn = new UnaryOperator<String>() {
            public String apply(String v) { return v; }
        };
        try {
            MaskKit.register(null, fn);
            fail("name 为 null 应抛");
        } catch (MaskException e) {
            assertEquals("mask: rule name must not be null", e.getMessage());
        }
        try {
            MaskKit.register("qa_nullfn", null);
            fail("fn 为 null 应抛");
        } catch (MaskException e) {
            assertEquals("mask: mask function must not be null", e.getMessage());
        }
        try {
            MaskKit.use(null);
            fail("use(null) 应抛");
        } catch (MaskException e) {
            assertEquals("mask: rule name must not be null", e.getMessage());
        }
    }

    @Test
    public void replaceDefault_ruleMaskKitFollowsNewImplementation() {
        final String name = "qa_follow_rule_v2";
        MaskKit.register(name, new UnaryOperator<String>() {
            public String apply(String v) { return "old:" + v; }
        });
        assertEquals("old:abc", MaskKit.use(name).apply("abc"));
        MaskKit.replace(name, new UnaryOperator<String>() {
            public String apply(String v) { return "new:" + v; }
        });
        assertEquals("new:abc", MaskKit.use(name).apply("abc"));
    }

    @Test
    public void replaceExistingDefault_maskXxxFollows() {
        UnaryOperator<String> original = MaskKit.use("phone");
        try {
            MaskKit.replace("phone", new UnaryOperator<String>() {
                public String apply(String v) { return "REPLACED:" + v; }
            });
            // 关键契约：MaskKit.maskPhone 转发注册表，replace 后自动跟随
            assertEquals("REPLACED:13800138000", MaskKit.maskPhone("13800138000"));
            assertEquals("REPLACED:13800138000", MaskKit.use("phone").apply("13800138000"));
        } finally {
            MaskKit.replace("phone", original); // 还原默认规则，避免测试间串扰
        }
        assertEquals("138****8000", MaskKit.maskPhone("13800138000"));
    }

    @Test
    public void namedRules_nullToNull_emptyToEmpty() {
        assertNull(MaskKit.maskPhone(null));
        assertEquals("", MaskKit.maskPhone(""));
        assertNull(MaskKit.maskIdCard(null));
        assertEquals("", MaskKit.maskIdCard(""));
        assertNull(MaskKit.maskBankCard(null));
        assertEquals("", MaskKit.maskBankCard(""));
        assertNull(MaskKit.maskEmail(null));
        assertEquals("", MaskKit.maskEmail(""));
        assertNull(MaskKit.maskName(null));
        assertEquals("", MaskKit.maskName(""));
        assertNull(MaskKit.maskFixedPhone(null));
        assertEquals("", MaskKit.maskFixedPhone(""));
        assertNull(MaskKit.maskPassword(null));
        assertEquals("", MaskKit.maskPassword(""));
        assertNull(MaskKit.maskAddress(null));
        assertEquals("", MaskKit.maskAddress(""));
        assertNull(MaskKit.maskIp(null));
        assertEquals("", MaskKit.maskIp(""));
    }

    @Test
    public void namedRules_allExamples() {
        assertEquals("138****8000", MaskKit.maskPhone("13800138000"));
        assertEquals("110101********1234", MaskKit.maskIdCard("110101199001011234"));
        assertEquals("622202*********0123", MaskKit.maskBankCard("6222021234567890123"));
        assertEquals("z******n@example.com", MaskKit.maskEmail("zhangsan@example.com"));
        assertEquals("张**", MaskKit.maskName("张三丰"));
        assertEquals("0571-****6666", MaskKit.maskFixedPhone("0571-88886666"));
        assertEquals("******", MaskKit.maskPassword("abc123"));
        assertEquals("浙江省杭州市******", MaskKit.maskAddress("浙江省杭州市金城坊街2号"));
        assertEquals("192.*.*.*", MaskKit.maskIp("192.168.2.1"));
    }

    @Test
    public void maskFixedPhone_noDash_degradesToFirst4Last4() {
        assertEquals("0571****6666", MaskKit.maskFixedPhone("057188886666"));
    }

    @Test
    public void maskPassword_constantLength() {
        assertEquals("******", MaskKit.maskPassword("a"));
        assertEquals("******", MaskKit.maskPassword("aVeryLongPasswordValue"));
    }

    @Test
    public void maskAddress_shortValue_allMasked() {
        assertEquals("***", MaskKit.maskAddress("北京市"));
        assertEquals("******", MaskKit.maskAddress("123456"));
        assertEquals("123456*", MaskKit.maskAddress("1234567"));
    }

    @Test
    public void maskIp_ipv4AndIpv6Compressed() {
        assertEquals("192.*.*.*", MaskKit.maskIp("192.168.2.1"));
        assertEquals("2001:*:*:*:*:*:*:*", MaskKit.maskIp("2001:db8:85a3::8a2e:370:7334"));
    }

    @Test
    public void maskIp_ipv6CompressedAndExpanded_equivalent() {
        // 权威向量：压缩式与两种展开写法结果须逐字相同（首段 + 7 个 *）
        String compressed = MaskKit.maskIp("2001:db8:85a3::8a2e:370:7334");
        String expandedShort = MaskKit.maskIp("2001:db8:85a3:0:0:8a2e:370:7334");
        String expandedPadded = MaskKit.maskIp("2001:0db8:85a3:0000:0000:8a2e:0370:7334");
        assertEquals(expandedShort, compressed);
        assertEquals("逐段补全式须与压缩式结果逐字相同", compressed, expandedPadded);
        assertEquals("2001:*:*:*:*:*:*:*", compressed);
        assertEquals("2001:*:*:*:*:*:*:*", expandedPadded);
        assertEquals("掩码数应为 7", 7, countChar(compressed, '*'));
        assertEquals("掩码数应为 7", 7, countChar(expandedPadded, '*'));
    }

    @Test
    public void maskIp_malformedText_degradesWithoutException() {
        assertEquals("a**", MaskKit.maskIp("abc"));
        // 多 :: / 超段 / 非法字符等畸形 IPv6 不得抛异常
        String malformed = MaskKit.maskIp("2001::db8::zzzz::1");
        assertTrue("畸形输入须返回字符串而非抛异常", malformed != null && malformed.length() > 0);
        String tooMany = MaskKit.maskIp("1:2:3:4:5:6:7:8:9:10");
        assertTrue("超段输入须返回字符串", tooMany != null && tooMany.startsWith("1:"));
    }

    @Test
    public void maskIp_authoritativeMalformedVectors_zeroException() {
        // 畸形输入向量：以下畸形输入均须正常返回脱敏串、全程零异常
        String[] vectors = {"::", ":::", ":a::b", "1:2:3:4:5:6:7:8:9::a", "garbage", "a.b.c"};
        for (String v : vectors) {
            String out = MaskKit.maskIp(v);
            assertTrue("畸形输入[" + v + "]须返回非空串", out != null && out.length() > 0);
        }
        // 无分隔符特征者按宽松退化：保留首字符 + 其余等长 *
        assertEquals("g******", MaskKit.maskIp("garbage"));
    }

    // ---------------------------------------------------------------- 工具

    private static int countChar(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }
}
