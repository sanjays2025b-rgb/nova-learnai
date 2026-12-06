package com.capilearnai.material;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.sl.extractor.SlideShowExtractor;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/**
 * Extracts plain text from uploaded teaching material so the AI can read it.
 * Supported: PDF, Word (.docx), PowerPoint (.pptx), plain text and Markdown.
 */
@Component
public class MaterialTextExtractor {

    /** Large enough for a long chapter; prevents a huge file from flooding the database and prompts. */
    public static final int MAX_TEXT_CHARS = 400_000;

    public enum FileType { PDF, DOCX, PPTX, TEXT }

    static final Map<String, FileType> EXTENSIONS = Map.of(
            "pdf", FileType.PDF,
            "docx", FileType.DOCX,
            "pptx", FileType.PPTX,
            "txt", FileType.TEXT,
            "md", FileType.TEXT);

    public static FileType typeOf(String fileName) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1);
        FileType type = EXTENSIONS.get(ext);
        if (type == null) {
            String hint = switch (ext) {
                case "doc" -> " Save the document as .docx and upload it again.";
                case "ppt" -> " Save the presentation as .pptx and upload it again.";
                default -> "";
            };
            throw ApiException.badRequest(ErrorCodes.UNSUPPORTED_FILE,
                    "Unsupported file type. Upload a PDF, Word (.docx), PowerPoint (.pptx) or text file." + hint);
        }
        return type;
    }

    public String extract(String fileName, byte[] bytes) {
        FileType type = typeOf(fileName);
        String raw;
        try {
            raw = switch (type) {
                case PDF -> pdf(bytes);
                case DOCX -> docx(bytes);
                case PPTX -> pptx(bytes);
                case TEXT -> new String(bytes, StandardCharsets.UTF_8);
            };
        } catch (IOException | RuntimeException e) {
            throw ApiException.badRequest(ErrorCodes.UNREADABLE_FILE,
                    "The file could not be read. It may be damaged or password-protected.");
        }
        return clean(raw);
    }

    private static String pdf(byte[] bytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new IOException("encrypted");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    private static String docx(byte[] bytes) throws IOException {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes));
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        }
    }

    private static String pptx(byte[] bytes) throws IOException {
        try (XMLSlideShow slides = new XMLSlideShow(new ByteArrayInputStream(bytes));
             SlideShowExtractor<?, ?> extractor = new SlideShowExtractor<>(slides)) {
            extractor.setNotesByDefault(true);
            return extractor.getText();
        }
    }

    /** Normalises line endings and whitespace, collapses runs of blank lines and caps the length. */
    static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n').replace(' ', ' ');
        text = text.replaceAll("[\\t\\x0B\\f ]+", " ");
        text = text.replaceAll(" *\n *", "\n");
        text = text.replaceAll("\n{3,}", "\n\n");
        text = text.strip();
        return text.length() > MAX_TEXT_CHARS ? text.substring(0, MAX_TEXT_CHARS) : text;
    }
}
