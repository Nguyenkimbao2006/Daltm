package vn.edu.library.server.service;

import vn.edu.library.common.dto.EbookInfoDto;
import vn.edu.library.common.protocol.StatusCode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Manages e-book files stored in ./ebooks for chunked TCP streaming.
 */
public class EbookService {
    private final Path ebookDir;

    public EbookService() {
        this(Path.of("ebooks"));
    }

    public EbookService(Path ebookDir) {
        this.ebookDir = ebookDir;
    }

    public List<EbookInfoDto> listEbooks() {
        if (!Files.isDirectory(ebookDir)) {
            return List.of();
        }
        List<EbookInfoDto> result = new ArrayList<>();
        try (Stream<Path> stream = Files.list(ebookDir)) {
            stream.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .forEach(p -> {
                        String fileName = p.getFileName().toString();
                        EbookInfoDto dto = new EbookInfoDto();
                        dto.setId(fileName);
                        dto.setFileName(fileName);
                        dto.setTitle(prettyTitle(fileName));
                        dto.setAuthor("Thư viện Số");
                        int dot = fileName.lastIndexOf('.');
                        dto.setFormat(dot > 0 ? fileName.substring(dot + 1).toUpperCase() : "TXT");
                        try {
                            dto.setSizeBytes(Files.size(p));
                        } catch (IOException e) {
                            dto.setSizeBytes(0);
                        }
                        result.add(dto);
                    });
        } catch (IOException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Không đọc được thư mục e-book: " + e.getMessage());
        }
        return result;
    }

    public Path resolveEbook(String ebookId) {
        if (ebookId == null || ebookId.isBlank() || ebookId.contains("..") || ebookId.contains("/") || ebookId.contains("\\")) {
            throw new ServiceException(StatusCode.BAD_REQUEST, "Mã e-book không hợp lệ");
        }
        Path p = ebookDir.resolve(ebookId).normalize();
        if (!p.startsWith(ebookDir.normalize()) || !Files.isRegularFile(p)) {
            throw new ServiceException(StatusCode.NOT_FOUND, "Không tìm thấy tệp e-book: " + ebookId);
        }
        return p;
    }

    private String prettyTitle(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return base.replace('_', ' ');
    }
}
