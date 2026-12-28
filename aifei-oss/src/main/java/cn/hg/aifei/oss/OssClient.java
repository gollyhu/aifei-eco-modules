/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.oss;

import java.io.InputStream;

/**
 * 对象存储门面（对应默认平台或指定平台）。
 *
 * <p>由 {@code OssPlugin} 装配为单例，经 {@code @Inject} 取用（默认平台），
 * 或经 {@link OssKit#use(String)} 按平台取用。全部方法线程安全。
 */
public interface OssClient {

    /**
     * 上传流。
     *
     * @param in          内容流（由本方法负责读取）
     * @param path        对象路径（如 {@code upload/2026/a.png}）
     * @param contentType 内容类型，可为 {@code null}
     * @return 上传后的对象元数据
     * @throws OssException 上传失败时抛出
     */
    OssFileInfo upload(InputStream in, String path, String contentType);

    /**
     * 下载对象（惰性：读取内容时才访问存储）。
     *
     * @param path 对象路径
     * @return 下载结果（内容按需读取）
     * @throws OssException 读取时对象不存在或失败抛出
     */
    OssObject download(String path);

    /**
     * 删除对象（幂等：不存在也返回 {@code true}）。
     *
     * @param path 对象路径
     * @return 删除成功返回 {@code true}
     * @throws OssException 删除失败时抛出
     */
    boolean delete(String path);

    /**
     * 生成限时访问地址。
     *
     * @param path       对象路径
     * @param ttlSeconds 有效期（秒），必须大于 0
     * @return 限时访问地址
     * @throws OssException 有效期非正、平台不支持或生成失败时抛出
     */
    String generatePresignedUrl(String path, long ttlSeconds);
}
