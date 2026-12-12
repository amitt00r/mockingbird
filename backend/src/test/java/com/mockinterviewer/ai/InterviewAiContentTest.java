package com.mockinterviewer.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.ai.AiContent.Document;
import com.mockinterviewer.ai.AiContent.Image;
import com.mockinterviewer.ai.AiContent.Text;
import com.mockinterviewer.company.Company;
import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewMode;
import com.mockinterviewer.interview.TurnWhiteboard;
import com.mockinterviewer.interviewer.Interviewer;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

/** The shape of every interview request: what is cached, and where the parts that change go. */
class InterviewAiContentTest
{

    private final Company company = new Company("Acme", "Tech", "", "", null);
    private final Interviewer priya = new Interviewer("Priya", "Staff Engineer", 12, "Java", "", null, company);

    @Test
    void eachTurnIsItsOwnBlockAndTheTaskComesAfterTheLastBreakpoint()
    {
        Interview interview = interview("cv.txt", "text/plain", "Alex, Java engineer".getBytes(StandardCharsets.UTF_8));
        var intro = interview.plan(priya, "Introduction", "Tell me about yourself.");
        var design = interview.plan(priya, "System design", "Design a URL shortener on the whiteboard.", true);
        interview.ask(intro).recordAnswer("Hi.", 5, null);
        interview.ask(design).recordAnswer("Here is v1.", 60, new TurnWhiteboard(new byte[] {1}, null, "Boxes: API"));

        List<AiContent> content = InterviewAi.content(interview, 2, "TASK");

        assertThat(content.getFirst()).isInstanceOf(Document.class);
        assertThat(content.get(1)).isInstanceOfSatisfying(Text.class, t -> assertThat(t.cacheBreakpoint()).isTrue());
        assertThat(content).anyMatch(c -> c instanceof Image);
        Text last = (Text) content.getLast();
        assertThat(last.text()).isEqualTo("</transcript>\n\nTASK");
        assertThat(last.cacheBreakpoint()).isFalse();
        Text lastTurn = (Text) content.get(content.size() - 2);
        assertThat(lastTurn.cacheBreakpoint()).isTrue();
        assertThat(lastTurn.text()).contains("Boxes: API").doesNotContain("</transcript>");
        Text firstTurn = (Text) content.get(2);
        assertThat(firstTurn.text()).startsWith("<transcript>\nQuestion 1 (introduction)").contains("Hi.")
                .doesNotContain("URL shortener");
        assertThat(content).filteredOn(c -> c instanceof Text t && t.cacheBreakpoint()).hasSize(2);
        assertThat(content).filteredOn(c -> c instanceof Text t && t.text().isEmpty()).isEmpty();
    }

    /** What makes the cache hit: the request for the next turn starts with exactly this request's blocks. */
    @Test
    void theNextTurnsRequestRepeatsThisOnesBlocksUpToItsBreakpoint()
    {
        Interview interview = interview("cv.txt", "text/plain", "Alex".getBytes(StandardCharsets.UTF_8));
        var intro = interview.plan(priya, "Introduction", "Tell me about yourself.");
        var second = interview.plan(priya, "Java", "How does the JVM collect garbage?");
        interview.ask(intro).recordAnswer("Hi.", 5, null);
        List<AiContent> before = InterviewAi.content(interview, 2, "TASK ONE");

        interview.ask(second).recordAnswer("Generations.", 30, null);
        List<AiContent> after = InterviewAi.content(interview, 2, "TASK TWO");

        int breakpoint = before.size() - 2;
        assertThat(((Text) before.get(breakpoint)).cacheBreakpoint()).isTrue();
        for (int i = 0; i <= breakpoint; i++)
        {
            AiContent a = before.get(i), b = after.get(i);
            if (a instanceof Text ta && b instanceof Text tb)
            {
                assertThat(tb.text()).as("block %d", i).isEqualTo(ta.text());
            }
            else
            {
                assertThat(b).as("block %d", i).isEqualTo(a);
            }
        }
        assertThat(((Text) after.get(breakpoint)).cacheBreakpoint()).as("no longer the last turn").isFalse();
    }

    /** A new board on a later answer must not change the blocks before it, or the whole transcript is re-cached. */
    @Test
    void aTurnCallKeepsEveryBoardSoANewOneLeavesTheCachedTurnsAlone()
    {
        Interview interview = interview("cv.txt", "text/plain", "Alex".getBytes(StandardCharsets.UTF_8));
        var intro = interview.plan(priya, "Introduction", "Tell me about yourself.");
        var design = interview.plan(priya, "System design", "Design a URL shortener on the whiteboard.", true);
        interview.ask(intro).recordAnswer("Hi.", 5, null);
        interview.ask(design).recordAnswer("Here is v1.", 60, new TurnWhiteboard(new byte[] {1}, null, "Boxes: API"));
        List<AiContent> before = InterviewAi.content(interview, 2, "TASK ONE", InterviewAi.ContextUse.TURN);

        interview.askFollowUp(priya, "Add a cache?", true);
        interview.getTurns().getLast().recordAnswer("Added Redis.", 30,
                new TurnWhiteboard(new byte[] {2}, null, "Boxes: API, Cache"));
        List<AiContent> after = InterviewAi.content(interview, 2, "TASK TWO", InterviewAi.ContextUse.TURN);

        assertThat(((Text) before.get(1)).text()).contains("<turn_rules>");
        int breakpoint = before.size() - 2;
        for (int i = 0; i <= breakpoint; i++)
        {
            AiContent a = before.get(i), b = after.get(i);
            if (a instanceof Text ta && b instanceof Text tb)
            {
                assertThat(tb.text()).as("block %d", i).isEqualTo(ta.text());
            }
            else
            {
                assertThat(b).as("block %d", i).isEqualTo(a);
            }
        }
        assertThat(after).filteredOn(c -> c instanceof Image).hasSize(2);
        // Other calls show the latest board only and leave the turn rules out.
        List<AiContent> report = InterviewAi.content(interview, 2, "TASK", InterviewAi.ContextUse.CACHED);
        assertThat(report).filteredOn(c -> c instanceof Image).hasSize(1);
        assertThat(((Text) report.get(1)).text()).doesNotContain("<turn_rules>");
    }

    /** Planning, the panel and the final report are read once: a cache write would cost more than it saves. */
    @Test
    void aOneOffCallHasNoCacheBreakpoints()
    {
        Interview interview = interview("cv.txt", "text/plain", "Alex".getBytes(StandardCharsets.UTF_8));
        var intro = interview.plan(priya, "Introduction", "Tell me about yourself.");
        interview.ask(intro).recordAnswer("Hi.", 5, null);

        List<AiContent> content = InterviewAi.content(interview, 2, "TASK", InterviewAi.ContextUse.ONCE);

        assertThat(content).noneMatch(c -> c instanceof Text t && t.cacheBreakpoint());
        assertThat(((Text) content.getLast()).text()).endsWith("TASK");
        assertThat(InterviewAi.ContextUse.of(AiAction.EVALUATE_INTERVIEW)).isEqualTo(InterviewAi.ContextUse.ONCE);
        assertThat(InterviewAi.ContextUse.of(AiAction.EVALUATE_ANSWER)).isEqualTo(InterviewAi.ContextUse.TURN);
        assertThat(InterviewAi.ContextUse.of(AiAction.WRITE_STUDY_GUIDE)).isEqualTo(InterviewAi.ContextUse.CACHED);
    }

    @Test
    void withNoTranscriptYetOnlyTheSetupIsABreakpoint()
    {
        Interview interview = interview("cv.txt", "text/plain", "Alex".getBytes(StandardCharsets.UTF_8));

        List<AiContent> content = InterviewAi.content(interview, 2, "TASK");

        assertThat(content).filteredOn(c -> c instanceof Text t && t.cacheBreakpoint()).hasSize(1);
        assertThat(((Text) content.getLast()).text()).endsWith("TASK");
    }

    @Test
    void aPdfResumeIsSentAsItsTextUnlessItHasNone() throws Exception
    {
        String line = "Alex Doe - Staff Engineer. ".repeat(12);
        Document text = (Document) InterviewAi.resume(interview("cv.pdf", "application/pdf", pdf(line)));
        assertThat(text.pdf()).isFalse();
        assertThat(new String(text.data(), StandardCharsets.UTF_8)).contains("Alex Doe - Staff Engineer.");

        byte[] scanned = pdf(null);
        Document pdf = (Document) InterviewAi.resume(interview("scan.pdf", "application/pdf", scanned));
        assertThat(pdf.pdf()).isTrue();
        assertThat(pdf.data()).isEqualTo(scanned);
    }

    private Interview interview(String fileName, String contentType, byte[] resume)
    {
        return new Interview("Alex", null, null, company, InterviewMode.ONE_ON_ONE, List.of(priya), fileName,
                contentType, resume);
    }

    /** A one-page PDF with {@code line} on it (or an empty page). */
    private static byte[] pdf(String line) throws Exception
    {
        try (PDDocument doc = new PDDocument())
        {
            PDPage page = new PDPage();
            doc.addPage(page);
            if (line != null)
            {
                try (PDPageContentStream stream = new PDPageContentStream(doc, page))
                {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 8);
                    stream.newLineAtOffset(20, 700);
                    stream.showText(line);
                    stream.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }
}
