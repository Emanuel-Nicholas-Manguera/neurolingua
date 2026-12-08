package app.neurolingua.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

final class AssessmentPdf {
    private AssessmentPdf() { }

    static byte[] create(Context context, List<Assessment> assessments) throws IOException {
        if (assessments == null || assessments.isEmpty()) {
            throw new IllegalArgumentException("At least one assessment is required");
        }
        for (Assessment assessment : assessments) {
            if (!AssessmentStore.SCORED.equals(assessment.status())) {
                throw new IllegalArgumentException("Only scored assessments can be exported");
            }
        }

        PdfDocument document = new PdfDocument();
        try {
            PageWriter writer = new PageWriter(context, document);
            writer.paragraph(context.getString(R.string.pdf_title), 25, true);
            writer.paragraph(context.getString(R.string.pdf_generated,
                    LocalDate.now().toString()), 11, false);
            writer.spacer(12);
            for (Assessment assessment : assessments) {
                writer.rule();
                writer.paragraph(context.getString(R.string.pdf_assessment_date,
                        assessment.displayDate()), 18, true);
                writer.paragraph(context.getString(R.string.pdf_score,
                        assessment.score(), assessment.totalPoints()), 14, true);
                boolean selfAdministered = assessment.items().stream()
                        .anyMatch(item -> item.source().startsWith("self-"));
                if (selfAdministered) {
                    writer.paragraph("Mode: Self-Administered (Auto-Scored)", 11, true);
                }
                writer.spacer(5);
                for (Assessment.Item item : assessment.items()) {
                    writer.paragraph(context.getString(R.string.pdf_question,
                            item.position() + 1, item.prompt()), 13, true);
                    writer.paragraph(context.getString(R.string.pdf_answer, item.answer()), 12, false);
                    if (item.source().startsWith("self-")) {
                        writer.paragraph("Auto-scoring mode · " + item.source(), 10, true);
                    }
                    writer.paragraph(context.getString(R.string.pdf_item_score,
                            item.mark(), item.maxPoints()), 11, false);
                    writer.spacer(6);
                }
                writer.spacer(12);
            }
            writer.finish();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.writeTo(output);
            return output.toByteArray();
        } finally {
            document.close();
        }
    }

    private static final class PageWriter {
        private static final int WIDTH = 595;
        private static final int HEIGHT = 842;
        private static final float MARGIN = 48;
        private static final float BOTTOM = HEIGHT - 48;

        private final Context context;
        private final PdfDocument document;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private PdfDocument.Page page;
        private Canvas canvas;
        private float y;
        private int pageNumber;

        PageWriter(Context context, PdfDocument document) {
            this.context = context;
            this.document = document;
            beginPage();
        }

        void paragraph(String text, float size, boolean bold) {
            paint.setColor(Color.BLACK);
            paint.setTextSize(size);
            paint.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
            float lineHeight = size * 1.4f;
            for (String paragraph : text.split("\\R", -1)) {
                String line = "";
                for (String word : paragraph.split("\\s+")) {
                    if (word.isEmpty()) continue;
                    String candidate = line.isEmpty() ? word : line + " " + word;
                    if (paint.measureText(candidate) <= WIDTH - 2 * MARGIN) {
                        line = candidate;
                        continue;
                    }
                    if (!line.isEmpty()) {
                        drawLine(line, lineHeight);
                        line = "";
                    }
                    while (paint.measureText(word) > WIDTH - 2 * MARGIN) {
                        int split = fittingPrefix(word);
                        drawLine(word.substring(0, split), lineHeight);
                        word = word.substring(split);
                    }
                    line = word;
                }
                if (!line.isEmpty()) drawLine(line, lineHeight);
                else if (paragraph.isEmpty()) y += lineHeight;
            }
            y += size * .25f;
        }

        void spacer(float amount) {
            y += amount;
        }

        void finish() {
            finishPage();
        }

        void rule() {
            ensureSpace(14);
            paint.setColor(Color.LTGRAY);
            paint.setStrokeWidth(1);
            canvas.drawLine(MARGIN, y, WIDTH - MARGIN, y, paint);
            y += 14;
        }

        private void drawLine(String line, float lineHeight) {
            ensureSpace(lineHeight);
            paint.setColor(Color.BLACK);
            canvas.drawText(line, MARGIN, y + lineHeight * .75f, paint);
            y += lineHeight;
        }

        private int fittingPrefix(String word) {
            int end = 1;
            while (end < word.length()
                    && paint.measureText(word, 0, end + 1) <= WIDTH - 2 * MARGIN) end++;
            return end;
        }

        private void ensureSpace(float height) {
            if (y + height > BOTTOM) {
                finishPage();
                beginPage();
            }
        }

        private void beginPage() {
            pageNumber++;
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, pageNumber).create();
            page = document.startPage(info);
            canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            y = MARGIN;
            if (pageNumber > 1) paragraph(context.getString(R.string.pdf_title), 12, true);
        }

        private void finishPage() {
            paint.setColor(Color.GRAY);
            paint.setStrokeWidth(1);
            canvas.drawLine(MARGIN, HEIGHT - 34, WIDTH - MARGIN, HEIGHT - 34, paint);
            paint.setTextSize(9);
            paint.setTypeface(Typeface.DEFAULT);
            canvas.drawText(context.getString(R.string.pdf_footer, pageNumber),
                    MARGIN, HEIGHT - 18, paint);
            document.finishPage(page);
        }
    }
}
