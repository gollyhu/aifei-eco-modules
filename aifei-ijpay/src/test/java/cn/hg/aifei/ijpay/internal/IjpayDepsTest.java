/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.ijpay.IjpayException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Test;

/**
 * 可选依赖探测：真实 classpath 下各探测方法通过；缺失类与链接错误转为带坐标提示的可读异常；
 * 通道类加载链接错误按 type 映射到对应构件坐标。
 */
public class IjpayDepsTest {

    /**
     * 测试前的线程上下文类加载器。
     */
    private final ClassLoader originalLoader = Thread.currentThread().getContextClassLoader();

    /**
     * 每个用例后还原线程上下文类加载器。
     */
    @After
    public void restoreContextLoader() {
        Thread.currentThread().setContextClassLoader(originalLoader);
    }

    /**
     * 依赖齐备时全部探测方法均不抛异常，且逐个探测到约定的类型。
     */
    @Test
    public void shouldProbeAllExpectedClassesWhenDependenciesPresent() {
        RecordingClassLoader loader = new RecordingClassLoader(originalLoader);
        Thread.currentThread().setContextClassLoader(loader);

        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireAlipay3();
            }
        }, "com.ijpay.alipay.v3.AliPayTradeApi", "com.alipay.v3.ApiClient",
                "com.alipay.v3.util.GenericExecuteApi", "com.alipay.v3.util.AlipaySignature");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireAlipay2();
            }
        }, "com.ijpay.alipay.AliPayApi", "com.alipay.api.AlipayClient",
                "com.alipay.api.internal.util.AlipaySignature");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireBouncyCastle();
            }
        }, "org.bouncycastle.jce.provider.BouncyCastleProvider");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireStripe();
            }
        }, "com.ijpay.stripe.StripeApi", "com.stripe.StripeClient");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requirePaypal();
            }
        }, "com.ijpay.paypal.PayPalApi", "com.ijpay.paypal.PayPalApiConfig",
                "com.ijpay.paypal.PayPalApiConfigKit");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireQq();
            }
        }, "com.ijpay.qqpay.QqPayApi", "com.ijpay.core.kit.WxPayKit");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireJdpay();
            }
        }, "com.ijpay.jdpay.JdPayApi", "com.ijpay.jdpay.util.VerifySignatureUtl");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireUnionpay();
            }
        }, "com.ijpay.unionpay.UnionPayApi");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireFuiyou();
            }
        }, "com.ijpay.fuiyou.FuiYouPayApi", "com.ijpay.fuiyou.FuiYouPayCore");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireXpay();
            }
        }, "com.ijpay.xpay.PayApi");
        assertProbes(loader, new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireJson();
            }
        }, "com.alibaba.fastjson.JSON");
    }

    /**
     * 目标类缺失时抛出模块统一异常，消息含缺失构件坐标与「optional，需消费方自带」提示，成因保留原始异常。
     */
    @Test
    public void shouldConvertMissingClassToReadableException() {
        assertMissing("com.ijpay.paypal.PayPalApi", "com.github.javen205:IJPay-PayPal:3.0.0", new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requirePaypal();
            }
        });
        assertMissing("com.stripe.StripeClient", "com.stripe:stripe-java:34.1.0", new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireStripe();
            }
        });
        assertMissing("com.alibaba.fastjson.JSON", "com.alibaba:fastjson:2.0.66", new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireJson();
            }
        });
        assertMissing("org.bouncycastle.jce.provider.BouncyCastleProvider",
                "org.bouncycastle:bcprov-jdk18on:1.86", new Runnable() {
                    @Override
                    public void run() {
                        IjpayDeps.requireBouncyCastle();
                    }
                });
        assertMissing("com.alipay.v3.ApiClient", "com.alipay.sdk:alipay-sdk-java-v3:3.1.89.ALL",
                new Runnable() {
                    @Override
                    public void run() {
                        IjpayDeps.requireAlipay3();
                    }
                });
        assertMissing("com.alipay.api.AlipayClient", "com.alipay.sdk:alipay-sdk-java:4.40.1067.ALL",
                new Runnable() {
                    @Override
                    public void run() {
                        IjpayDeps.requireAlipay2();
                    }
                });
        assertMissing("com.ijpay.jdpay.JdPayApi", "com.github.javen205:IJPay-JDPay:3.0.0", new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireJdpay();
            }
        });
    }

    /**
     * 探测遇到 {@code NoClassDefFoundError} 同样转为可读异常，不把链接错误冒到调用方。
     */
    @Test
    public void shouldConvertNoClassDefFoundErrorToReadableException() {
        Thread.currentThread().setContextClassLoader(new BlockingClassLoader(originalLoader,
                "com.ijpay.qqpay.QqPayApi", true));

        IjpayException error = assertThrowsIjpay(new Runnable() {
            @Override
            public void run() {
                IjpayDeps.requireQq();
            }
        });

        assertEquals("缺少支付通道依赖：com.github.javen205:IJPay-QQ:3.0.0（optional，需消费方自带）",
                error.getMessage());
        assertTrue("成因应为 NoClassDefFoundError", error.getCause() instanceof NoClassDefFoundError);
    }

    /**
     * 装配期类加载链接错误按 type 映射到对应构件坐标，未登记类型回落到 IJPay-Core。
     */
    @Test
    public void shouldMapLinkageErrorToChannelCoordinate() {
        assertLinkage("alipay3", "com.github.javen205:IJPay-AliPay-V3:3.0.0");
        assertLinkage("alipay2", "com.github.javen205:IJPay-AliPay:3.0.0");
        assertLinkage("stripe", "com.github.javen205:IJPay-Stripe:3.0.0");
        assertLinkage("paypal", "com.github.javen205:IJPay-PayPal:3.0.0");
        assertLinkage("qq", "com.github.javen205:IJPay-QQ:3.0.0");
        assertLinkage("jdpay", "com.github.javen205:IJPay-JDPay:3.0.0");
        assertLinkage("unionpay", "com.github.javen205:IJPay-UnionPay:3.0.0");
        assertLinkage("fuiou", "com.github.javen205:IJPay-FuiYou:3.0.0");
        assertLinkage("xpay", "com.github.javen205:IJPay-XPay:3.0.0");
        assertLinkage("unknown", "com.github.javen205:IJPay-Core:3.0.0");
        assertLinkage(null, "com.github.javen205:IJPay-Core:3.0.0");
        assertLinkage("ALIPAY3", "com.github.javen205:IJPay-AliPay-V3:3.0.0");
    }

    /**
     * 断言一次探测调用的结果。
     *
     * @param loader   记录型类加载器
     * @param action   被调用的探测动作
     * @param expected 期望被探测的类名
     */
    private static void assertProbes(RecordingClassLoader loader, Runnable action, String... expected) {
        loader.asked.clear();
        action.run();
        Set<String> asked = new LinkedHashSet<String>(loader.asked);
        for (String name : expected) {
            assertTrue("应探测类型 " + name + "，实际探测：" + asked, asked.contains(name));
        }
    }

    /**
     * 断言指定类缺失时抛出带坐标提示的模块异常，且成因保留原始异常。
     *
     * @param blockedClassName 阻塞的类名
     * @param coordinate       期望的缺失坐标
     * @param action           被调用的探测动作
     */
    private static void assertMissing(String blockedClassName, String coordinate, Runnable action) {
        Thread.currentThread().setContextClassLoader(new BlockingClassLoader(Thread.currentThread()
                .getContextClassLoader(), blockedClassName, false));

        IjpayException error = assertThrowsIjpay(action);

        assertEquals("缺少支付通道依赖：" + coordinate + "（optional，需消费方自带）", error.getMessage());
        assertTrue("成因应保留原始异常", error.getCause() instanceof ClassNotFoundException);
    }

    /**
     * 断言链接错误按 type 映射到指定坐标。
     *
     * @param type       通道类型
     * @param coordinate 期望坐标
     */
    private static void assertLinkage(String type, String coordinate) {
        NoClassDefFoundError linkage = new NoClassDefFoundError("模拟链接错误");
        IjpayException error = IjpayDeps.linkageFailure(type, linkage);
        assertEquals("缺少支付通道依赖：" + coordinate + "（optional，需消费方自带）", error.getMessage());
        assertSame(linkage, error.getCause());
    }

    /**
     * 断言动作抛出模块统一异常并返回该异常。
     *
     * @param action 被测动作
     * @return 模块统一异常
     */
    private static IjpayException assertThrowsIjpay(Runnable action) {
        try {
            action.run();
        } catch (IjpayException e) {
            return e;
        }
        throw new AssertionError("应抛出 IjpayException");
    }

    /**
     * 记录被探测类名的类加载器：真实加载仍委托父加载器。
     */
    private static final class RecordingClassLoader extends ClassLoader {

        private final List<String> asked = new ArrayList<String>();

        private RecordingClassLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name != null && (name.startsWith("com.") || name.startsWith("org.bouncycastle."))) {
                asked.add(name);
            }
            return super.loadClass(name, resolve);
        }
    }

    /**
     * 阻塞指定类加载的类加载器：按配置抛出 {@code ClassNotFoundException} 或
     * {@code NoClassDefFoundError}，其余委托父加载器。
     */
    private static final class BlockingClassLoader extends ClassLoader {

        private final String blockedClassName;

        private final boolean linkageError;

        private BlockingClassLoader(ClassLoader parent, String blockedClassName, boolean linkageError) {
            super(parent);
            this.blockedClassName = blockedClassName;
            this.linkageError = linkageError;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (blockedClassName.equals(name)) {
                if (linkageError) {
                    throw new NoClassDefFoundError(name);
                }
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name, resolve);
        }
    }
}
