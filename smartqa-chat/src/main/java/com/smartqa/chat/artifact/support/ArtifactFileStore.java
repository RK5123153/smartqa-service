package com.smartqa.chat.artifact.support;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 产物字节的落盘仓库 —— 下载/预览时按 {@code source_path} 把字节读回来。
 *
 * <p>⚠️ <b>库里存的是相对路径</b>(相对存储根目录),换机器/换部署目录时只要改配置
 * ({@code app.artifact.storage-path}),库里那些记录不用动。绝对路径写死在库里,换台机器就全找不到了。
 *
 * <p>⚠️ <b>路径只从数据库取,不接受用户传</b>:{@code source_path} 是入库时写下的,
 * 用户只能给 id。{@link #resolve(String)} 里还有 normalize + {@code startsWith(根目录)}
 * 的穿越校验 —— 双保险。
 *
 * <p>⚠️ <b>这是 chat 模块自己的仓库</b>:产物的字节存在 chat 这边,
 * 和 knowledge 的 {@code MarkdownFileStore} 是两套(各管各的模块,不能跨模块 import)。
 */
@Component
public class ArtifactFileStore {

    /**
     * 存储根目录(绝对路径、已 normalize)
     */
    private final Path root;

    public ArtifactFileStore(
            @Value("${app.artifact.storage-path:./data/artifacts}") String storagePath) {
        this.root = Paths.get(storagePath).toAbsolutePath().normalize();
    }

    /**
     * 存储根目录(给日志/排查用)
     */
    public String storageDir() {
        return root.toString();
    }

    /**
     * 相对路径 → 绝对路径。
     *
     * @throws IllegalArgumentException 路径跳出存储根目录(路径穿越)
     */
    public Path resolve(String relativePath) {
        Path path = root.resolve(relativePath).normalize();
        // ⚠️ normalize 之后必须再确认没跳出根目录 —— 挡掉 ../ 之类的路径穿越
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("非法路径(跳出存储根目录):" + relativePath);
        }
        return path;
    }

    /**
     * 这个相对路径对应的文件在不在。
     *
     * <p>⚠️ <b>非法路径一律当「不存在」</b>:别把 {@link IllegalArgumentException} 抛给用户
     * (那会变成一个 500),对调用方来说「找不到」就够了。
     */
    public boolean exists(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return false;
        }
        try {
            return Files.isRegularFile(resolve(relativePath));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * 把字节读出来。
     *
     * @throws IOException 文件读不出来(不存在 / 权限不够 / 读的过程中被删了)
     */
    public byte[] read(String relativePath) throws IOException {
        return Files.readAllBytes(resolve(relativePath));
    }
}
