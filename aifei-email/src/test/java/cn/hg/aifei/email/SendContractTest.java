/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.aifei.util.Prop;
import cn.hg.aifei.email.aifei.EmailPlugin;
import cn.hg.aifei.email.internal.DefaultEmailClientProxy;
import cn.hg.aifei.email.internal.EmailChannelManager;
import cn.hg.aifei.email.internal.smtp.TestHooks;
import cn.hg.aifei.email.support.FakeEmailTransport;
import cn.hg.aifei.email.support.TestProps;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import javax.mail.Message;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 发送契约：MIME 结构（纯文本 / HTML / 双正文顺序 / 附件字节与显示名）、收件人抄送密送、
 * 每次发送独立消息对象、多通道发件人隔离与发送期参数校验。
 *
 * <p>全程零外网：MIME 发送函数被替换为捕获实现，断言对象为序列化后重新解析的消息结构。</p>
 */
public class SendContractTest {

    private static final String NOTICE_HOST = "smtp.notice.test";
    private static final String MARKET_HOST = "smtp.market.test";

    private FakeEmailTransport transport;
    private Prop prop;
    private EmailPlugin plugin;

    /**
     * 装配双通道并安装模拟传输，默认通道为 {@code notice}。
     */
    @Before
    public void setUp() {
        EmailChannelManager.clear();
        transport = new FakeEmailTransport();
        TestHooks.installTransport(transport);
        prop = TestProps.twoChannels(NOTICE_HOST, MARKET_HOST);
        plugin = new EmailPlugin(prop);
        plugin.start();
    }

    /**
     * 停止装配并清理共享状态与发送函数注入点。
     */
    @After
    public void tearDown() {
        if (plugin != null) {
            plugin.stop();
        }
        EmailChannelManager.clear();
        TestHooks.resetTransport();
    }

    /** 纯文本邮件：发件人、收件人、抄送、密送、主题与正文逐项落到消息上。 */
    @Test
    public void sendsPlainTextWithRecipientsAndCopies() {
        EmailKit.send(EmailMessage.builder()
                .to("x@buyer.test", "y@buyer.test")
                .cc("c@buyer.test")
                .bcc("d@buyer.test")
                .subject("订单已发货")
                .body("包裹已交付承运商。")
                .build());

        assertEquals(1, transport.count());
        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("a@notice.test", sent.fromAddress());
        assertEquals(Arrays.asList("x@buyer.test", "y@buyer.test"), sent.recipients(Message.RecipientType.TO));
        assertEquals(Collections.singletonList("c@buyer.test"), sent.recipients(Message.RecipientType.CC));
        assertEquals(Collections.singletonList("d@buyer.test"), sent.recipients(Message.RecipientType.BCC));
        assertEquals("订单已发货", sent.subject());
        assertEquals("text/plain", sent.topLevelContentType());
        assertEquals(Collections.singletonList("text/plain"), sent.bodyContentTypes());
        assertEquals("包裹已交付承运商。", sent.plainBody());
        assertNull("纯文本邮件不应带 HTML 正文", sent.htmlBody());
        assertTrue("无附件时消息不应为 multipart/mixed", sent.attachments().isEmpty());
    }

    /** 只有 HTML 正文时以 text/html 作为消息内容。 */
    @Test
    public void sendsHtmlContentOnly() {
        EmailKit.send(EmailMessage.builder()
                .to("x@buyer.test")
                .subject("本周上新")
                .html("<h3>本周上新</h3><p>清单见附件。</p>")
                .build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("text/html", sent.topLevelContentType());
        assertEquals(Collections.singletonList("text/html"), sent.bodyContentTypes());
        assertEquals("<h3>本周上新</h3><p>清单见附件。</p>", sent.htmlBody());
        assertNull("未设置纯文本正文", sent.plainBody());
    }

    /** 纯文本与 HTML 同时存在时为 multipart/alternative，且纯文本在前、HTML 在后。 */
    @Test
    public void sendsPlainAndHtmlAsAlternativeWithPlainFirst() {
        EmailKit.send(EmailMessage.builder()
                .to("x@buyer.test")
                .subject("双正文")
                .body("纯文本正文")
                .html("<b>HTML 正文</b>")
                .build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("multipart/alternative", sent.topLevelContentType());
        assertEquals(Arrays.asList("text/plain", "text/html"), sent.bodyContentTypes());
        assertEquals("纯文本正文", sent.plainBody());
        assertEquals("<b>HTML 正文</b>", sent.htmlBody());
    }

    /** 附件字节内存直传：正文仍为纯文本，附件按显示名与字节原样落到消息上。 */
    @Test
    public void sendsAttachmentBytesWithDecodedFileName() {
        final byte[] payload = new byte[] {1, 2, 3, 4, 5};
        EmailKit.send(EmailMessage.builder()
                .to("x@buyer.test")
                .subject("对账单")
                .body("详见附件")
                .attachment("report.bin", payload)
                .build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("multipart/mixed", sent.topLevelContentType());
        assertEquals(Collections.singletonList("text/plain"), sent.bodyContentTypes());
        assertEquals("详见附件", sent.plainBody());
        Map<String, byte[]> attachments = sent.attachments();
        assertEquals(1, attachments.size());
        assertArrayEquals("附件字节必须与调用方一致", payload, attachments.get("report.bin"));
    }

    /** 非 ASCII 附件显示名按 RFC 2047 编码，解析后还原为原文。 */
    @Test
    public void encodesNonAsciiAttachmentNameWithRfc2047() {
        final String name = "发票 2026.pdf";
        EmailKit.send(EmailMessage.builder()
                .to("x@buyer.test")
                .subject("发票")
                .body("见附件")
                .attachment(name, new byte[] {9, 8, 7})
                .build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals(1, sent.attachments().size());
        assertTrue("显示名应可还原为原文: " + sent.attachments().keySet(), sent.attachments().containsKey(name));
        FakeEmailTransport.Leaf leaf = sent.attachmentLeaves().get(0);
        assertTrue("非 ASCII 显示名必须按 RFC 2047 编码，实际: " + leaf.rawDisposition(),
                leaf.rawDisposition().contains("=?UTF-8?"));
        assertArrayEquals(new byte[] {9, 8, 7}, leaf.bytes());
    }

    /** 双正文加附件时先构成 multipart/alternative，再由 multipart/mixed 承载附件。 */
    @Test
    public void sendsPlainAndHtmlAndAttachmentAsMixedMultipart() {
        EmailKit.send(EmailMessage.builder()
                .to("x@buyer.test")
                .subject("双正文加附件")
                .body("纯文本正文")
                .html("<b>HTML 正文</b>")
                .attachment("price-list.pdf", new byte[] {4, 5})
                .build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("multipart/mixed", sent.topLevelContentType());
        assertEquals(Arrays.asList("text/plain", "text/html"), sent.bodyContentTypes());
        assertEquals("纯文本正文", sent.plainBody());
        assertEquals("<b>HTML 正文</b>", sent.htmlBody());
        assertEquals(Collections.singleton("price-list.pdf"), sent.attachments().keySet());
        assertArrayEquals(new byte[] {4, 5}, sent.attachments().get("price-list.pdf"));
    }

    /** 未设置正文与 HTML 时按空正文发送，不额外报错。 */
    @Test
    public void sendsMessageWithoutBody() {
        EmailKit.send(EmailMessage.builder().to("x@buyer.test").subject("仅主题").build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("text/plain", sent.topLevelContentType());
        String body = sent.plainBody();
        assertTrue("无正文按空正文发送，实际: " + body, body == null || body.isEmpty());
    }

    /** 空白地址、空白附件名与空附件字节一律忽略，合法项正常发送。 */
    @Test
    public void ignoresBlankAddressesAndEmptyAttachments() {
        EmailKit.send(EmailMessage.builder()
                .to("  x@buyer.test  ", "   ", null)
                .cc("")
                .bcc("  ")
                .subject("忽略规则")
                .body("正文")
                .attachment("", new byte[] {1})
                .attachment("  ", new byte[] {1})
                .attachment("empty.txt", new byte[0])
                .attachment("null.txt", null)
                .build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("text/plain", sent.topLevelContentType());
        assertEquals(Collections.singletonList("x@buyer.test"), sent.recipients(Message.RecipientType.TO));
        assertTrue("空白抄送被忽略", sent.recipients(Message.RecipientType.CC).isEmpty());
        assertTrue("空白密送被忽略", sent.recipients(Message.RecipientType.BCC).isEmpty());
        assertTrue("空附件被忽略", sent.attachments().isEmpty());
    }

    /** 主题与发件人显示名以 UTF-8 RFC 2047 编码传输，解析后还原为原文。 */
    @Test
    public void encodesSubjectAndNickNameWithUtf8() {
        EmailKit.send(EmailMessage.builder()
                .to("x@buyer.test")
                .subject("订单已发货")
                .body("正文")
                .build());

        FakeEmailTransport.Sent sent = transport.last();
        assertEquals("订单已发货", sent.subject());
        assertTrue("主题必须按 RFC 2047 编码，实际: " + sent.rawSubject(), sent.rawSubject().contains("=?UTF-8?"));
        assertEquals("订单中心", sent.fromPersonal());
        assertTrue("发件人显示名必须按 RFC 2047 编码，实际: " + sent.rawFrom(), sent.rawFrom().contains("=?UTF-8?"));
    }

    /** 消息为 {@code null} 时门面、注入代理与已取得客户端三处都以同一消息拒绝。 */
    @Test
    public void rejectsNullMessageOnFacadeProxyAndClient() {
        final String expected = "email: message must not be null";
        assertMessage(expected, new Runnable() {
            @Override
            public void run() {
                EmailKit.send(null);
            }
        });
        assertMessage(expected, new Runnable() {
            @Override
            public void run() {
                new DefaultEmailClientProxy().send(null);
            }
        });
        assertMessage(expected, new Runnable() {
            @Override
            public void run() {
                EmailKit.use("notice").send(null);
            }
        });
        assertEquals("参数校验失败不得触发发送", 0, transport.count());
    }

    /** 收件人地址无法解析时报告地址非法，且不触发发送。 */
    @Test
    public void rejectsInvalidRecipientAddress() {
        final EmailMessage message = EmailMessage.builder().to("bad address").subject("地址非法").body("正文").build();

        assertMessage("email: invalid address: bad address", new Runnable() {
            @Override
            public void run() {
                EmailKit.send(message);
            }
        });
        assertEquals("地址解析失败不得触发发送", 0, transport.count());
    }

    /** 发件地址无法解析时装配期即失败，并给出地址非法消息。 */
    @Test
    public void rejectsInvalidFromAddressAtStartup() {
        plugin.stop();
        Prop broken = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(broken, "email.notice.from", "bad address");
        try {
            new EmailPlugin(broken).start();
            fail("发件地址非法时启动必须失败");
        } catch (EmailException e) {
            assertEquals("email: invalid address: bad address", e.getMessage());
        }
        assertFalse("发件地址非法时不得留下装配状态", EmailChannelManager.isStarted());
    }

    /** 每次发送都新建 MIME 消息对象，不共享可变消息。 */
    @Test
    public void createsDistinctMimeMessagePerSend() {
        EmailKit.send(plainMessage("first"));
        EmailKit.send(plainMessage("second"));

        List<FakeEmailTransport.Sent> all = transport.all();
        assertEquals(2, all.size());
        assertNotSame("两次发送不得复用同一个 MIME 消息对象", all.get(0).original(), all.get(1).original());
    }

    /** 并发发送不串扰：每封邮件的主题、附件与 MIME 消息对象互相独立。 */
    @Test
    public void sendsConcurrentlyWithoutCrossTalk() throws Exception {
        final int threads = 8;
        final CountDownLatch ready = new CountDownLatch(threads);
        final CountDownLatch go = new CountDownLatch(1);
        final List<Throwable> errors = Collections.synchronizedList(new ArrayList<Throwable>());
        Thread[] workers = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            final int index = i;
            workers[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    ready.countDown();
                    try {
                        go.await();
                        EmailKit.send(EmailMessage.builder()
                                .to("x@buyer.test")
                                .subject("subject-" + index)
                                .body("body-" + index)
                                .attachment("file-" + index + ".bin", payloadOf(index))
                                .build());
                    } catch (Throwable error) {
                        errors.add(error);
                    }
                }
            });
            workers[i].start();
        }
        ready.await();
        go.countDown();
        for (int i = 0; i < threads; i++) {
            workers[i].join(15000L);
        }

        assertTrue("并发发送不应抛异常: " + errors, errors.isEmpty());
        List<FakeEmailTransport.Sent> all = transport.all();
        assertEquals(threads, all.size());

        Set<Integer> identities = new HashSet<Integer>();
        Set<String> subjects = new HashSet<String>();
        for (FakeEmailTransport.Sent sent : all) {
            identities.add(Integer.valueOf(System.identityHashCode(sent.original())));
            subjects.add(sent.subject());
            assertEquals("每封邮件只应带自己的附件", 1, sent.attachments().size());
            int index = Integer.parseInt(sent.subject().substring("subject-".length()));
            assertArrayEquals("附件内容不得串扰", payloadOf(index), sent.attachments().get("file-" + index + ".bin"));
            assertEquals("body-" + index, sent.plainBody());
        }
        assertEquals("每封邮件的 MIME 消息对象必须互不相同", threads, identities.size());
        assertEquals(threads, subjects.size());
    }

    /** 命名通道使用自己的发件账号，与默认通道互不影响。 */
    @Test
    public void sendsThroughNamedChannelWithItsOwnSender() {
        EmailKit.use("marketing").send(plainMessage("命名通道"));
        assertEquals("marketing", EmailKit.use("marketing").channelName());
        assertEquals("b@market.test", transport.last().fromAddress());
        assertEquals("品牌活动", transport.last().fromPersonal());

        EmailKit.send(plainMessage("默认通道"));
        assertEquals("a@notice.test", transport.last().fromAddress());
        assertEquals("订单中心", transport.last().fromPersonal());
        assertEquals(2, transport.count());
    }

    // ---------------------------------------------------------------- 工具方法

    /**
     * 构造一封最小合法消息。
     *
     * @param subject 主题
     * @return 邮件消息
     */
    private static EmailMessage plainMessage(String subject) {
        return EmailMessage.builder().to("x@buyer.test").subject(subject).body("plain body").build();
    }

    /**
     * 按序号生成附件字节，用于并发场景校验附件不串扰。
     *
     * @param index 序号
     * @return 附件字节
     */
    private static byte[] payloadOf(int index) {
        byte[] payload = new byte[4];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) (index + i);
        }
        return payload;
    }

    /**
     * 断言动作抛出的异常消息逐字相符。
     *
     * @param expected 期望的异常消息
     * @param action   待执行动作
     */
    private static void assertMessage(String expected, Runnable action) {
        try {
            action.run();
            fail("应抛出 EmailException: " + expected);
        } catch (EmailException e) {
            assertEquals(expected, e.getMessage());
        }
    }
}
