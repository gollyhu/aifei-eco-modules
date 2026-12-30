/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.satoken.aifei;

import cn.aifei.util.Prop;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.stp.parameter.enums.SaLogoutMode;
import cn.dev33.satoken.stp.parameter.enums.SaLogoutRange;
import cn.dev33.satoken.stp.parameter.enums.SaReplacedLoginExitMode;
import cn.dev33.satoken.stp.parameter.enums.SaReplacedRange;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 配置装载：取值映射、缺省回退与非法值 fail-fast */
public class SaTokenConfigLoaderTest {

    @Test
    public void mapsConfiguredKeysToConfig() {
        SaTokenConfig config = SaTokenConfigLoader.parse(new Prop("sa-token-test.txt"));

        Assert.assertEquals("demo-token", config.getTokenName());
        Assert.assertEquals(86400L, config.getTimeout());
        Assert.assertEquals(1800L, config.getActiveTimeout());
        Assert.assertEquals(Boolean.FALSE, config.getIsConcurrent());
        Assert.assertEquals(Boolean.TRUE, config.getIsShare());
        Assert.assertEquals(3, config.getMaxLoginCount());
        Assert.assertEquals(Boolean.FALSE, config.getIsReadBody());
        Assert.assertEquals(Boolean.TRUE, config.getIsReadHeader());
        Assert.assertEquals(Boolean.FALSE, config.getIsReadCookie());
        Assert.assertEquals(Boolean.TRUE, config.getIsWriteHeader());
        Assert.assertEquals("uuid", config.getTokenStyle());
        Assert.assertEquals("Bearer", config.getTokenPrefix());
        Assert.assertEquals(Boolean.FALSE, config.getAutoRenew());
        Assert.assertEquals(60, config.getDataRefreshPeriod());
        Assert.assertEquals(Boolean.FALSE, config.getIsPrint());
        Assert.assertEquals(Boolean.TRUE, config.getIsLog());
        Assert.assertEquals("info", config.getLogLevel());
        Assert.assertEquals("http://localhost:18080", config.getCurrDomain());
        Assert.assertEquals(Boolean.TRUE, config.getDynamicActiveTimeout());
        Assert.assertEquals(5, config.getMaxTryTimes());
        Assert.assertEquals(Boolean.TRUE, config.getIsLastingCookie());
        Assert.assertEquals(SaReplacedLoginExitMode.NEW_DEVICE, config.getReplacedLoginExitMode());
        Assert.assertEquals(SaReplacedRange.ALL_DEVICE_TYPE, config.getReplacedRange());
        Assert.assertEquals(SaLogoutMode.KICKOUT, config.getOverflowLogoutMode());
        Assert.assertEquals(SaLogoutRange.ACCOUNT, config.getLogoutRange());
        Assert.assertEquals(Boolean.TRUE, config.getIsLogoutKeepFreezeOps());
        Assert.assertEquals(Boolean.TRUE, config.getIsLogoutKeepTokenSession());
        Assert.assertEquals(Boolean.TRUE, config.getRightNowCreateTokenSession());
        Assert.assertEquals(Boolean.TRUE, config.getAllowLoginIdColon());
        Assert.assertEquals(Boolean.FALSE, config.getTokenSessionCheckLogin());
        Assert.assertEquals(Boolean.TRUE, config.getCookieAutoFillPrefix());
        Assert.assertEquals(3, config.getLogLevelInt());
        Assert.assertEquals(Boolean.FALSE, config.getIsColorLog());
        Assert.assertEquals("jwt-secret", config.getJwtSecretKey());
        Assert.assertEquals("basic-value", config.getHttpBasic());
        Assert.assertEquals("digest-value", config.getHttpDigest());
        Assert.assertEquals(3600L, config.getSameTokenTimeout());
        Assert.assertEquals(Boolean.TRUE, config.getCheckSameToken());
    }

    @Test
    public void keepsSaTokenDefaultsWhenKeysAbsent() {
        SaTokenConfig config = SaTokenConfigLoader.parse(new Prop());

        Assert.assertEquals("satoken", config.getTokenName());
        Assert.assertEquals(60L * 60 * 24 * 30, config.getTimeout());
        Assert.assertEquals(-1L, config.getActiveTimeout());
        Assert.assertEquals(Boolean.TRUE, config.getIsConcurrent());
        Assert.assertEquals(12, config.getMaxLoginCount());
    }

    @Test
    public void failsFastOnInvalidNumber() throws IOException {
        Path temp = Files.createTempFile("sa-token-invalid", ".txt");
        try {
            Files.write(temp, "sa-token.timeout = not-a-number".getBytes(StandardCharsets.UTF_8));
            SaTokenConfigLoader.parse(new Prop(temp.toFile()));
            Assert.fail("非法数值应抛出 IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            Assert.assertTrue("异常信息应指明出错配置项",
                    expected.getMessage().contains("sa-token.timeout"));
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Test
    public void failsFastOnInvalidBoolean() throws IOException {
        Path temp = Files.createTempFile("sa-token-invalid-bool", ".txt");
        try {
            Files.write(temp, "sa-token.is-concurrent = maybe".getBytes(StandardCharsets.UTF_8));
            SaTokenConfigLoader.parse(new Prop(temp.toFile()));
            Assert.fail("非法布尔值应抛出 IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            Assert.assertTrue(expected.getMessage().contains("sa-token.is-concurrent"));
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Test
    public void failsFastOnInvalidEnum() throws IOException {
        Path temp = Files.createTempFile("sa-token-invalid-enum", ".txt");
        try {
            Files.write(temp, "sa-token.overflow-logout-mode = unknown".getBytes(StandardCharsets.UTF_8));
            SaTokenConfigLoader.parse(new Prop(temp.toFile()));
            Assert.fail("非法枚举值应抛出 IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            Assert.assertTrue("异常信息应指明出错配置项",
                    expected.getMessage().contains("sa-token.overflow-logout-mode"));
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNullProp() {
        SaTokenConfigLoader.parse(null);
    }
}
