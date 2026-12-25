/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.demo.service;

import cn.aifei.core.Path;
import cn.aifei.eco.arch.In;
import cn.aifei.eco.arch.Out;
import cn.aifei.util.Prop;
import cn.hg.aifei.email.EmailClient;
import cn.hg.aifei.email.EmailException;
import cn.hg.aifei.email.EmailKit;
import cn.hg.aifei.email.EmailMessage;
import cn.hg.aifei.email.aifei.DemoConfigBridge;
import cn.hg.aifei.email.demo.mock.MockEmailInstaller;
import cn.hg.aifei.email.internal.smtp.DemoEmailMockBridge;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * demo 演示服务：发送全链路真实走 {@code EmailKit} → {@code SmtpEmailClient} 组装 MIME，再由捕获型
 * {@code Transport} 记录摘要；错误消息由库内 {@code EmailErrors} 真实构造（配置错误态只做校验、不进装配，
 * 避免污染运行中的注册表）。
 */
@Path("/email/demo")
public class EmailDemoService {

    private static final String MAIL_VERSION = "1.6.2";

    /** 演示页视图。 */
    @Path("page")
    public String page() {
        return "/email/index.html";
    }

    /** 发送：通道 + 收件人 / 抄送 / 密送 + 主题 + 纯文本正文 + HTML 内容 + 可选附件，返回通道与捕获的 MIME 摘要。 */
    @Path("send")
    public Out send(In in) {
        Map<String, Object> body = bodyOf(in);
        String channel = text(body.get("channel"));
        try {
            EmailMessage message = messageOf(body);
            EmailClient client = isBlank(channel) ? EmailKit.use() : EmailKit.use(channel);
            client.send(message);
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("channel", client.channelName());
            data.put("mime", MockEmailInstaller.transport().last());
            data.put("captured", Integer.valueOf(MockEmailInstaller.transport().count()));
            return Out.ok().data(data);
        } catch (EmailException e) {
            return Out.fail(e.getMessage());
        }
    }

    /** 多通道切换：返回已装配通道集合与默认通道。 */
    @Path("channels")
    public Out channels() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        try {
            Set<String> channels = EmailKit.channels();
            List<String> names = new ArrayList<String>(channels);
            Collections.sort(names);
            data.put("channels", names);
            data.put("default", EmailKit.use().channelName());
        } catch (EmailException e) {
            data.put("channels", Collections.<String>emptyList());
            data.put("default", "");
        }
        return Out.ok().data(data);
    }

    /** 已捕获 MIME 摘要：返回数量与最近一次摘要（尚无捕获时 {@code last} 为 {@code null}，页面呈现空态）。 */
    @Path("captured")
    public Out captured() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("count", Integer.valueOf(MockEmailInstaller.transport().count()));
        data.put("last", MockEmailInstaller.transport().last());
        return Out.ok().data(data);
    }

    /** 清空捕获记录（页面「清空展示」回到空态）。 */
    @Path("clear")
    public Out clear() {
        MockEmailInstaller.transport().clear();
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("count", Integer.valueOf(0));
        return Out.ok().data(data);
    }

    /** 配置错误态：只调用配置解析（包级方法，经同包桥接），返回库内真实构造的消息；绝不触发装配。 */
    @Path("config-error")
    public Out configError() {
        Prop invalid = new Prop();
        // 旧键名 smtp-server 已不存在：严格校验按「未知选项」启动失败，消息含完整键名与原值
        invalid.getProperties().setProperty("email.notice.host", "smtp.qq.test");
        invalid.getProperties().setProperty("email.notice.from", "notice@example.com");
        invalid.getProperties().setProperty("email.notice.smtp-server", "smtp.qq.test");
        try {
            DemoConfigBridge.validate(invalid);
            return Out.fail("unexpected: invalid config accepted");
        } catch (EmailException e) {
            return Out.of("error", e.getMessage());
        }
    }

    /** 依赖缺失态：以隔离类加载器真实触发依赖探测失败，返回库内真实构造的消息。 */
    @Path("dependency-missing")
    public Out dependencyMissing() {
        try {
            DemoEmailMockBridge.require(new ClassLoader(null) {
            });
            return Out.fail("unexpected: dependency probe succeeded");
        } catch (EmailException e) {
            return Out.of("error", e.getMessage());
        }
    }

    /** 依赖与通道状态展示。 */
    @Path("state")
    public Out state() {
        boolean available;
        try {
            DemoEmailMockBridge.require(EmailDemoService.class.getClassLoader());
            available = true;
        } catch (EmailException e) {
            available = false;
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("mailAvailable", Boolean.valueOf(available));
        data.put("mailVersion", MAIL_VERSION);
        data.put("mock", Boolean.TRUE);
        data.put("captured", Integer.valueOf(MockEmailInstaller.transport().count()));
        data.put("channels", channels().getData());
        return Out.ok().data(data);
    }

    /**
     * 取请求体 Map，空请求体返回空 Map。
     *
     * @param in 请求输入
     * @return 请求体字段映射
     */
    private static Map<String, Object> bodyOf(In in) {
        Map<String, Object> body = in.getMap("");
        return body == null ? new LinkedHashMap<String, Object>() : body;
    }

    /**
     * 由请求体构建不可变消息：收件人 / 抄送 / 密送、主题、纯文本正文、HTML 内容与可选附件字节。
     *
     * @param body 请求体字段映射
     * @return 消息值对象
     * @throws EmailException 收件人为空或主题为空白
     */
    private static EmailMessage messageOf(Map<String, Object> body) {
        EmailMessage.Builder builder = EmailMessage.builder()
                .to(recipientsOf(body.get("to")).toArray(new String[0]))
                .subject(text(body.get("subject")));
        String cc = text(body.get("cc"));
        if (!isBlank(cc)) {
            builder.cc(recipientsOf(cc).toArray(new String[0]));
        }
        String bcc = text(body.get("bcc"));
        if (!isBlank(bcc)) {
            builder.bcc(recipientsOf(bcc).toArray(new String[0]));
        }
        String plainText = text(body.get("body"));
        if (!isBlank(plainText)) {
            builder.body(plainText);
        }
        String html = text(body.get("html"));
        if (!isBlank(html)) {
            builder.html(html);
        }
        String attachmentName = text(body.get("attachmentName"));
        String attachmentContent = text(body.get("attachmentContent"));
        if (!isBlank(attachmentName) && !isBlank(attachmentContent)) {
            builder.attachment(attachmentName, attachmentContent.getBytes(StandardCharsets.UTF_8));
        }
        return builder.build();
    }

    /**
     * 把逗号 / 分号分隔的地址串拆为地址列表，空白项忽略。
     *
     * @param value 地址串（{@code null} 时返回空列表）
     * @return 地址列表
     */
    private static List<String> recipientsOf(Object value) {
        List<String> recipients = new ArrayList<String>();
        if (value != null) {
            for (String part : String.valueOf(value).split("[,;，；]")) {
                if (!isBlank(part)) {
                    recipients.add(part.trim());
                }
            }
        }
        return recipients;
    }

    /**
     * 取字段文本值，缺省返回 {@code null}。
     *
     * @param value 字段原值
     * @return 文本值或 {@code null}
     */
    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 判断字符串为 {@code null} 或空白。
     *
     * @param value 待判定值
     * @return 为 {@code null} 或去空白后为空时 {@code true}
     */
    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
