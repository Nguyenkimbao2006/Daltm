package vn.edu.library.common.dto;

public class EbookInfoDto {
    private String id;
    private String title;
    private String author;
    private String fileName;
    private long sizeBytes;
    private String format;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getAuthor() { return author; }
    public void setAuthor(String author) { this.author = author; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(long sizeBytes) { this.sizeBytes = sizeBytes; }

    public String getFormat() { return format; }
    public void setFormat(String format) { this.format = format; }
}
