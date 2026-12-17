/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin;

import cn.aifei.log.Log;
import cn.hg.aifei.weixin.core.encrypt.RandomUtil;
import cn.hg.aifei.weixin.core.encrypt.Sha1Util;
import cn.hg.aifei.weixin.core.encrypt.WxCrypt;
import cn.hg.aifei.weixin.core.util.XmlBuilder;
import cn.hg.aifei.weixin.core.util.XmlUtil;
import cn.hg.aifei.weixin.core.msg.InMsg;
import cn.hg.aifei.weixin.core.msg.InMsgParser;
import cn.hg.aifei.weixin.core.msg.OutMsg;
import cn.hg.aifei.weixin.core.msg.OutMsgXmlBuilder;
import cn.hg.aifei.weixin.spi.WeixinAccount;
import cn.hg.aifei.weixin.spi.WeixinIo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * 传输无关主入口（双入口：GET 首验 / POST 消息回调）。
 *
 * <pre>
 * 职责边界：
 *  1: GET 与 POST 分流由 WeixinHandler 负责（依 io.isGet(in)）
 *  2: 被动回复的 ToUserName / FromUserName 反转、CreateTime 生成由本类统一承担
 *  3: 验签失败回 "fail"；消息解析 / 业务处理异常回 "success"（避免微信无谓重试）
 *  4: 安全模式的判定源两处不同：首验（verify）按 encrypt_type=AES 或账号 isSafeMode() 判定，
 *     回复是否加密（handle）只由 WeixinAccount.isSafeMode() 决定，encrypt_type 不参与回复判定。
 *     自行实现 WeixinIo 的接入方需注意这一差异。
 * </pre>
 */
public class MsgUtil {

    static final Log log = Log.get(MsgUtil.class);

    /**
     * GET：URL 首验。返回 echostr（明文模式原文 / 安全模式解密后明文），失败返回 "fail"
     */
    public static <I> String verify(WeixinIo<I> io, I in, WeixinAccount account) {
        String signature = io.query(in, "signature");
        String msgSignature = io.query(in, "msg_signature");
        String timestamp = io.query(in, "timestamp");
        String nonce = io.query(in, "nonce");
        String echostr = io.query(in, "echostr");
        if (echostr == null || timestamp == null || nonce == null) {
            log.warn("微信 URL 首验参数缺失 appId={}", account.getAppId());
            return WxConsts.RESP_FAIL;
        }

        boolean safeMode = isSafeRequest(io, in, account);
        boolean signatureOk;
        if (safeMode) {
            // 安全模式首验：微信可能只带 signature（不含 echostr 参与签名），也可能带 msg_signature（含 echostr）
            signatureOk = isSignatureValid(account.getToken(), timestamp, nonce, echostr, msgSignature)
                    || isSignatureValid(account.getToken(), timestamp, nonce, signature)
                    || isSignatureValid(account.getToken(), timestamp, nonce, echostr, signature);
        } else {
            signatureOk = isSignatureValid(account.getToken(), timestamp, nonce, signature);
        }
        if (!signatureOk) {
            log.warn("微信 URL 首验签名校验失败 appId={}", account.getAppId());
            return WxConsts.RESP_FAIL;
        }

        if (!safeMode) {
            return echostr;
        }
        try {
            return decrypt(account.getEncodingAESKey(), account.getAppId(), echostr);
        } catch (RuntimeException e) {
            log.error("微信 URL 首验 echostr 解密失败 appId=" + account.getAppId(), e);
            return WxConsts.RESP_FAIL;
        }
    }

    /**
     * POST：消息链路。验签 →（解密）→ 解析 → 分发 → 渲染 →（加密）→ 返回响应体字符串。
     *
     * <p>返回分类：XML / 消息解析失败、无回复消息（含不支持的消息类型）、业务处理异常返回
     * {@code success}；验签失败、解密失败返回 {@code fail}。</p>
     */
    public static <I> String handle(WeixinIo<I> io, I in, WeixinAccount account, MsgHandler handler) {
        String signature = io.query(in, "signature");
        String msgSignature = io.query(in, "msg_signature");
        String timestamp = io.query(in, "timestamp");
        String nonce = io.query(in, "nonce");

        String body = io.body(in);
        String encrypt;
        try {
            Map<String, String> root = XmlUtil.parse(body);
            encrypt = root.get("Encrypt");
        } catch (RuntimeException e) {
            log.error("解析微信回调 XML 失败 appId=" + account.getAppId(), e);
            return WxConsts.RESP_SUCCESS;
        }

        String plainXml;
        if (encrypt != null) {
            String signToCheck = msgSignature != null ? msgSignature : signature;
            if (!isSignatureValid(account.getToken(), timestamp, nonce, encrypt, signToCheck)) {
                log.warn("微信回调 msg_signature 校验失败 appId={}", account.getAppId());
                return WxConsts.RESP_FAIL;
            }
            try {
                plainXml = decrypt(account.getEncodingAESKey(), account.getAppId(), encrypt);
            } catch (RuntimeException e) {
                log.error("微信回调消息解密失败 appId=" + account.getAppId(), e);
                return WxConsts.RESP_FAIL;
            }
        } else {
            if (!isSignatureValid(account.getToken(), timestamp, nonce, signature)) {
                log.warn("微信回调 signature 校验失败 appId={}", account.getAppId());
                return WxConsts.RESP_FAIL;
            }
            plainXml = body;
        }

        try {
            InMsg inMsg = InMsgParser.parse(plainXml);
            if (inMsg == null) {
                log.warn("微信回调消息类型未支持，响应 success appId={}", account.getAppId());
                return WxConsts.RESP_SUCCESS;
            }

            OutMsg outMsg = handler.process(inMsg);
            if (outMsg == null) {
                return WxConsts.RESP_SUCCESS;
            }

            // 被动回复必须反转收发方，并由本类填充当前秒级时间戳
            outMsg.setToUserName(inMsg.getFromUserName());
            outMsg.setFromUserName(inMsg.getToUserName());
            outMsg.setCreateTime(System.currentTimeMillis() / 1000);

            String replyXml = OutMsgXmlBuilder.build(outMsg);
            if (!account.isSafeMode()) {
                return replyXml;
            }
            return encryptReply(account, replyXml);
        } catch (RuntimeException e) {
            log.error("处理微信回调消息异常，响应 success appId=" + account.getAppId(), e);
            return WxConsts.RESP_SUCCESS;
        }
    }

    /**
     * 微信签名校验（明文模式）：参数按字典序拼 token,timestamp,nonce 后取 SHA-1。
     *
     * @param token     微信配置的 Token
     * @param timestamp 时间戳
     * @param nonce     随机串
     * @param signature 待校验签名，大小写不敏感
     * @return 签名一致返回 {@code true}
     */
    public static boolean isSignatureValid(String token, String timestamp, String nonce, String signature) {
        return verifySignature(token, timestamp, nonce, null, signature);
    }

    /**
     * 微信签名校验（安全模式）：参数按字典序拼 token,timestamp,nonce,encrypt 后取 SHA-1。
     *
     * @param token     微信配置的 Token
     * @param timestamp 时间戳
     * @param nonce     随机串
     * @param encrypt   参与签名的密文
     * @param signature 待校验签名，大小写不敏感
     * @return 签名一致返回 {@code true}
     */
    public static boolean isSignatureValid(String token, String timestamp, String nonce,
                                           String encrypt, String signature) {
        return verifySignature(token, timestamp, nonce, encrypt, signature);
    }

    private static boolean verifySignature(String token, String timestamp, String nonce,
                                           String encrypt, String signature) {
        if (token == null || signature == null || timestamp == null || nonce == null) {
            return false;
        }
        String expect = encrypt == null
                ? Sha1Util.sortedSign(token, timestamp, nonce)
                : Sha1Util.sortedSign(token, timestamp, nonce, encrypt);
        // 常量时间比较，避免时序侧信道泄露签名前缀
        return MessageDigest.isEqual(expect.getBytes(StandardCharsets.UTF_8),
                signature.toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 加密明文消息（直接委托 {@link WxCrypt#encrypt}）。
     *
     * <p>语法约定：AESKey = Base64(EncodingAESKey + "=") 解码后的 32 字节密钥，IV 取前 16 字节；
     * 明文结构 = 16 字节随机串 + 4 字节大端消息长度 + 消息体 + appId。</p>
     *
     * @param encodingAESKey 43 字符的 EncodingAESKey
     * @param appId          公众号 appId，参与明文封装并在解密时校验
     * @param plain          待加密的 UTF-8 明文
     * @return Base64 编码的密文
     * @throws IllegalArgumentException encodingAESKey 非法时由 {@link WxCrypt} 抛出
     */
    public static String encrypt(String encodingAESKey, String appId, String plain) {
        return WxCrypt.encrypt(encodingAESKey, appId, plain);
    }

    /**
     * 解密密文消息（直接委托 {@link WxCrypt#decrypt}），校验封装中的 appId 后截取消息体。
     *
     * @param encodingAESKey 43 字符的 EncodingAESKey
     * @param appId          期望的公众号 appId，与封装内的 appId 不符时视为失败
     * @param encryptBase64  待解密的 Base64 密文
     * @return 解密后的 UTF-8 明文
     * @throws IllegalArgumentException 密文非合法 Base64、EncodingAESKey 非法、结果长度 / 消息长度非法或 appId 校验失败时由 {@link WxCrypt} 抛出
     */
    public static String decrypt(String encodingAESKey, String appId, String encryptBase64) {
        return WxCrypt.decrypt(encodingAESKey, appId, encryptBase64);
    }

    /**
     * 安全模式被动回复：Encrypt + MsgSignature + TimeStamp + Nonce
     */
    private static String encryptReply(WeixinAccount account, String replyXml) {
        String encrypt = WxCrypt.encrypt(account.getEncodingAESKey(), account.getAppId(), replyXml);
        String replyTimestamp = String.valueOf(System.currentTimeMillis() / 1000);
        String replyNonce = RandomUtil.randomStr();
        String msgSignature = Sha1Util.sortedSign(account.getToken(), replyTimestamp, replyNonce, encrypt);

        return new XmlBuilder()
                .cdata("Encrypt", encrypt)
                .cdata("MsgSignature", msgSignature)
                .text("TimeStamp", replyTimestamp)
                .cdata("Nonce", replyNonce)
                .build();
    }

    private static <I> boolean isSafeRequest(WeixinIo<I> io, I in, WeixinAccount account) {
        return WxConsts.EncryptType.AES.equals(io.query(in, "encrypt_type")) || account.isSafeMode();
    }

    private MsgUtil() {
    }
}
