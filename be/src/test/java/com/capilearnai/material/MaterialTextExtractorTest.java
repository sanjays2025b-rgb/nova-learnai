package com.capilearnai.material;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class MaterialTextExtractorTest {

    private final MaterialTextExtractor extractor = new MaterialTextExtractor();

    @Test
    void extractsPdfText() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Chlorophyll absorbs light.");
                cs.endText();
            }
            doc.save(out);
        }
        assertThat(extractor.extract("notes.PDF", out.toByteArray())).contains("Chlorophyll absorbs light.");
    }

    @Test
    void extractsWordText() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("The light reactions happen in the thylakoids.");
            doc.write(out);
        }
        assertThat(extractor.extract("week1.docx", out.toByteArray())).contains("thylakoids");
    }

    @Test
    void extractsSlideText() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XMLSlideShow slides = new XMLSlideShow()) {
            slides.createSlide().createTextBox().setText("The Calvin cycle fixes carbon.");
            slides.write(out);
        }
        assertThat(extractor.extract("deck.pptx", out.toByteArray())).contains("Calvin cycle fixes carbon");
    }

    @Test
    void cleansPlainTextWhitespace() {
        String text = extractor.extract("notes.md", "  # Title\r\n\r\n\r\n\r\nLine\t\twith   gaps  \r\n".getBytes(StandardCharsets.UTF_8));
        assertThat(text).isEqualTo("# Title\n\nLine with gaps");
    }

    @Test
    void legacyFormatsGetAConversionHint() {
        ApiException ex = catchThrowableOfType(ApiException.class, () -> MaterialTextExtractor.typeOf("old.doc"));
        assertThat(ex.getCode()).isEqualTo(ErrorCodes.UNSUPPORTED_FILE);
        assertThat(ex.getMessage()).contains(".docx");
        ex = catchThrowableOfType(ApiException.class, () -> MaterialTextExtractor.typeOf("slides.ppt"));
        assertThat(ex.getMessage()).contains(".pptx");
        ex = catchThrowableOfType(ApiException.class, () -> MaterialTextExtractor.typeOf("virus.exe"));
        assertThat(ex.getCode()).isEqualTo(ErrorCodes.UNSUPPORTED_FILE);
    }

    @Test
    void corruptFileIsReportedNotSwallowed() {
        ApiException ex = catchThrowableOfType(ApiException.class,
                () -> extractor.extract("broken.pdf", "not a pdf".getBytes(StandardCharsets.UTF_8)));
        assertThat(ex.getCode()).isEqualTo(ErrorCodes.UNREADABLE_FILE);
        assertThat(ex.getStatus()).isEqualTo(400);
    }
}
