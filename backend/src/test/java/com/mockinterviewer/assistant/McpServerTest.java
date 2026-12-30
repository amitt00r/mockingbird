package com.mockinterviewer.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.AiOutputs.PlannedQuestion;
import com.mockinterviewer.ai.AiOutputs.ResumeTranscript;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.company.CompanyRepository;
import com.mockinterviewer.interview.InterviewRepository;
import com.mockinterviewer.interviewer.InterviewerRepository;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** The MCP server over real HTTP (JSON-RPC on POST /mcp), with Claude mocked out. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:mcptest;DB_CLOSE_DELAY=-1",
        "app.ai.max-questions=2"
})
@RequiredArgsConstructor
class McpServerTest
{

    private final InterviewRepository interviews;
    private final InterviewerRepository interviewers;
    private final CompanyRepository companies;
    private final CandidateRepository candidates;
    private final ObjectMapper json;

    private RestClient http;
    private int nextId = 1;

    @LocalServerPort int port;

    @MockitoBean InterviewAi ai;

    @BeforeEach
    void setUp()
    {
        interviews.deleteAll();
        candidates.deleteAll();
        interviewers.deleteAll();
        companies.deleteAll();
        // The AI reads a resume given as text back as it is.
        when(ai.readResume(any(), any(), anyBoolean())).thenAnswer(inv ->
                new ResumeTranscript(true, new String((byte[]) inv.getArgument(1), java.nio.charset.StandardCharsets.UTF_8)));
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void listsToolsAndManagesCompaniesAndInterviewers() throws Exception
    {
        rpc("initialize", Map.of("protocolVersion", "2025-06-18", "capabilities", Map.of(),
                "clientInfo", Map.of("name", "test", "version", "1")));
        JsonNode tools = rpc("tools/list", Map.of()).get("tools");
        assertThat(tools).extracting(t -> t.get("name").asText()).containsExactlyInAnyOrder("list_companies",
                "add_company", "list_interviewers", "add_interviewer", "list_interviews", "get_interview", "list_design_problems",
                "list_candidates", "add_candidate", "update_candidate_resume", "get_resume", "start_interview");

        JsonNode added = call("add_company", Map.of("name", "Acme", "industry", "Rockets"));
        assertThat(added.get("isError").asBoolean()).isFalse();
        assertThat(call("add_company", Map.of("name", "acme")).get("isError").asBoolean()).as("duplicate").isTrue();

        // The voice must come from the catalog.
        JsonNode noVoice = call("add_interviewer", Map.of("company", "Acme", "name", "Priya"));
        assertThat(noVoice.get("isError").asBoolean()).isTrue();
        assertThat(text(noVoice)).contains("voice");
        JsonNode unknownVoice = call("add_interviewer", Map.of("company", "Acme", "name", "Priya",
                "voice", "en-US-Nobody"));
        assertThat(unknownVoice.get("isError").asBoolean()).isTrue();
        assertThat(text(unknownVoice)).contains("Indian English", "en-IN-Priya:MAI-Voice-2.1");

        // Companies resolve by (partial) name.
        assertThat(call("add_interviewer", Map.of("company", "acm", "name", "Priya", "yearsOfExperience", 12,
                "voice", "en-in-priya:mai-voice-2.1")).get("isError").asBoolean()).isFalse();
        assertThat(text(call("list_interviewers", Map.of("company", "Acme"))))
                .contains("Priya", "\"voice\":\"en-IN-Priya:MAI-Voice-2.1\"");
        assertThat(text(call("list_companies", Map.of()))).contains("\"interviewerCount\":1");
        JsonNode unknown = call("list_interviewers", Map.of("company", "Globex"));
        assertThat(unknown.get("isError").asBoolean()).isTrue();
        assertThat(text(unknown)).contains("No company matches", "Acme");
    }

    @Test
    void addCompanyCreatesItsWholeRosterOrNothing() throws Exception
    {
        JsonNode badVoice = call("add_company", Map.of("name", "Initech", "interviewers", List.of(
                Map.of("name", "Priya Raman", "title", "Staff Engineer", "voice", "en-IN-Priya:MAI-Voice-2.1"),
                Map.of("name", "Kavitha Rao", "title", "HR Business Partner", "voice", "en-US-Nobody"))));
        assertThat(badVoice.get("isError").asBoolean()).isTrue();
        assertThat(text(badVoice)).contains("Kavitha Rao", "voice");
        assertThat(text(call("list_companies", Map.of()))).as("nothing half-made").doesNotContain("Initech");

        JsonNode added = call("add_company", Map.of("name", "Initech", "interviewers", List.of(
                Map.of("name", "Priya Raman", "title", "Staff Engineer", "yearsOfExperience", 14,
                        "voice", "en-IN-Priya:MAI-Voice-2.1"),
                Map.of("name", "Kavitha Rao", "title", "HR Business Partner", "voice", "en-IN-Priya:MAI-Voice-2.1"))));
        assertThat(added.get("isError").asBoolean()).isFalse();
        assertThat(text(added)).contains("Priya Raman", "Kavitha Rao");
        assertThat(text(call("list_interviewers", Map.of("company", "Initech"))))
                .contains("Staff Engineer", "HR Business Partner");
    }

    @Test
    void startInterviewNeedsAnEnrolledCandidateAndUsesTheirResume() throws Exception
    {
        when(ai.planInterview(any(), any())).thenReturn(List.of(new PlannedQuestion("Hello", "Tell me about you."),
                new PlannedQuestion("A", "Question A?"), new PlannedQuestion("B", "Question B?")));
        call("add_company", Map.of("name", "Acme"));
        call("add_interviewer", Map.of("company", "Acme", "name", "Priya", "voice",
                "en-IN-Priya:MAI-Voice-2.1"));

        assertThat(call("get_interview", Map.of()).get("isError").asBoolean()).as("no interviews yet").isTrue();
        JsonNode nobody = call("start_interview", Map.of("company", "Acme"));
        assertThat(nobody.get("isError").asBoolean()).isTrue();
        assertThat(text(nobody)).contains("No candidates are enrolled");

        JsonNode noResume = call("add_candidate", Map.of("name", "Alex"));
        assertThat(noResume.get("isError").asBoolean()).isTrue();
        assertThat(text(noResume)).contains("No resume");
        String resume = "Alex - backend engineer, 5 years of Java and Spring, built payment APIs and led a migration.";
        JsonNode added = call("add_candidate", Map.of("name", "Alex", "resumeText", resume));
        assertThat(added.get("isError").asBoolean()).as(text(added)).isFalse();

        // The only candidate is used without being named; a time limit sets the question count.
        JsonNode first = call("start_interview", Map.of("company", "Acme", "topics", List.of("Kafka")));
        assertThat(first.get("isError").asBoolean()).as(text(first)).isFalse();
        assertThat(json.readTree(text(first)).get("plannedQuestions").asInt()).isEqualTo(2);
        assertThat(json.readTree(text(first)).get("introduction").asBoolean()).isFalse();
        JsonNode second = call("start_interview", Map.of("company", "acme", "durationMinutes", 30));
        JsonNode result = json.readTree(text(second));
        assertThat(result.get("plannedMinutes").asInt()).isEqualTo(24);
        assertThat(result.get("candidateName").asText()).isEqualTo("Alex");
        assertThat(result.get("resume").asText()).isEqualTo("resume.txt");
        assertThat(result.get("url").asText()).startsWith("/interviews/");

        assertThat(json.readTree(text(call("get_resume", Map.of()))).get("text").asText()).isEqualTo(resume);
        assertThat(text(call("list_candidates", Map.of()))).contains("\"name\":\"Alex\"", "\"interviewCount\":2");
        assertThat(text(call("list_interviews", Map.of("candidate", "alex")))).contains("\"candidate\":\"Alex\"");

        // With two candidates, one has to be named.
        call("add_candidate", Map.of("name", "Sam Lee", "resumeText", "Sam Lee - data engineer, 7 years of Spark, "
                + "Airflow and Python pipelines."));
        JsonNode which = call("start_interview", Map.of("company", "Acme"));
        assertThat(which.get("isError").asBoolean()).isTrue();
        assertThat(text(which)).contains("Say which candidate", "Alex", "Sam Lee");
        JsonNode sams = json.readTree(text(call("start_interview", Map.of("company", "Acme", "candidate", "sam"))));
        assertThat(sams.get("candidateName").asText()).isEqualTo("Sam Lee");
        call("update_candidate_resume", Map.of("candidate", "Sam Lee", "resumeText", "Sam Lee - staff data "
                + "engineer, 8 years of Spark, Flink and Kafka streaming."));
        assertThat(text(call("get_resume", Map.of("candidate", "Sam Lee")))).contains("Flink");

        // At most three candidates.
        call("add_candidate", Map.of("name", "Kim", "resumeText", resume.replace("Alex", "Kim")));
        JsonNode fourth = call("add_candidate", Map.of("name", "Lee", "resumeText", resume.replace("Alex", "Lee")));
        assertThat(fourth.get("isError").asBoolean()).isTrue();
        assertThat(text(fourth)).contains("At most 3");

        // The whole interview: setup and every planned question with its status.
        JsonNode report = json.readTree(text(call("get_interview",
                Map.of("interviewId", json.readTree(text(first)).get("interviewId").asLong()))));
        assertThat(report.get("company").asText()).isEqualTo("Acme");
        assertThat(report.get("candidateName").asText()).isEqualTo("Alex");
        assertThat(report.get("focusTopics").get(0).asText()).contains("Kafka");
        assertThat(report.get("questions")).hasSize(2);
        assertThat(report.get("questions").get(0).get("question").asText()).isEqualTo("Tell me about you.");
        assertThat(report.get("questions").get(0).get("status").asText()).isEqualTo("CURRENT");
        assertThat(report.get("questions").get(1).get("followUps")).isEmpty();
        assertThat(text(call("get_interview", Map.of("interviewId", 999_999)))).contains("No interview with id");

        JsonNode panel = call("start_interview", Map.of("company", "Acme", "candidate", "Alex", "mode", "PANEL"));
        assertThat(panel.get("isError").asBoolean()).isTrue();
        assertThat(text(panel)).contains("panel needs at least 2");
    }

    @Test
    void startsASystemDesignRoundOnANamedProblem() throws Exception
    {
        call("add_company", Map.of("name", "Globex"));
        call("add_interviewer", Map.of("company", "Globex", "name", "Priya", "voice", "en-IN-Priya:MAI-Voice-2.1"));

        JsonNode caching = json.readTree(text(call("list_design_problems", Map.of("topic", "caching"))));
        assertThat(caching).isNotEmpty().allSatisfy(p -> assertThat(p.get("topics").toString()).contains("Caching"));

        // Naming the system is enough: the round type follows, typos are forgiven, no AI call is needed.
        String resume = "Alex - backend engineer, 8 years building large distributed systems in Java and Go.";
        call("add_candidate", Map.of("name", "Alex", "resumeText", resume));
        JsonNode started = call("start_interview", Map.of("company", "Globex", "designProblem", "Url Shorter"));
        assertThat(started.get("isError").asBoolean()).as(text(started)).isFalse();
        JsonNode result = json.readTree(text(started));
        assertThat(result.get("roundType").asText()).isEqualTo("SYSTEM_DESIGN");
        assertThat(result.get("plannedQuestions").asInt()).isEqualTo(1);
        assertThat(result.get("designProblem").asText()).isEqualTo("URL Shortener");

        JsonNode unknown = call("start_interview", Map.of("company", "Globex", "designProblem",
                "a quantum teleporter"));
        assertThat(unknown.get("isError").asBoolean()).isTrue();
        assertThat(text(unknown)).contains("no system design problem called \"a quantum teleporter\"")
                .contains("Closest:");
    }

    @Test
    void rejectsForeignHosts()
    {
        HttpClientErrorException e = org.junit.jupiter.api.Assertions.assertThrows(HttpClientErrorException.class,
                () -> http.post().uri("/mcp").header("Host", "evil.example").header("Origin", "http://evil.example")
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                        .body(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list")).retrieve().body(String.class));
        assertThat(e.getStatusCode().value()).isIn(403, 421);
    }

    private JsonNode call(String tool, Map<String, Object> args) throws Exception
    {
        return rpc("tools/call", Map.of("name", tool, "arguments", args));
    }

    private static String text(JsonNode callResult)
    {
        return callResult.get("content").get(0).get("text").asText();
    }

    private JsonNode rpc(String method, Map<String, Object> params) throws Exception
    {
        String body = http.post().uri("/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .body(Map.of("jsonrpc", "2.0", "id", nextId++, "method", method, "params", params))
                .retrieve().body(String.class);
        JsonNode response = json.readTree(body);
        assertThat(response.has("error")).as(body).isFalse();
        return response.get("result");
    }
}
