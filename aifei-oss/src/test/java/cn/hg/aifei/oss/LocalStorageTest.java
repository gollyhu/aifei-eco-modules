/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.oss;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.oss.internal.OssConfig;
import cn.hg.aifei.oss.internal.OssStorageFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 本地存储平台的功能测试：验证门面到 x-file-storage 的完整链路（不联网）。
 *
 * <p>使用 {@code local-plus} 平台：X File Storage 推荐的本地实现。</p>
 */
public class LocalStorageTest {

    @Rule
    public final TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void uploadDownloadDelete() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        String path = "upload/demo/a.txt";
        byte[] content = "hello aifei-oss".getBytes(StandardCharsets.UTF_8);

        OssFileInfo info = client.upload(new ByteArrayInputStream(content), path, "text/plain");
        assertNotNull(info);
        assertEquals(path, info.getPath());
        assertEquals("local-1", info.getPlatform());
        assertEquals("text/plain", info.getContentType());
        assertEquals("对象大小应与上传字节数一致", content.length, info.getSize());
        assertNotNull(info.getUrl());
        assertNotNull(info.getMetadata());

        OssObject object = client.download(path);
        assertNotNull(object);
        assertArrayEquals(content, object.bytes());
        assertTrue("下载对象大小应为 -1 或实际字节数", object.getSize() == -1L || object.getSize() == content.length);

        assertTrue("删除应成功", client.delete(path));
    }

    @Test
    public void uploadOverwritesExistingPath() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        byte[] first = "first".getBytes(StandardCharsets.UTF_8);
        byte[] second = "second".getBytes(StandardCharsets.UTF_8);

        client.upload(new ByteArrayInputStream(first), "keep/a.txt", "text/plain");
        client.upload(new ByteArrayInputStream(second), "keep/a.txt", "text/plain");

        assertArrayEquals("同路径再次上传应覆盖既有内容", second, client.download("keep/a.txt").bytes());
    }

    @Test
    public void missingObjectSemantics() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        // Downloader 为惰性：download 本身不读流，读取内容时才真正访问存储
        assertThrows(OssException.class, () -> client.download("nope/missing.txt").bytes());
        assertTrue("删除为幂等：对象不存在也返回 true", client.delete("nope/missing.txt"));
    }

    @Test
    public void presignedUrlRejectsNonPositiveTtl() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        assertThrows(OssException.class, () -> client.generatePresignedUrl("upload/demo/a.txt", 0));
        assertThrows(OssException.class, () -> client.generatePresignedUrl("upload/demo/a.txt", -1));
    }

    @Test
    public void uploadFailureTranslatesToOssException() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        OssException failure = assertThrows(OssException.class,
                () -> client.upload(null, "bad/a.txt", "text/plain"));
        assertNoThirdPartyTypeName(failure);
    }

    @Test
    public void writeToMissingObjectThrowsOssException() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        OssObject object = client.download("nope/missing.txt");
        assertFalse("惰性下载对象无需关闭", object instanceof AutoCloseable);
        OssException failure = assertThrows(OssException.class,
                () -> object.writeTo(new ByteArrayOutputStream()));
        assertNoThirdPartyTypeName(failure);
    }

    @Test
    public void deleteFailureNotSwallowed() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        assertNoThirdPartyTypeName(assertThrows(OssException.class, () -> client.delete(null)));
        assertNoThirdPartyTypeName(assertThrows(OssException.class, () -> client.delete("dir/")));
    }

    @Test
    public void presignedUrlUnsupportedPlatformThrowsOssException() throws IOException {
        OssClient client = localClient(tempFolder.newFolder().toPath());
        OssException failure = assertThrows(OssException.class,
                () -> client.generatePresignedUrl("upload/demo/a.txt", 60));
        assertNoThirdPartyTypeName(failure);
    }

    private static void assertNoThirdPartyTypeName(OssException failure) {
        String message = failure.getMessage();
        assertNotNull(message);
        assertFalse("异常消息不得含第三方类型名: " + message,
                message.contains("org.dromara") || message.contains("Exception") || message.contains("Error"));
    }

    private static OssClient localClient(Path baseDir) {
        Map<String, String> options = new LinkedHashMap<String, String>();
        options.put("base-path", baseDir.toAbsolutePath().toString());
        options.put("domain", "http://localhost/files/");
        OssConfig config = new OssConfig("local-1", "local-plus", options);
        Map<String, OssClient> clients =
                OssStorageFactory.buildClients("local-1", Collections.singletonList(config));
        return clients.get("local-1");
    }
}
