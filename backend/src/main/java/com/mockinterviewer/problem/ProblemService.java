package com.mockinterviewer.problem;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import com.mockinterviewer.ai.InterviewAi;
import com.mockinterviewer.ai.InterviewAi.CatalogRequest;
import com.mockinterviewer.code.CodeRunner;
import com.mockinterviewer.code.CodeRunner.Verification;
import com.mockinterviewer.code.CodeRunner.VerifyStatus;
import com.mockinterviewer.common.NotFoundException;
import com.mockinterviewer.interview.CodeLanguage;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The coding problem catalog: seeds it from {@code problems/catalog.json}, picks a round's problems in code
 * ({@link ProblemSelector}) from the catalog and the candidate's {@link ProblemAttempt}s, writes up a problem's
 * {@link ProblemDefinition} the first time it is picked (the only AI call, one for all missing problems) and
 * records attempts when interviews end. The only class that touches the problem repositories.
 */
@Service
@Transactional
@Slf4j
public class ProblemService
{

    /** Company names that don't contain their catalog tag. */
    public static final Map<String, String> COMPANY_ALIASES = Map.of(
            "facebook", "meta",
            "aws", "amazon",
            "alphabet", "google",
            "youtube", "google",
            "bytedance", "tiktok",
            "twitter", "x");

    /** The longest catalog summary: the statement's first paragraph, cut at a word. */
    public static final int SUMMARY_CHARS = 220;

    private final ProblemRepository problems;
    private final ProblemDefinitionRepository definitions;
    private final ProblemAttemptRepository attempts;
    private final InterviewAi ai;
    private final CodeRunner codeRunner;
    private final ObjectMapper json;
    private final Resource catalogFile;
    private final Resource[] bundledDefinitions;
    private final boolean resyncDefinitions;

    /** The catalog file's slugs, read when seeding. */
    private volatile Set<String> activeSlugs;

    public ProblemService(ProblemRepository problems, ProblemDefinitionRepository definitions,
            ProblemAttemptRepository attempts, InterviewAi ai, CodeRunner codeRunner, ObjectMapper json,
            @Value("${app.problems.catalog:classpath:problems/catalog.json}") Resource catalogFile,
            @Value("${app.problems.definitions:classpath*:problems/definitions/*.json}") Resource[] bundledDefinitions,
            @Value("${app.problems.resync-definitions:true}") boolean resyncDefinitions)
    {
        this.problems = problems;
        this.definitions = definitions;
        this.attempts = attempts;
        this.ai = ai;
        this.codeRunner = codeRunner;
        this.json = json;
        this.catalogFile = catalogFile;
        this.bundledDefinitions = bundledDefinitions;
        this.resyncDefinitions = resyncDefinitions;
    }

    /** One line of the catalog file. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CatalogEntry(String slug, String title, Difficulty difficulty, ProblemKind kind,
            List<Concept> concepts, List<String> companies)
    {
    }

    /** Reads and checks the catalog file; fails with the offending entry rather than seeding half of it. */
    public List<CatalogEntry> readCatalog()
    {
        try (InputStream in = catalogFile.getInputStream())
        {
            return parseCatalog(in, json);
        }
        catch (IOException e)
        {
            throw new IllegalStateException("Can't read the problem catalog " + catalogFile + ": " + e.getMessage(), e);
        }
    }

    static List<CatalogEntry> parseCatalog(InputStream in, ObjectMapper json) throws IOException
    {
        List<CatalogEntry> entries = json.readValue(in, new TypeReference<List<CatalogEntry>>()
        {
        });
        Set<String> slugs = new HashSet<>();
        for (CatalogEntry e : entries)
        {
            if (e.slug() == null || e.slug().isBlank() || e.title() == null || e.title().isBlank()
                    || e.difficulty() == null || e.kind() == null || e.concepts() == null || e.concepts().isEmpty()
                    || e.concepts().contains(null))
            {
                throw new IllegalStateException("Incomplete problem catalog entry: " + e);
            }
            if (!slugs.add(e.slug()))
            {
                throw new IllegalStateException("Duplicate problem catalog slug: " + e.slug());
            }
        }
        return entries;
    }

    /**
     * Adds new catalog entries and updates changed ones, by slug. Rows no longer in the file are kept, since
     * attempts refer to them, but are not picked.
     */
    public void seedCatalog()
    {
        List<CatalogEntry> entries = readCatalog();
        activeSlugs = entries.stream().map(CatalogEntry::slug).collect(Collectors.toUnmodifiableSet());
        Map<String, Problem> existing = problems.findAll().stream()
                .collect(Collectors.toMap(Problem::getSlug, p -> p));
        int added = 0;
        for (CatalogEntry e : entries)
        {
            Problem p = existing.get(e.slug());
            if (p == null)
            {
                p = new Problem(e.slug());
                added++;
            }
            p.update(e.title().strip(), e.difficulty(), e.kind(), e.concepts().getFirst(),
                    EnumSet.copyOf(e.concepts()), e.companies() == null ? Set.of()
                            : e.companies().stream().map(ProblemService::tagKey).collect(Collectors.toSet()));
            problems.save(p);
        }
        BundledSync bundled = syncBundledDefinitions();
        log.info("Problem catalog: {} problems ({} new), {} written up ({} stored and {} re-synced from bundled files)",
                entries.size(), added, definitions.count(), bundled.stored(), bundled.resynced());
    }

    /** What a sync of the bundled write-ups changed. */
    record BundledSync(int stored, int resynced)
    {
    }

    /**
     * Syncs the write-ups shipped with the app ({@code problems/definitions/<slug>.json}) into the database, so their
     * first pick costs no AI call. A problem with no write-up gets the file's. With {@code app.problems.resync-definitions}
     * (on by default) the files are the source of truth for the problems they cover: a stored write-up that didn't come
     * from the file as it is now (the file changed, the AI wrote it, or it was stored before files were tracked) is
     * replaced. Each file's SHA-256 is kept on the write-up, so an unchanged file costs one hash per start and a write-up
     * corrected by verification is never overwritten with the same file. Stored write-ups are unverified and checked on
     * first use; past interviews keep their own copies. Unknown slugs and unreadable or incomplete files are skipped with
     * a warning.
     */
    BundledSync syncBundledDefinitions()
    {
        Map<String, Problem> bySlug = problems.findAll().stream().collect(Collectors.toMap(Problem::getSlug, p -> p));
        int stored = 0;
        int resynced = 0;
        for (Resource file : bundledDefinitions)
        {
            String name = file.getFilename();
            Problem p = name == null ? null : bySlug.get(name.replaceFirst("\\.json$", ""));
            if (p == null)
            {
                log.warn("Bundled problem write-up {} names no catalog problem; skipped", name);
                continue;
            }
            Optional<ProblemDefinition> existing = definitions.findById(p.getId());
            if (existing.isPresent() && !resyncDefinitions)
            {
                continue;
            }
            try (InputStream in = file.getInputStream())
            {
                byte[] bytes = in.readAllBytes();
                String hash = sha256(bytes);
                if (existing.isPresent() && hash.equals(existing.get().getBundledHash()))
                {
                    continue;
                }
                CodingProblem definition = json.readValue(bytes, CodingProblem.class);
                if (definition == null || !definition.hasTests() || definition.referenceSolution() == null)
                {
                    log.warn("Bundled problem write-up {} is incomplete; skipped", name);
                    continue;
                }
                if (existing.isPresent())
                {
                    existing.get().resync(definition, hash);
                    resynced++;
                }
                else
                {
                    definitions.save(ProblemDefinition.bundled(p.getId(), definition, hash));
                    stored++;
                }
            }
            catch (IOException e)
            {
                log.warn("Bundled problem write-up {} can't be read ({}); skipped", name, e.getMessage());
            }
        }
        return new BundledSync(stored, resynced);
    }

    private static String sha256(byte[] bytes)
    {
        try
        {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException("SHA-256 is missing from this JVM", e);
        }
    }

    /** What one coding slot asks for: its focus topic (null for none) and the difficulties it may have. */
    public record SlotRequest(String topic, Set<Difficulty> difficulties)
    {
    }

    /** A picked problem with its write-up, ready to plan. */
    public record PickedProblem(Long problemId, String slug, Concept mainConcept, CodingProblem definition)
    {
    }

    /**
     * Picks one problem per slot for this candidate at this company (see {@link ProblemSelector} for the rules)
     * and returns each with its definition, writing up the ones that have none in a single AI call.
     */
    public List<PickedProblem> pick(Long candidateId, String companyName, List<SlotRequest> slots)
    {
        return pick(candidateId, companyName, slots, List.of());
    }

    /**
     * As above; {@code requiredSlugs} are problems the candidate chose: they fill the first slots, in order, whatever
     * the repeat rules say, and the remaining slots are picked as usual (never the same problem twice).
     */
    public List<PickedProblem> pick(Long candidateId, String companyName, List<SlotRequest> slots,
            List<String> requiredSlugs)
    {
        return pick(candidateId, companyName, slots, requiredSlugs, ThreadLocalRandom.current());
    }

    List<PickedProblem> pick(Long candidateId, String companyName, List<SlotRequest> slots, Random random)
    {
        return pick(candidateId, companyName, slots, List.of(), random);
    }

    List<PickedProblem> pick(Long candidateId, String companyName, List<SlotRequest> slots,
            List<String> requiredSlugs, Random random)
    {
        List<Problem> catalog = catalogInFile();
        Map<String, Problem> bySlug = catalog.stream().collect(Collectors.toMap(Problem::getSlug, p -> p));
        List<Problem> required = requiredSlugs.stream().map(bySlug::get).filter(p -> p != null)
                .limit(slots.size()).toList();
        Set<Long> requiredIds = required.stream().map(Problem::getId).collect(Collectors.toSet());
        Map<Long, ProblemSelector.History> history = ProblemSelector.history(attempts.findByCandidate(candidateId),
                Instant.now());
        Set<String> tags = companyTags(companyName, catalog);
        List<ProblemSelector.Pick> chosen = required.stream().map(p -> new ProblemSelector.Pick(p, -1)).toList();
        List<ProblemSelector.Pick> rest = new ProblemSelector(
                catalog.stream().filter(p -> !requiredIds.contains(p.getId())).toList(), history, tags, random)
                .pick(slots.subList(required.size(), slots.size()).stream()
                        .map(s -> new ProblemSelector.Slot(Concept.forTopic(s.topic()), s.difficulties())).toList());
        List<ProblemSelector.Pick> picks = new ArrayList<>(chosen);
        picks.addAll(rest);
        if (picks.size() < slots.size())
        {
            throw new IllegalStateException("The problem catalog has too few problems for this round.");
        }
        log.info("Picked problems for candidate {} at {} (tags {}): {}", candidateId, companyName, tags,
                picks.stream().map(p -> p.problem().getSlug()
                        + (p.level() < 0 ? " (chosen)" : p.level() > 0 ? " (level " + p.level() + ")" : ""))
                        .toList());
        Map<Long, CodingProblem> written = definitionsOf(picks.stream().map(ProblemSelector.Pick::problem).toList());
        return picks.stream().map(p -> new PickedProblem(p.problem().getId(), p.problem().getSlug(),
                p.problem().getMainConcept(), written.get(p.problem().getId()))).toList();
    }

    /** The problems that are still in the catalog file (seeding keeps removed ones for their attempts). */
    private List<Problem> catalogInFile()
    {
        Set<String> slugs = activeSlugs;
        if (slugs == null)
        {
            slugs = readCatalog().stream().map(CatalogEntry::slug).collect(Collectors.toUnmodifiableSet());
            activeSlugs = slugs;
        }
        Set<String> active = slugs;
        return problems.findAll().stream().filter(p -> active.contains(p.getSlug())).toList();
    }

    /**
     * Each problem's definition: a verified one as stored; an unverified one checked again (and dropped if its
     * reference disagrees with its examples); missing ones written in one AI call and stored, unless their
     * reference disagrees with their own examples, in which case they are used this once and written again next
     * time.
     */
    private Map<Long, CodingProblem> definitionsOf(List<Problem> picked)
    {
        Map<Long, CodingProblem> result = new LinkedHashMap<>();
        List<Problem> missing = new ArrayList<>();
        for (Problem p : picked)
        {
            Optional<ProblemDefinition> stored = definitions.findById(p.getId());
            if (stored.isEmpty())
            {
                missing.add(p);
                continue;
            }
            ProblemDefinition d = stored.get();
            if (d.isVerified())
            {
                result.put(p.getId(), d.getDefinition());
                continue;
            }
            Verification v = codeRunner.verification(d.getDefinition());
            switch (v.status())
            {
                case VERIFIED ->
                {
                    d.markVerified(v.problem());
                    result.put(p.getId(), v.problem());
                }
                case UNVERIFIED -> result.put(p.getId(), d.getDefinition());
                case DISAGREES ->
                {
                    log.warn("Problem {}: its stored write-up fails its own examples; writing it again", p.getSlug());
                    definitions.delete(d);
                    missing.add(p);
                }
            }
        }
        if (!missing.isEmpty())
        {
            List<CodingProblem> written = ai.writeCatalogProblems(missing.stream().map(p -> new CatalogRequest(
                    p.getTitle(), p.getDifficulty().name(), p.getConcepts().stream().sorted().map(Concept::label).toList(),
                    p.getKind().name())).toList());
            for (int i = 0; i < missing.size(); i++)
            {
                Problem p = missing.get(i);
                Verification v = codeRunner.verification(written.get(i));
                if (v.status() == VerifyStatus.DISAGREES)
                {
                    log.warn("Problem {}: the new write-up fails its own examples; used once, not stored", p.getSlug());
                }
                else
                {
                    definitions.save(new ProblemDefinition(p.getId(), v.problem(), v.status() == VerifyStatus.VERIFIED));
                }
                result.put(p.getId(), v.problem());
            }
            log.info("Wrote up {} catalog problems: {}", missing.size(), missing.stream().map(Problem::getSlug).toList());
        }
        return result;
    }

    /**
     * A catalog problem as the catalog browser and the Coding problems page list it: no write-up, only whether there
     * is one. {@code solved}: any of the candidate's attempts solved it well ({@link ProblemAttempt#solvedWell}).
     */
    public record CatalogItem(Long id, String slug, String title, Difficulty difficulty, ProblemKind kind,
            List<String> concepts, List<String> companies, boolean written, String summary, LastAttempt lastAttempt,
            boolean solved)
    {
    }

    /** A statement's first paragraph, without backticks, at most {@link #SUMMARY_CHARS}; null without one. */
    static String summary(CodingProblem p)
    {
        if (p == null || p.statement() == null || p.statement().isBlank())
        {
            return null;
        }
        String first = p.statement().strip().split("\\n\\s*\\n")[0].replace("`", "").replaceAll("\\s+", " ").strip();
        if (first.length() <= SUMMARY_CHARS)
        {
            return first;
        }
        int cut = first.lastIndexOf(' ', SUMMARY_CHARS - 1);
        return first.substring(0, cut > 0 ? cut : SUMMARY_CHARS - 1) + "…";
    }

    /** The candidate's most recent go at a problem they reached: when, how, and the last code's tests. */
    public record LastAttempt(Instant at, AttemptStatus status, Integer score, Integer testsPassed,
            Integer testsTotal)
    {
    }

    /**
     * The catalog in file order, each with its concepts (main one first), a summary when it has been written up and,
     * when {@code candidateId} is given, their most recent attempt that reached it and whether any attempt solved it.
     */
    /** Each catalog problem's main concept, by problem id (problems without one are left out). */
    @Transactional(readOnly = true)
    public Map<Long, Concept> mainConcepts(Collection<Long> problemIds)
    {
        Map<Long, Concept> found = new HashMap<>();
        problems.findAllById(problemIds).forEach(p ->
        {
            if (p.getMainConcept() != null)
            {
                found.put(p.getId(), p.getMainConcept());
            }
        });
        return found;
    }

    @Transactional(readOnly = true)
    public List<CatalogItem> catalogItems(Long candidateId)
    {
        Map<Long, ProblemAttempt> last = new HashMap<>();
        Set<Long> solved = new HashSet<>();
        if (candidateId != null)
        {
            for (ProblemAttempt a : attempts.findByCandidate(candidateId))
            {
                if (a.getStatus() != AttemptStatus.NOT_REACHED)
                {
                    last.putIfAbsent(a.getProblem().getId(), a);
                }
                if (a.solvedWell())
                {
                    solved.add(a.getProblem().getId());
                }
            }
        }
        Map<Long, String> written = new HashMap<>();
        definitions.findAll().forEach(d -> written.put(d.getProblemId(), summary(d.getDefinition())));
        Map<String, Integer> order = new HashMap<>();
        List<CatalogEntry> entries = readCatalog();
        for (int i = 0; i < entries.size(); i++)
        {
            order.put(entries.get(i).slug(), i);
        }
        return catalogInFile().stream().sorted(Comparator.comparingInt(p -> order.getOrDefault(p.getSlug(), 0)))
                .map(p ->
                {
                    List<String> concepts = new ArrayList<>();
                    if (p.getMainConcept() != null)
                    {
                        concepts.add(p.getMainConcept().label());
                    }
                    p.getConcepts().stream().sorted().filter(c -> c != p.getMainConcept())
                            .forEach(c -> concepts.add(c.label()));
                    ProblemAttempt a = last.get(p.getId());
                    return new CatalogItem(p.getId(), p.getSlug(), p.getTitle(), p.getDifficulty(), p.getKind(),
                            concepts, p.getCompanies().stream().sorted().toList(), written.containsKey(p.getId()),
                            written.get(p.getId()),
                            a == null ? null : new LastAttempt(a.getAttemptedAt(), a.getStatus(), a.getScore(),
                                    a.getTestsPassed(), a.getTestsTotal()),
                            solved.contains(p.getId()));
                }).toList();
    }

    /** A problem's write-up as the candidate may see it (no reference solution or hidden tests), if written. */
    @Transactional(readOnly = true)
    public Optional<CodingProblem> statement(Long problemId)
    {
        return definitions.findById(problemId).map(d -> d.getDefinition().forCandidate());
    }

    /**
     * As above, writing the problem up first when it has no write-up yet (one AI call, the same one its first pick
     * would make), so the catalog browser can show it before the candidate chooses it.
     */
    public CodingProblem writeStatement(Long problemId)
    {
        Problem p = problems.findById(problemId).orElseThrow(() -> new NotFoundException("Problem", problemId));
        return definitionsOf(List.of(p)).get(p.getId()).forCandidate();
    }

    /** Problems asked for by slug or title (case and punctuation ignored): the slugs found, and the names not. */
    public record Resolution(List<String> slugs, List<String> unknown)
    {
    }

    @Transactional(readOnly = true)
    public Resolution resolve(List<String> names)
    {
        List<Problem> catalog = catalogInFile();
        List<String> slugs = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (String name : names)
        {
            String key = titleKey(name);
            Optional<Problem> match = catalog.stream()
                    .filter(p -> p.getSlug().equalsIgnoreCase(name.strip()) || titleKey(p.getTitle()).equals(key))
                    .findFirst();
            match.ifPresentOrElse(p ->
            {
                if (!slugs.contains(p.getSlug()))
                {
                    slugs.add(p.getSlug());
                }
            }, () -> unknown.add(name.strip()));
        }
        return new Resolution(slugs, unknown);
    }

    /** One problem's outcome in one ended interview. */
    public record AttemptRecord(Long problemId, Long interviewId, Long questionId, Long candidateId,
            CodeLanguage language, AttemptStatus status, Integer score, Integer testsPassed, Integer testsTotal,
            int followUps, Integer responseSeconds, Instant attemptedAt)
    {
    }

    /** Stores an ended interview's attempts, once: nothing happens if the interview already has some. */
    public void recordAttempts(Long interviewId, List<AttemptRecord> records)
    {
        if (records.isEmpty() || attempts.existsByInterviewId(interviewId))
        {
            return;
        }
        for (AttemptRecord r : records)
        {
            problems.findById(r.problemId()).ifPresent(p -> attempts.save(new ProblemAttempt(p, r.interviewId(),
                    r.questionId(), r.candidateId(), r.language(), r.status(), r.score(),
                    r.testsPassed(), r.testsTotal(), r.followUps(), r.responseSeconds(), r.attemptedAt())));
        }
    }

    public void deleteAttempts(Collection<Long> interviewIds)
    {
        if (!interviewIds.isEmpty())
        {
            attempts.deleteByInterviewIds(interviewIds);
        }
    }

    /** The language this candidate last coded a catalog problem in, if any. */
    @Transactional(readOnly = true)
    public Optional<CodeLanguage> lastLanguage(Long candidateId)
    {
        return attempts.findByCandidate(candidateId).stream().map(ProblemAttempt::getLanguage)
                .filter(l -> l != null).findFirst();
    }

    /** The candidate's attempts, newest first (tests and reports). */
    @Transactional(readOnly = true)
    public List<ProblemAttempt> attemptsOf(Long candidateId)
    {
        return attempts.findByCandidate(candidateId);
    }

    /** Links attempts recorded before candidates existed to the candidate of these interviews. */
    public void assignCandidate(Long candidateId, Collection<Long> interviewIds)
    {
        if (!interviewIds.isEmpty())
        {
            attempts.assignCandidate(candidateId, interviewIds);
        }
    }

    /**
     * The catalog problem a title names (case, spaces and punctuation ignored), for linking problems of rounds
     * planned before the catalog.
     */
    @Transactional(readOnly = true)
    public Optional<Long> idForTitle(String title)
    {
        String key = titleKey(title);
        if (key.isEmpty())
        {
            return Optional.empty();
        }
        return problems.findAll().stream().filter(p -> titleKey(p.getTitle()).equals(key)).map(Problem::getId)
                .findFirst();
    }

    /**
     * Stores a problem written up for an older round as the catalog's definition when the catalog has none yet,
     * unverified (it is checked on first use), so its first pick costs no AI call.
     */
    public void offerDefinition(Long problemId, CodingProblem problem)
    {
        if (problem != null && problem.hasTests() && problem.referenceSolution() != null
                && !definitions.existsById(problemId))
        {
            definitions.save(new ProblemDefinition(problemId, problem, false));
        }
    }

    /** Drops a problem's write-up, so the next interview that picks it gets a fresh one. */
    public void resetDefinition(Long problemId)
    {
        if (!problems.existsById(problemId))
        {
            throw new NotFoundException("Problem", problemId);
        }
        definitions.deleteById(problemId);
        log.info("Problem {}: write-up reset", problemId);
    }

    /** The catalog tags that name this company: its name (letters and digits) equal to, or starting with, a tag. */
    static Set<String> companyTags(String companyName, List<Problem> catalog)
    {
        Set<String> all = new HashSet<>();
        catalog.forEach(p -> all.addAll(p.getCompanies()));
        return matchCompanyTags(companyName, all);
    }

    /**
     * Of {@code knownTags}, those that name this company (its name, letters and digits only, equal to or starting
     * with the tag), plus tags of known aliases (Facebook is meta). Shared with the system design catalog.
     */
    public static Set<String> matchCompanyTags(String companyName, Collection<String> knownTags)
    {
        String name = tagKey(companyName == null ? "" : companyName);
        if (name.isEmpty())
        {
            return Set.of();
        }
        Set<String> matched = new HashSet<>();
        for (String tag : knownTags)
        {
            if (name.equals(tag) || name.startsWith(tag) && tag.length() >= 3)
            {
                matched.add(tag);
            }
        }
        COMPANY_ALIASES.forEach((alias, tag) ->
        {
            if (name.startsWith(alias))
            {
                matched.add(tag);
            }
        });
        return matched;
    }

    /** "Goldman Sachs" and "goldman-sachs" alike: lower case letters and digits only. */
    static String tagKey(String s)
    {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String titleKey(String s)
    {
        return s == null ? "" : tagKey(s);
    }

    /** Problems per difficulty and concept, for the catalog test. */
    static Map<Concept, Map<Difficulty, Integer>> coverage(List<CatalogEntry> entries)
    {
        Map<Concept, Map<Difficulty, Integer>> result = new HashMap<>();
        for (CatalogEntry e : entries)
        {
            for (Concept c : e.concepts())
            {
                result.computeIfAbsent(c, k -> new HashMap<>()).merge(e.difficulty(), 1, Integer::sum);
            }
        }
        return result;
    }
}
