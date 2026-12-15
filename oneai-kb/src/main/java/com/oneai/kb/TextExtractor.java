package com.oneai.kb;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 文本提取：从上传文件的二进制内容中提取可读文本。
 *
 * <p>支持纯文本、Markdown、CSV、HTML 与 DOCX（zip 内 word/document.xml）。
 * PDF 需要额外解析库，当前版本会提示暂不支持。
 */
public final class TextExtractor {

    private static final int MAX_CONTENT_LENGTH = 20_000_000;

    private TextExtractor() {
    }

    /** 分页文本：{@code pageNo} 为 PDF 页码（从 1 开始），其他格式为空。 */
    public record PageText(Integer pageNo, String text) {
    }

    /** 图片没有可提取文本，入库时生成占位分块供人工补录描述。 */
    public static boolean isImage(String filename, String contentType) {
        String lower = filename == null ? "" : filename.toLowerCase();
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".bmp")
                || (contentType != null && contentType.toLowerCase().startsWith("image/"));
    }

    /**
     * 按页提取文本。PDF 逐页返回，用于页码级引用；其他格式退化为单页。
     */
    public static java.util.List<PageText> extractPages(String filename, String contentType, byte[] bytes) {
        String lower = filename == null ? "" : filename.toLowerCase();
        if (!lower.endsWith(".pdf") && (contentType == null || !contentType.contains("pdf"))) {
            return java.util.List.of(new PageText(null, extract(filename, contentType, bytes)));
        }
        try (org.apache.pdfbox.pdmodel.PDDocument document =
                     org.apache.pdfbox.pdmodel.PDDocument.load(bytes)) {
            org.apache.pdfbox.text.PDFTextStripper stripper = new org.apache.pdfbox.text.PDFTextStripper();
            stripper.setSortByPosition(true);
            java.util.List<PageText> pages = new java.util.ArrayList<>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(document);
                if (text != null && !text.isBlank()) {
                    pages.add(new PageText(page, text.replaceAll("\\n{3,}", "\n\n").strip()));
                }
            }
            if (pages.isEmpty()) {
                throw new com.oneai.common.error.ApiException(
                        com.oneai.common.error.ErrorType.VALIDATION, "PDF 未提取到文本，可能是扫描件，请先做 OCR");
            }
            return pages;
        } catch (com.oneai.common.error.ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "PDF 解析失败：" + ex.getMessage());
        }
    }

    public static String extract(String filename, String contentType, byte[] bytes) {
        String lower = filename == null ? "" : filename.toLowerCase();
        if (lower.endsWith(".docx")) {
            return extractDocx(bytes);
        }
        if (lower.endsWith(".pdf") || (contentType != null && contentType.contains("pdf"))) {
            return extractPdf(bytes);
        }
        if (lower.endsWith(".xlsx") || lower.endsWith(".xlsm")) {
            return extractExcel(bytes);
        }
        if (lower.endsWith(".pptx")) {
            return extractPptx(bytes);
        }
        if (lower.endsWith(".zip")) {
            return extractZip(bytes);
        }
        if (lower.endsWith(".gz")) {
            return extractGzip(bytes);
        }
        if (lower.endsWith(".doc") || lower.endsWith(".xls") || lower.endsWith(".ppt")) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION,
                    "暂不支持旧版 Office 格式，请另存为 docx / xlsx / pptx 后上传");
        }
        return decodeText(bytes);
    }

    private static String extractPdf(byte[] bytes) {
        try (org.apache.pdfbox.pdmodel.PDDocument document =
                     org.apache.pdfbox.pdmodel.PDDocument.load(bytes)) {
            org.apache.pdfbox.text.PDFTextStripper stripper = new org.apache.pdfbox.text.PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(document);
            if (text == null || text.isBlank()) {
                throw new com.oneai.common.error.ApiException(
                        com.oneai.common.error.ErrorType.VALIDATION, "PDF 未提取到文本，可能是扫描件，请先做 OCR");
            }
            return text.replaceAll("\\n{3,}", "\n\n").strip();
        } catch (com.oneai.common.error.ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "PDF 解析失败：" + ex.getMessage());
        }
    }

    private static String extractExcel(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook workbook =
                     new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            org.apache.poi.ss.usermodel.DataFormatter formatter =
                    new org.apache.poi.ss.usermodel.DataFormatter();
            for (org.apache.poi.ss.usermodel.Sheet sheet : workbook) {
                sb.append("## ").append(sheet.getSheetName()).append('\n');
                for (org.apache.poi.ss.usermodel.Row row : sheet) {
                    StringBuilder line = new StringBuilder();
                    for (org.apache.poi.ss.usermodel.Cell cell : row) {
                        String value = formatter.formatCellValue(cell);
                        if (!value.isBlank()) {
                            if (!line.isEmpty()) {
                                line.append(" | ");
                            }
                            line.append(value.strip());
                        }
                    }
                    if (!line.isEmpty()) {
                        sb.append(line).append('\n');
                    }
                }
                sb.append('\n');
            }
            return sb.toString().strip();
        } catch (Exception ex) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "Excel 解析失败：" + ex.getMessage());
        }
    }

    private static String extractPptx(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        try (org.apache.poi.xslf.usermodel.XMLSlideShow slideShow =
                     new org.apache.poi.xslf.usermodel.XMLSlideShow(new java.io.ByteArrayInputStream(bytes))) {
            int index = 1;
            for (org.apache.poi.xslf.usermodel.XSLFSlide slide : slideShow.getSlides()) {
                sb.append("## 第 ").append(index++).append(" 页\n");
                for (org.apache.poi.xslf.usermodel.XSLFShape shape : slide.getShapes()) {
                    if (shape instanceof org.apache.poi.xslf.usermodel.XSLFTextShape textShape) {
                        String text = textShape.getText();
                        if (text != null && !text.isBlank()) {
                            sb.append(text.strip()).append('\n');
                        }
                    }
                }
                sb.append('\n');
            }
            return sb.toString().strip();
        } catch (Exception ex) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "PPTX 解析失败：" + ex.getMessage());
        }
    }

    private static String decodeText(byte[] bytes) {
        String raw = new String(bytes, StandardCharsets.UTF_8);
        // 去掉 BOM
        if (!raw.isEmpty() && raw.charAt(0) == '\uFEFF') {
            raw = raw.substring(1);
        }
        return stripHtmlIfNeeded(raw);
    }

    private static String stripHtmlIfNeeded(String raw) {
        String trimmed = raw.stripLeading();
        if (!trimmed.startsWith("<")) {
            return raw;
        }
        if (trimmed.regionMatches(true, 0, "<!doctype html", 0, 14)
                || trimmed.regionMatches(true, 0, "<html", 0, 5)) {
            String noScript = raw.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ");
            String text = noScript.replaceAll("(?s)<[^>]+>", " ");
            return text.replaceAll("[ \\t\\x0B\\f\\r]+", " ").replaceAll("\\n{3,}", "\n\n").strip();
        }
        return raw;
    }

    private static String extractDocx(byte[] bytes) {
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = zip.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                        if (out.size() > MAX_CONTENT_LENGTH) {
                            break;
                        }
                    }
                    String xml = out.toString(StandardCharsets.UTF_8);
                    // 段落结束标记转换为换行，保留段落结构
                    String withBreaks = xml.replaceAll("</w:p>", "\n");
                    return stripTags(withBreaks);
                }
            }
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "DOCX 结构异常，未找到正文");
        } catch (IOException ex) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "DOCX 解析失败：" + ex.getMessage());
        }
    }

    private static String extractZip(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String lower = entry.getName().toLowerCase();
                if (!lower.endsWith(".txt") && !lower.endsWith(".md") && !lower.endsWith(".csv")
                        && !lower.endsWith(".docx") && !lower.endsWith(".json")) {
                    continue;
                }
                byte[] entryBytes = readAll(zip);
                sb.append('\n').append("--- ").append(entry.getName()).append(" ---\n");
                if (lower.endsWith(".docx")) {
                    sb.append(extractDocx(entryBytes));
                } else {
                    sb.append(decodeText(entryBytes));
                }
            }
        } catch (IOException ex) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "ZIP 解析失败：" + ex.getMessage());
        }
        return sb.toString().strip();
    }

    private static String extractGzip(byte[] bytes) {
        try (GZIPInputStream gz = new GZIPInputStream(new java.io.ByteArrayInputStream(bytes))) {
            return decodeText(readAll(gz));
        } catch (IOException ex) {
            throw new com.oneai.common.error.ApiException(
                    com.oneai.common.error.ErrorType.VALIDATION, "GZIP 解析失败：" + ex.getMessage());
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static String stripTags(String xml) {
        return xml.replaceAll("(?s)<[^>]+>", "")
                .replaceAll("&amp;", "&")
                .replaceAll("&lt;", "<")
                .replaceAll("&gt;", ">")
                .replaceAll("&quot;", "\"")
                .replaceAll("&apos;", "'")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }
}
