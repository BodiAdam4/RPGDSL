package hu.bodiadam.rpg.application.intent;

import static hu.bodiadam.rpg.application.intent.IntentClassificationRequest.NO_MATCH_TOKEN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.model.scene.SceneDefinition;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import java.io.BufferedWriter;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class CaseStudyIntentEvaluationTest {

    private static final String FIXTURE = "/examples/jack_and_the_beanstalk_hu.dsl";
    private static final String CASE_STUDY = "/case-study/2026-12-09/";
    private static final String DATASET_RESOURCE = CASE_STUDY + "adatlista.json";
    private static final String ARCHIVED_RECORDS_RESOURCE = CASE_STUDY + "main/records.jsonl";
    private static final String ARCHIVED_RECORDS_SHA256 =
            "65816dab730ecc40be5ceb6318ad7b41533f4026228aa0f6c5eba3e66367bf6f";
    private static final String APPROVED_DATASET_SHA256 =
            "1f08781f180686f542d29791986a312d35ba49eeff405a64479508be10ba1abd";
    private static final List<String> MAIN_CATEGORIES = List.of(
            "full_sentence", "paraphrase", "short", "typo", "ambiguous", "unsupported");
    private static final List<Profile> PROFILES = List.of(
            new Profile("jev-1.14.0", "jev", "jev-1.14.0", "JEV_API_KEY"),
            new Profile("gemini-3.6-flash", "gemini", "gemini-3.6-flash", "GEMINI_API_KEY"),
            new Profile("gemini-4-hydrogen", "gemini", "gemini-4-hydrogen", "GEMINI_API_KEY"));
    private static final Map<String, String> MAIN_GOLDS = Map.of(
            "Hajnal_a_kunyhóban", "speak_with_mother",
            "Piac", "trade_cow",
            "Éjjel_a_kunyhóban", "plant_beans",
            "Az_óriás_asztala", "hide_from_giant");
    private static final double THRESHOLD = 0.5;
    private static final long SHUFFLE_SEED = 20261209L;
    private static final int MAIN_REPEATS = 3;
    private static final int CALL_LIMIT = 500;
    private static final long MIN_START_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(2);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void datasetHasRequiredPairsAndFixtureBackedGoldLabels() throws Exception {
        var fixture = loadFixture();
        var dataset = loadDataset();

        validateDataset(dataset, fixture.definition());

        assertEquals(48, dataset.main().size());
        assertEquals(24, dataset.main().stream().map(InputRecord::pair).distinct().count());
        assertEquals(6, dataset.pilot().size());
        assertEquals(3, dataset.pilot().stream().map(InputRecord::pair).distinct().count());
    }

    @Test
    void aggregationDistinguishesRawPolicyAndTechnicalFailure() {
        var rows = List.of(
                fakeResult("a", "speak_with_mother", "speak_with_mother", 0.40,
                        "NEEDS_CLARIFICATION", null, null),
                fakeResult("b", "speak_with_mother", "inspect_cottage", 0.90,
                        "MATCHED", "inspect_cottage", null),
                fakeResult("c", NO_MATCH_TOKEN, NO_MATCH_TOKEN, 0.91,
                        "NO_MATCH", null, null),
                fakeResult("d", NO_MATCH_TOKEN, null, null,
                        "PROVIDER_FAILURE", null, MeasurementError.UNAVAILABLE));

        var summary = metrics(rows, 4);

        assertEquals(4, summary.scheduled());
        assertEquals(4, summary.completed());
        assertEquals(3, summary.valid());
        assertEquals(1, summary.errors());
        assertEquals(0, summary.notRun());
        assertEquals(2, summary.rawCorrect());
        assertEquals(1, summary.functionalCorrect());
        assertEquals(1, summary.correctClarification());
        assertEquals(1, summary.rejectedPositives());
        assertEquals(1, summary.wrongAccepted());
        assertEquals(3, summary.latencyN());
    }

    @Test
    void providerModelMetadataIsReadWithoutChangingClassification() {
        assertEquals("gemini-3.6-flash-001", providerModel("{\"modelVersion\":\"gemini-3.6-flash-001\"}"));
        assertEquals("jev-1.14.0", providerModel("{\"model\":\"jev-1.14.0\"}"));
        assertEquals(null, providerModel("{}"));
        assertEquals(null, providerModel("invalid JSON"));
    }

    @Test
    void verifyArchivedMainMeasurement() throws Exception {
        var manifest = MAPPER.readTree(new String(resourceBytes(CASE_STUDY + "manifest.json"), StandardCharsets.UTF_8));
        for (var entry : manifest.path("sha256").properties()) {
            String resource = entry.getKey().startsWith("examples/") ? "/" + entry.getKey() : CASE_STUDY + entry.getKey();
            assertEquals(entry.getValue().stringValue(), sha256(resourceBytes(resource)), entry.getKey());
        }
        var dataset = loadDataset();
        var fixture = loadFixture();
        validateDataset(dataset, fixture.definition());
        assertEquals(APPROVED_DATASET_SHA256, dataset.sha256());

        byte[] archivedBytes = resourceBytes(ARCHIVED_RECORDS_RESOURCE);
        assertEquals(ARCHIVED_RECORDS_SHA256, sha256(archivedBytes));
        var records = readResults(archivedBytes);
        assertEquals(432, records.size());
        assertEquals(432, records.stream().map(row -> row.profile() + "|" + row.id() + "|" + row.repeat())
                .distinct().count(), "Expected unique (profile, input, repetition) rows");
        var expected = new HashSet<String>();
        for (var input : dataset.main()) for (var profile : PROFILES) for (int repeat = 1; repeat <= MAIN_REPEATS; repeat++) {
            expected.add(profile.id() + "|" + input.id() + "|" + repeat);
        }
        assertEquals(expected, records.stream().map(row -> row.profile() + "|" + row.id() + "|" + row.repeat())
                .collect(Collectors.toSet()));
        var inputs = dataset.main().stream().collect(Collectors.toMap(InputRecord::id, input -> input));
        for (var row : records) {
            var input = inputs.get(row.id());
            assertEquals(input.message(), row.message(), row.id());
            assertEquals(input.gold(), row.gold(), row.id());
            assertEquals(input.scene(), row.scene(), row.id());
            assertEquals(input.language(), row.language(), row.id());
            assertEquals(input.category(), row.category(), row.id());
        }

        assertArchivedMetrics(records);
        Path output = archiveOutputDirectory();
        writeSummaries(output, "main", records, dataset, fixture.sha256(), "archived");
        System.out.println(Files.readString(output.resolve("EREDMENYEK.md"), StandardCharsets.UTF_8));
        System.out.println("Archivált mérés összesítője: " + output.toAbsolutePath());
    }

    @Test
    void pilotMeasurement() throws Exception {
        Assumptions.assumeTrue(livePhase("pilot"));
        runMeasurement("pilot", 1);
    }

    @Test
    void mainMeasurement() throws Exception {
        Assumptions.assumeTrue(livePhase("main"));
        runMeasurement("main", MAIN_REPEATS);
    }

    @Test
    void summarizeRecordedData() throws Exception {
        Assumptions.assumeTrue("summarize".equals(System.getProperty("case.study.phase")));
        String configuredInput = System.getProperty("case.study.output.dir", "");
        if (configuredInput.isBlank()) {
            throw new IllegalStateException("case.study.output.dir must identify the existing records directory");
        }
        var input = Path.of(configuredInput).toAbsolutePath().normalize();
        var dataset = loadDataset();
        var fixture = loadFixture();
        validateDataset(dataset, fixture.definition());
        var records = readResults(input.resolve("records.jsonl"));
        String sourcePhase = sourcePhase(records, input);
        var output = archiveOutputDirectory();
        writeSummaries(output, sourcePhase, records, dataset, fixture.sha256(), "recalculated");
        System.out.println(Files.readString(output.resolve("EREDMENYEK.md"), StandardCharsets.UTF_8));
        System.out.println("Újraszámolt összesítő: " + output.toAbsolutePath());
    }

    private static void runMeasurement(String phase, int repeats) throws Exception {
        var dataset = loadDataset();
        var fixture = loadFixture();
        validateDataset(dataset, fixture.definition());
        requireApprovedHash(dataset.sha256());
        requireLiveApiKeys();

        List<InputRecord> inputs = "main".equals(phase) ? dataset.main() : dataset.pilot();
        var output = newLiveOutputDirectory(phase);
        var recordsPath = output.resolve("records.jsonl");
        var budgetPath = Path.of(System.getProperty(
                "case.study.budget.file", output.resolve("call-budget.json").toString()));
        var budget = new CallBudget(budgetPath, integerProperty("case.study.initial.reserve", 0));
        var pacer = new RequestPacer();
        var scenes = fixture.definition().world().scenes().stream()
                .collect(Collectors.toMap(SceneDefinition::name, scene -> scene));
        var runners = profileRunners();
        var errorsInARow = new HashMap<String, Integer>();
        var paused = new HashSet<String>();
        var results = new ArrayList<ResultRecord>();
        var random = new Random(SHUFFLE_SEED);

        try (var writer = Files.newBufferedWriter(
                recordsPath, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            for (int repeat = 1; repeat <= repeats; repeat++) {
                var shuffled = new ArrayList<>(inputs);
                Collections.shuffle(shuffled, random);
                var orderedProfiles = rotatedProfiles(repeat);

                for (var input : shuffled) {
                    var request = requestFor(input, scenes);
                    for (var profile : orderedProfiles) {
                        ResultRecord result;
                        if (paused.contains(profile.id())) {
                            result = ResultRecord.notRun(phase, input, profile, repeat);
                        } else {
                            budget.reserveBeforeCall();
                            pacer.awaitNextStart();
                            result = runners.get(profile.id()).evaluate(phase, input, request, repeat);
                            int consecutive = result.technicalError()
                                    ? errorsInARow.getOrDefault(profile.id(), 0) + 1
                                    : 0;
                            errorsInARow.put(profile.id(), consecutive);
                            if (consecutive >= 3) paused.add(profile.id());
                        }
                        appendAndFlush(writer, result);
                        results.add(result);
                        System.out.printf(Locale.ROOT, "Mérés előrehaladása: %d/%d%n", results.size(),
                                inputs.size() * repeats * PROFILES.size());
                    }
                }
            }
        }

        writeSummaries(output, phase, results, dataset, fixture.sha256(), "live");
        System.out.println(Files.readString(output.resolve("EREDMENYEK.md"), StandardCharsets.UTF_8));
        System.out.println("Élő mérés kimenete: " + output.toAbsolutePath());
    }

    private static void requireLiveApiKeys() {
        var missing = PROFILES.stream().map(Profile::environmentKey).distinct()
                .filter(key -> Optional.ofNullable(System.getenv(key)).orElse("").isBlank()).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Az élő méréshez hiányzó környezeti változó(k): "
                    + String.join(", ", missing) + ". Az értékeket ne add meg JVM-paraméterben vagy naplóban.");
        }
    }

    private static Map<String, ProfileRunner> profileRunners() {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var result = new LinkedHashMap<String, ProfileRunner>();
        for (var profile : PROFILES) {
            String apiKey = Optional.ofNullable(System.getenv(profile.environmentKey())).orElse("");
            var observedClient = new ModelReportingClient(client);
            IntentClassifier actual = "jev".equals(profile.provider())
                    ? new JevIntentClassifier(observedClient, MAPPER, apiKey, profile.requestedModel())
                    : new GeminiIntentClassifier(observedClient, MAPPER, apiKey, profile.requestedModel());
            var capture = new CapturingClassifier(actual);
            result.put(profile.id(), new ProfileRunner(profile, capture, observedClient,
                    new IntentSelectionService(capture, THRESHOLD)));
        }
        return result;
    }

    private static IntentClassificationRequest requestFor(
            InputRecord input, Map<String, SceneDefinition> scenes) {
        var scene = Objects.requireNonNull(scenes.get(input.scene()), "Unknown scene: " + input.scene());
        var options = scene.intents().stream()
                .map(intent -> new IntentOption(intent.name(), intent.description()))
                .toList();
        var presentActors = scene.presentActors().stream().map(actor -> actor.name()).toList();
        return new IntentClassificationRequest(input.message(), options, presentActors);
    }

    private static List<Profile> rotatedProfiles(int repeat) {
        int offset = (repeat - 1) % PROFILES.size();
        var result = new ArrayList<Profile>(PROFILES.size());
        result.addAll(PROFILES.subList(offset, PROFILES.size()));
        result.addAll(PROFILES.subList(0, offset));
        return result;
    }

    private static boolean livePhase(String expected) {
        return "true".equals(System.getenv("RUN_CASE_STUDY_MEASUREMENT"))
                && expected.equals(System.getProperty("case.study.phase"));
    }

    private static void requireApprovedHash(String actual) {
        String approved = System.getProperty("case.study.approved.sha256", "");
        if (approved.isBlank() || !MessageDigest.isEqual(
                approved.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII),
                actual.getBytes(StandardCharsets.US_ASCII))) {
            throw new IllegalStateException(
                    "Dataset SHA-256 is missing or does not match the student-reviewed dataset");
        }
    }

    private static Path requiredOutputDirectory() throws IOException {
        String configured = System.getProperty("case.study.output.dir", "");
        if (configured.isBlank()) throw new IllegalStateException("case.study.output.dir is required");
        Path output = Path.of(configured).toAbsolutePath().normalize();
        if (Files.exists(output)) {
            try (var entries = Files.list(output)) {
                if (entries.findAny().isPresent()) {
                    throw new IllegalStateException("Refusing to overwrite non-empty live output directory: " + output);
                }
            }
        }
        Files.createDirectories(output);
        return output;
    }

    private static Path newLiveOutputDirectory(String phase) throws IOException {
        String configured = System.getProperty("case.study.output.dir", "");
        if (!configured.isBlank()) return requiredOutputDirectory();
        Path root = Path.of("target", "case-study-runs").toAbsolutePath().normalize();
        Files.createDirectories(root);
        return Files.createTempDirectory(root, phase + "-");
    }

    private static Path archiveOutputDirectory() throws IOException {
        Path root = Path.of("target", "case-study-archive").toAbsolutePath().normalize();
        Files.createDirectories(root);
        return Files.createTempDirectory(root, "verified-");
    }

    private static void appendAndFlush(BufferedWriter writer, ResultRecord result) throws IOException {
        writer.write(MAPPER.writeValueAsString(result.toMap()));
        writer.newLine();
        writer.flush();
    }

    private static void writeSummaries(
            Path output, String phase, List<ResultRecord> results, Dataset dataset,
            String fixtureSha, String origin) throws IOException {
        int repeats = "main".equals(phase) ? MAIN_REPEATS : 1;
        List<InputRecord> scheduledInputs = "main".equals(phase)
                ? dataset.main()
                : "pilot".equals(phase) ? dataset.pilot() : List.of();
        var groups = new ArrayList<GroupSummary>();

        for (var profile : PROFILES) {
            for (String language : scheduledInputs.stream().map(InputRecord::language)
                    .distinct().sorted().toList()) {
                for (String category : scheduledInputs.stream().map(InputRecord::category)
                        .distinct().sorted().toList()) {
                    int scheduled = (int) scheduledInputs.stream()
                            .filter(input -> input.language().equals(language)
                                    && input.category().equals(category))
                            .count() * repeats;
                    var matching = results.stream()
                            .filter(row -> row.profile().equals(profile.id())
                                    && row.language().equals(language)
                                    && row.category().equals(category))
                            .toList();
                    groups.add(new GroupSummary(profile.id(), language, category,
                            metrics(matching, scheduled)));
                }
            }
        }

        var metadata = new LinkedHashMap<String, Object>();
        metadata.put("phase", phase);
        metadata.put("origin", origin);
        if ("archived".equals(origin)) metadata.put("original_measurement_date", "2026-12-09");
        metadata.put("generated_at", Instant.now().toString());
        metadata.put("review_status", "PENDING STUDENT REVIEW unless separately approved by matching SHA-256");
        metadata.put("dataset_sha256", dataset.sha256());
        metadata.put("fixture_sha256", fixtureSha);
        metadata.put("threshold", THRESHOLD);
        metadata.put("shuffle_seed", SHUFFLE_SEED);
        metadata.put("requested_profiles", PROFILES.stream().map(Profile::toMap).toList());
        metadata.put("returned_models", results.stream().map(ResultRecord::returnedModel)
                .filter(Objects::nonNull).distinct().sorted().toList());
        metadata.put("adapter_differences", List.of(
                "A test-only HTTP observer reads modelVersion/model from the same real response after the timed classification; missing metadata stays null.",
                "Jev returns a probability map and receives present actor names; Gemini returns no score map and its current adapter sends only the message and allowed intent names/descriptions.",
                "Both adapters are evaluated through the same IntentSelectionService at threshold 0.5."));
        metadata.put("records_present", results.size());
        metadata.put("scheduled_expected", scheduledInputs.size() * repeats * PROFILES.size());

        var summary = new LinkedHashMap<String, Object>();
        summary.put("metadata", metadata);
        summary.put("groups", groups.stream().map(GroupSummary::toMap).toList());
        Files.writeString(output.resolve("summary.json"), MAPPER.writeValueAsString(summary),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        writeCsv(output.resolve("summary.csv"), groups);
        writeHungarianReport(output.resolve("EREDMENYEK.md"), phase, results, scheduledInputs,
                repeats, dataset.sha256(), fixtureSha, origin);
    }

    private static void writeCsv(Path path, List<GroupSummary> groups) throws IOException {
        var lines = new ArrayList<String>();
        lines.add("profile,language,category,scheduled,completed,valid,errors,not_run,raw_correct,raw_valid,functional_correct,functional_attempted,correct_clarification,rejected_positives,wrong_accepted,latency_n,latency_mean_ms,latency_median_ms,latency_p90_ms,repetition_instability_inputs");
        for (var group : groups) {
            var m = group.metrics();
            lines.add(String.join(",",
                    group.profile(), group.language(), group.category(),
                    Integer.toString(m.scheduled()), Integer.toString(m.completed()),
                    Integer.toString(m.valid()), Integer.toString(m.errors()),
                    Integer.toString(m.notRun()), Integer.toString(m.rawCorrect()),
                    Integer.toString(m.valid()), Integer.toString(m.functionalCorrect()),
                    Integer.toString(m.completed()), Integer.toString(m.correctClarification()),
                    Integer.toString(m.rejectedPositives()), Integer.toString(m.wrongAccepted()),
                    Integer.toString(m.latencyN()), decimal(m.latencyMeanMs()), decimal(m.latencyMedianMs()),
                    decimal(m.latencyP90Ms()), Integer.toString(m.repetitionInstabilityInputs())));
        }
        Files.write(path, lines, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    private static void writeHungarianReport(
            Path path, String phase, List<ResultRecord> results, List<InputRecord> inputs,
            int repeats, String datasetSha, String fixtureSha, String origin) throws IOException {
        var text = new StringBuilder();
        String title = switch (origin) {
            case "archived" -> "Az eredeti, 2026. december 9-i mérés ellenőrzése";
            case "live" -> "Új élő intentmérés eredményei";
            default -> "Mentett intentmérés újraszámolása";
        };
        text.append("# ").append(title).append("\n\n")
                .append("> MI-segítséggel előállított mérési összesítés. Ez a fájl nem tartalmaz hallgatói következtetést, és nem hagyja jóvá az adatlista címkéit.\n\n")
                .append("- Fázis: `").append(phase).append("`\n")
                .append("- Adatlista SHA-256: `").append(datasetSha).append("`\n")
                .append("- DSL-fixture SHA-256: `").append(fixtureSha).append("`\n")
                .append("- Kért profilok: `jev-1.14.0`, `gemini-3.6-flash`, `gemini-4-hydrogen`\n")
                .append("- Küszöb: `0.5`; soros végrehajtás; kérések kezdete között legalább 2 s.\n\n");

        if (results.isEmpty()) {
            text.append("**Nincs mérési rekord; számszerű eredmény nem áll rendelkezésre.**\n");
        } else {
            text.append("## Főeredmények\n\n")
                    .append("| Profil | Helyes döntés/kísérlet | Érvényes | Technikai hiba | Kimaradt | Számtani átlag (ms) | Számtani átlag (s) |\n")
                    .append("|---|---:|---:|---:|---:|---:|---:|\n");
            for (var profile : PROFILES) {
                var matching = results.stream().filter(row -> row.profile().equals(profile.id())).toList();
                var m = metrics(matching, inputs.size() * repeats);
                text.append("| ").append(profile.id()).append(" | ")
                        .append(m.functionalCorrect()).append("/").append(m.completed()).append(" | ")
                        .append(m.valid()).append(" | ").append(m.errors()).append(" | ").append(m.notRun()).append(" | ")
                        .append(display(m.latencyMeanMs())).append(" | ")
                        .append(displaySeconds(m.latencyMeanMs())).append(" |\n");
            }
            appendBreakdown(text, "Kategóriánként", results, inputs, repeats,
                    InputRecord::category, ResultRecord::category);
            appendBreakdown(text, "Nyelvenként", results, inputs, repeats,
                    InputRecord::language, ResultRecord::language);
        }

        text.append("\n## Adapterkülönbségek\n\n")
                .append("A kért modell mellett a mérés megfigyelője ugyanabból a tényleges HTTP-válaszból olvassa ki a `modelVersion` vagy `model` mezőt; hiányában a `returned_model` null. A mező kiolvasása az időmérés után történik, új szolgáltatói hívás nélkül. A Jev valószínűségi térképet ad és megkapja a jelen lévő szereplők nevét; a Gemini-adapter nem ad score-térképet, és jelenleg csak az üzenetet, valamint az intentneveket és -leírásokat küldi. Mindhárom profil ugyanazon `IntentSelectionService` 0,5-ös küszöbén halad át.\n\n")
                .append("A negatív, alacsony konfidenciájú tisztázás csak szolgáltatói vagy sémahiba nélkül számít funkcionálisan helyesnek. Technikai hiba soha nem számít helyes tisztázásnak. A pilot téves klasszifikációja mérési eredmény; csak technikai vagy sémahiba érinti a készenléti kaput.\n");
        Files.writeString(path, text.toString(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    private static void appendBreakdown(
            StringBuilder text, String title, List<ResultRecord> results, List<InputRecord> inputs,
            int repeats, java.util.function.Function<InputRecord, String> inputField,
            java.util.function.Function<ResultRecord, String> resultField) {
        text.append("\n## ").append(title).append("\n\n")
                .append("| Profil | Csoport | Funkcionális helyes/kísérlet | Számtani átlag (ms) | Számtani átlag (s) |\n")
                .append("|---|---|---:|---:|---:|\n");
        for (var profile : PROFILES) for (String value : inputs.stream().map(inputField).distinct().sorted().toList()) {
            var matching = results.stream().filter(row -> row.profile().equals(profile.id())
                    && value.equals(resultField.apply(row))).toList();
            int scheduled = (int) inputs.stream().filter(input -> value.equals(inputField.apply(input))).count() * repeats;
            var m = metrics(matching, scheduled);
            text.append("| ").append(profile.id()).append(" | ").append(value).append(" | ")
                    .append(m.functionalCorrect()).append("/").append(m.completed()).append(" | ")
                    .append(display(m.latencyMeanMs())).append(" | ").append(displaySeconds(m.latencyMeanMs()))
                    .append(" |\n");
        }
    }

    private static Metrics metrics(List<ResultRecord> rows, int scheduled) {
        int completed = (int) rows.stream().filter(ResultRecord::attempted).count();
        int errors = (int) rows.stream().filter(row -> row.attempted() && row.technicalError()).count();
        int valid = completed - errors;
        int rawCorrect = (int) rows.stream().filter(ResultRecord::rawCorrect).count();
        int functionalCorrect = (int) rows.stream().filter(ResultRecord::functionalCorrect).count();
        int correctClarification = (int) rows.stream().filter(ResultRecord::correctClarification).count();
        int rejectedPositives = (int) rows.stream().filter(ResultRecord::rejectedPositive).count();
        int wrongAccepted = (int) rows.stream().filter(ResultRecord::wrongAccepted).count();
        var latencies = rows.stream().filter(ResultRecord::valid)
                .map(ResultRecord::latencyMs).filter(Objects::nonNull).sorted().toList();
        Double mean = latencies.isEmpty() ? null
                : latencies.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        Double median = median(latencies);
        Double p90 = nearestRank(latencies, 0.90);

        int instability = 0;
        var byInput = rows.stream().filter(ResultRecord::valid)
                .collect(Collectors.groupingBy(ResultRecord::id));
        for (var repetitions : byInput.values()) {
            long outcomes = repetitions.stream()
                    .map(row -> Objects.toString(row.rawLabel(), "<null>") + "|"
                            + row.selectionStatus() + "|" + Objects.toString(row.acceptedIntent(), "<null>"))
                    .distinct().count();
            if (outcomes > 1) instability++;
        }

        return new Metrics(scheduled, completed, valid, errors,
                Math.max(0, scheduled - completed), rawCorrect, functionalCorrect,
                correctClarification, rejectedPositives, wrongAccepted,
                latencies.size(), mean, median, p90, instability);
    }

    private static Double median(List<Double> values) {
        if (values.isEmpty()) return null;
        int middle = values.size() / 2;
        return values.size() % 2 == 1
                ? values.get(middle)
                : (values.get(middle - 1) + values.get(middle)) / 2.0;
    }

    private static String displaySeconds(Double milliseconds) {
        return milliseconds == null ? "n/a (n=0)" : String.format(Locale.ROOT, "%.2f", milliseconds / 1_000.0);
    }

    private static Double nearestRank(List<Double> values, double percentile) {
        if (values.isEmpty()) return null;
        int rank = Math.max(1, (int) Math.ceil(percentile * values.size()));
        return values.get(rank - 1);
    }

    private static String decimal(Double value) {
        return value == null ? "" : String.format(Locale.ROOT, "%.3f", value);
    }

    private static String display(Double value) {
        return value == null ? "n/a (n=0)" : decimal(value);
    }

    private static Dataset loadDataset() throws Exception {
        String configured = System.getProperty("case.study.dataset", "");
        byte[] bytes = configured.isBlank() ? resourceBytes(DATASET_RESOURCE)
                : Files.readAllBytes(Path.of(configured).toAbsolutePath().normalize());
        JsonNode root = MAPPER.readTree(new String(bytes, StandardCharsets.UTF_8));
        return new Dataset(text(root, "status"), records(root.path("main")),
                records(root.path("pilot")), sha256(bytes));
    }

    private static List<InputRecord> records(JsonNode array) {
        if (!array.isArray()) throw new IllegalArgumentException("Dataset section must be an array");
        var result = new ArrayList<InputRecord>();
        for (var node : array) {
            result.add(new InputRecord(
                    text(node, "id"), text(node, "pair"), text(node, "category"),
                    text(node, "language"), text(node, "scene"), text(node, "message"),
                    text(node, "gold")));
        }
        return List.copyOf(result);
    }

    private static List<ResultRecord> readResults(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IllegalStateException("Missing records.jsonl: " + path);
        return readResults(Files.readAllBytes(path));
    }

    private static List<ResultRecord> readResults(byte[] bytes) throws IOException {
        var result = new ArrayList<ResultRecord>();
        for (String line : new String(bytes, StandardCharsets.UTF_8).lines().toList()) {
            if (!line.isBlank()) result.add(ResultRecord.fromJson(MAPPER.readTree(line)));
        }
        return result;
    }

    private static byte[] resourceBytes(String resource) throws IOException {
        try (var input = CaseStudyIntentEvaluationTest.class.getResourceAsStream(resource)) {
            if (input == null) throw new IllegalStateException("Hiányzó csomagolt erőforrás: " + resource);
            return input.readAllBytes();
        }
    }

    private static void assertArchivedMetrics(List<ResultRecord> records) {
        Map<String, Metrics> byProfile = new TreeMap<>();
        for (var profile : PROFILES) {
            var rows = records.stream().filter(row -> row.profile().equals(profile.id())).toList();
            byProfile.put(profile.id(), metrics(rows, 144));
        }
        assertEquals(127, byProfile.get("jev-1.14.0").functionalCorrect());
        assertEquals(144, byProfile.get("gemini-3.6-flash").functionalCorrect());
        assertEquals(144, byProfile.get("gemini-4-hydrogen").functionalCorrect());
        assertEquals(173.206653, byProfile.get("jev-1.14.0").latencyMeanMs(), 0.000001);
        assertEquals(1620.970228, byProfile.get("gemini-3.6-flash").latencyMeanMs(), 0.000001);
        assertEquals(1722.035957, byProfile.get("gemini-4-hydrogen").latencyMeanMs(), 0.000001);
        var jev = records.stream().filter(row -> row.profile().equals("jev-1.14.0")).toList();
        assertEquals(64, metrics(jev.stream().filter(row -> row.language().equals("en")).toList(), 72).functionalCorrect());
        assertEquals(63, metrics(jev.stream().filter(row -> row.language().equals("hu")).toList(), 72).functionalCorrect());
        assertEquals(24, metrics(jev.stream().filter(row -> row.category().equals("full_sentence")).toList(), 24).functionalCorrect());
        assertEquals(24, metrics(jev.stream().filter(row -> row.category().equals("paraphrase")).toList(), 24).functionalCorrect());
        assertEquals(7, metrics(jev.stream().filter(row -> row.category().equals("short")).toList(), 24).functionalCorrect());
        assertEquals(24, metrics(jev.stream().filter(row -> row.category().equals("typo")).toList(), 24).functionalCorrect());
        assertEquals(24, metrics(jev.stream().filter(row -> row.category().equals("ambiguous")).toList(), 24).functionalCorrect());
        assertEquals(24, metrics(jev.stream().filter(row -> row.category().equals("unsupported")).toList(), 24).functionalCorrect());
    }

    private static String sourcePhase(List<ResultRecord> records, Path output) throws IOException {
        var phases = records.stream().map(ResultRecord::phase).filter(Objects::nonNull).distinct().toList();
        if (phases.size() == 1) return phases.getFirst();
        Path prior = output.resolve("summary.json");
        if (records.isEmpty() && Files.isRegularFile(prior)) {
            String phase = MAPPER.readTree(Files.readString(prior, StandardCharsets.UTF_8))
                    .path("metadata").path("phase").stringValue("");
            if (!phase.isBlank()) return phase;
        }
        return "unknown";
    }

    private static String text(JsonNode node, String field) {
        var value = node.path(field);
        if (!value.isString() || value.stringValue().isBlank()) {
            throw new IllegalArgumentException("Missing dataset field: " + field);
        }
        return value.stringValue();
    }

    private static void validateDataset(Dataset dataset, GameDefinition definition) {
        assertEquals("PENDING_STUDENT_REVIEW", dataset.status());
        assertEquals(48, dataset.main().size());
        assertEquals(6, dataset.pilot().size());
        var all = new ArrayList<InputRecord>();
        all.addAll(dataset.main());
        all.addAll(dataset.pilot());
        assertEquals(all.size(), all.stream().map(InputRecord::id).distinct().count(), "Duplicate record id");
        assertEquals(all.size(), all.stream()
                .map(row -> row.scene() + "\u0000" + row.language() + "\u0000" + row.message())
                .distinct().count(), "Duplicate scene/language/message record");

        validatePairs(dataset.main(), 24);
        validatePairs(dataset.pilot(), 3);
        assertTrue(Collections.disjoint(
                dataset.main().stream().map(InputRecord::pair).collect(Collectors.toSet()),
                dataset.pilot().stream().map(InputRecord::pair).collect(Collectors.toSet())));

        assertEquals(new LinkedHashSet<>(MAIN_CATEGORIES), dataset.main().stream()
                .map(InputRecord::category).collect(Collectors.toCollection(LinkedHashSet::new)));
        for (String category : MAIN_CATEGORIES) {
            var rows = dataset.main().stream().filter(row -> row.category().equals(category)).toList();
            assertEquals(8, rows.size(), "Expected four bilingual pairs in " + category);
            assertEquals(MAIN_GOLDS.keySet(), rows.stream().map(InputRecord::scene).collect(Collectors.toSet()));
        }
        for (var row : dataset.main()) {
            if (Set.of("ambiguous", "unsupported").contains(row.category())) {
                assertEquals(NO_MATCH_TOKEN, row.gold());
            } else {
                assertEquals(MAIN_GOLDS.get(row.scene()), row.gold());
            }
        }
        assertEquals(Set.of("clear_action", "ambiguous", "unsupported"), dataset.pilot().stream()
                .map(InputRecord::category).collect(Collectors.toSet()));

        var scenes = definition.world().scenes().stream()
                .collect(Collectors.toMap(SceneDefinition::name, scene -> scene));
        for (var row : all) {
            var scene = scenes.get(row.scene());
            assertNotNull(scene, "Unknown dataset scene: " + row.scene());
            if (!NO_MATCH_TOKEN.equals(row.gold())) {
                assertTrue(scene.intents().stream().anyMatch(intent -> intent.name().equals(row.gold())),
                        () -> "Gold intent is unavailable: " + row.id() + " -> " + row.gold());
            }
        }
    }

    private static void validatePairs(List<InputRecord> records, int expectedPairs) {
        var pairs = records.stream().collect(Collectors.groupingBy(InputRecord::pair));
        assertEquals(expectedPairs, pairs.size());
        for (var entry : pairs.entrySet()) {
            var pair = entry.getValue();
            assertEquals(2, pair.size(), "Pair size: " + entry.getKey());
            assertEquals(Set.of("hu", "en"), pair.stream().map(InputRecord::language).collect(Collectors.toSet()));
            assertEquals(1, pair.stream().map(InputRecord::category).distinct().count());
            assertEquals(1, pair.stream().map(InputRecord::scene).distinct().count());
            assertEquals(1, pair.stream().map(InputRecord::gold).distinct().count());
        }
    }

    private static Fixture loadFixture() throws Exception {
        byte[] bytes;
        try (var input = CaseStudyIntentEvaluationTest.class.getResourceAsStream(FIXTURE)) {
            assertNotNull(input, "Missing resource: " + FIXTURE);
            bytes = input.readAllBytes();
        }
        String source = new String(bytes, StandardCharsets.UTF_8);
        return new Fixture(new DslParserFacade().parse(source), sha256(bytes));
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static int integerProperty(String name, int defaultValue) {
        String value = System.getProperty(name, "");
        if (value.isBlank()) return defaultValue;
        int parsed = Integer.parseInt(value);
        if (parsed < 0 || parsed > CALL_LIMIT) throw new IllegalArgumentException(name + " is outside 0..500");
        return parsed;
    }

    private static ResultRecord fakeResult(
            String id, String gold, String rawLabel, Double confidence,
            String status, String accepted, MeasurementError error) {
        return new ResultRecord("offline", id, id, "hu", "test", "scene", "message", gold,
                "fake", "fake", null, 1, true, rawLabel, confidence, Map.of(), error,
                status, accepted, error == null ? 1.0 : 2.0);
    }

    private enum MeasurementError {
        UNKNOWN_LABEL,
        INVALID_RESPONSE,
        UNAVAILABLE,
        INTERRUPTED,
        MISSING_CONFIGURATION,
        HARNESS_RUNTIME,
        PROFILE_PAUSED
    }

    private record Profile(
            String id, String provider, String requestedModel, String environmentKey) {
        Map<String, Object> toMap() {
            return Map.of("profile", id, "provider", provider, "requested_model", requestedModel);
        }
    }

    private record InputRecord(
            String id, String pair, String category, String language,
            String scene, String message, String gold) {
    }

    private record Dataset(
            String status, List<InputRecord> main, List<InputRecord> pilot, String sha256) {
    }

    private record Fixture(GameDefinition definition, String sha256) {
    }

    private record Capture(
            IntentClassification classification, MeasurementError error, Double latencyMs,
            int calls) {
    }

    private static final class CapturingClassifier implements IntentClassifier {
        private final IntentClassifier delegate;
        private IntentClassification classification;
        private MeasurementError error;
        private Double latencyMs;
        private int calls;

        private CapturingClassifier(IntentClassifier delegate) {
            this.delegate = delegate;
        }

        void reset() {
            classification = null;
            error = null;
            latencyMs = null;
            calls = 0;
        }

        Capture capture() {
            return new Capture(classification, error, latencyMs, calls);
        }

        @Override
        public IntentClassification classify(IntentClassificationRequest request)
                throws IntentClassifierException {
            calls++;
            long started = System.nanoTime();
            try {
                classification = delegate.classify(request);
                return classification;
            } catch (IntentClassifierException exception) {
                error = MeasurementError.valueOf(exception.failure().name());
                throw exception;
            } catch (RuntimeException exception) {
                error = MeasurementError.HARNESS_RUNTIME;
                throw new IntentClassifierException(
                        IntentClassifierFailure.INVALID_RESPONSE, "Classifier runtime failure");
            } finally {
                latencyMs = (System.nanoTime() - started) / 1_000_000.0;
            }
        }
    }

    private record ProfileRunner(
            Profile profile, CapturingClassifier classifier, ModelReportingClient observedClient,
            IntentSelectionService selectionService) {
        ResultRecord evaluate(
                String phase, InputRecord input, IntentClassificationRequest request, int repeat) {
            classifier.reset();
            observedClient.responseBody = null;
            IntentSelectionResult selection;
            MeasurementError harnessError = null;
            try {
                selection = selectionService.select(request);
            } catch (RuntimeException exception) {
                selection = null;
                harnessError = MeasurementError.HARNESS_RUNTIME;
            }
            var capture = classifier.capture();
            if (capture.calls() != 1) {
                throw new IllegalStateException("Expected exactly one classifier call, got " + capture.calls());
            }
            var raw = capture.classification();
            MeasurementError error = harnessError != null ? harnessError : capture.error();
            if (error == null && selection != null && selection.providerFailure().isPresent()) {
                error = MeasurementError.valueOf(selection.providerFailure().orElseThrow().name());
            }
            return new ResultRecord(
                    phase, input.id(), input.pair(), input.language(), input.category(), input.scene(),
                    input.message(), input.gold(), profile.id(), profile.requestedModel(),
                    providerModel(observedClient.responseBody), repeat,
                    true, raw == null ? null : raw.intentName(),
                    raw == null ? null : raw.confidence(), raw == null ? Map.of() : raw.scores(),
                    error, selection == null ? "HARNESS_FAILURE" : selection.status().name(),
                    selection == null ? null : selection.selectedIntent().map(IntentOption::name).orElse(null),
                    capture.latencyMs());
        }
    }

    private static String providerModel(String body) {
        if (body == null) return null;
        try {
            var json = MAPPER.readTree(body);
            var field = json.has("modelVersion") ? json.path("modelVersion") : json.path("model");
            if (!field.isString()) return null;
            String value = field.stringValue();
            return value.length() <= 160 && value.matches("(?:models/)?(?:gemini-|jev-)[A-Za-z0-9._:/-]+")
                    ? value : null;
        } catch (RuntimeException exception) {
            return null;
        }
    }

    // Test-only observer: forwards the real request unchanged; never records headers or keys.
    private static final class ModelReportingClient extends HttpClient {
        private final HttpClient delegate;
        private String responseBody;

        ModelReportingClient(HttpClient delegate) { this.delegate = delegate; }

        @Override public <T> java.net.http.HttpResponse<T> send(
                java.net.http.HttpRequest request, java.net.http.HttpResponse.BodyHandler<T> handler)
                throws IOException, InterruptedException {
            var response = delegate.send(request, handler);
            if (response.body() instanceof String text) responseBody = text;
            return response;
        }
        @Override public <T> java.util.concurrent.CompletableFuture<java.net.http.HttpResponse<T>> sendAsync(
                java.net.http.HttpRequest request, java.net.http.HttpResponse.BodyHandler<T> handler) {
            return delegate.sendAsync(request, handler);
        }
        @Override public <T> java.util.concurrent.CompletableFuture<java.net.http.HttpResponse<T>> sendAsync(
                java.net.http.HttpRequest request, java.net.http.HttpResponse.BodyHandler<T> handler,
                java.net.http.HttpResponse.PushPromiseHandler<T> push) {
            return delegate.sendAsync(request, handler, push);
        }
        @Override public Optional<java.net.CookieHandler> cookieHandler() { return delegate.cookieHandler(); }
        @Override public Optional<Duration> connectTimeout() { return delegate.connectTimeout(); }
        @Override public Redirect followRedirects() { return delegate.followRedirects(); }
        @Override public Optional<java.net.ProxySelector> proxy() { return delegate.proxy(); }
        @Override public javax.net.ssl.SSLContext sslContext() { return delegate.sslContext(); }
        @Override public javax.net.ssl.SSLParameters sslParameters() { return delegate.sslParameters(); }
        @Override public Optional<java.net.Authenticator> authenticator() { return delegate.authenticator(); }
        @Override public Version version() { return delegate.version(); }
        @Override public Optional<java.util.concurrent.Executor> executor() { return delegate.executor(); }
    }

    private record ResultRecord(
            String phase, String id, String pair, String language, String category, String scene,
            String message, String gold, String profile, String requestedModel, String returnedModel,
            int repeat, boolean attempted, String rawLabel, Double rawConfidence,
            Map<String, Double> rawScores, MeasurementError rawError, String selectionStatus,
            String acceptedIntent, Double latencyMs) {

        static ResultRecord notRun(String phase, InputRecord input, Profile profile, int repeat) {
            return new ResultRecord(phase, input.id(), input.pair(), input.language(), input.category(),
                    input.scene(), input.message(), input.gold(), profile.id(), profile.requestedModel(),
                    null, repeat, false, null, null, Map.of(), MeasurementError.PROFILE_PAUSED,
                    "NOT_RUN", null, null);
        }

        boolean technicalError() {
            return attempted && (rawError != null
                    || "INVALID_RESPONSE".equals(selectionStatus)
                    || "PROVIDER_FAILURE".equals(selectionStatus)
                    || "HARNESS_FAILURE".equals(selectionStatus));
        }

        boolean valid() {
            return attempted && !technicalError();
        }

        boolean rawCorrect() {
            return valid() && Objects.equals(gold, rawLabel);
        }

        boolean functionalCorrect() {
            if (!valid()) return false;
            if (NO_MATCH_TOKEN.equals(gold)) {
                return "NO_MATCH".equals(selectionStatus)
                        || "NEEDS_CLARIFICATION".equals(selectionStatus);
            }
            return "MATCHED".equals(selectionStatus) && Objects.equals(gold, acceptedIntent);
        }

        boolean correctClarification() {
            return NO_MATCH_TOKEN.equals(gold) && functionalCorrect();
        }

        boolean rejectedPositive() {
            return valid() && !NO_MATCH_TOKEN.equals(gold) && !"MATCHED".equals(selectionStatus);
        }

        boolean wrongAccepted() {
            return valid() && "MATCHED".equals(selectionStatus) && !Objects.equals(gold, acceptedIntent);
        }

        Map<String, Object> toMap() {
            var map = new LinkedHashMap<String, Object>();
            map.put("phase", phase);
            map.put("id", id);
            map.put("pair", pair);
            map.put("lang", language);
            map.put("category", category);
            map.put("scene", scene);
            map.put("message", message);
            map.put("gold", gold);
            map.put("profile", profile);
            map.put("requested_model", requestedModel);
            map.put("returned_model", returnedModel);
            map.put("repeat", repeat);
            map.put("attempted", attempted);
            map.put("raw_label", rawLabel);
            map.put("raw_confidence", rawConfidence);
            map.put("raw_scores", rawScores);
            map.put("raw_error", rawError == null ? null : rawError.name());
            map.put("selection_status", selectionStatus);
            map.put("accepted_intent", acceptedIntent);
            map.put("latency_ms", latencyMs);
            return map;
        }

        static ResultRecord fromJson(JsonNode node) {
            var scores = new LinkedHashMap<String, Double>();
            for (var entry : node.path("raw_scores").properties()) {
                if (entry.getValue().isNumber()) scores.put(entry.getKey(), entry.getValue().doubleValue());
            }
            String error = nullableText(node.path("raw_error"));
            return new ResultRecord(
                    nullableText(node.path("phase")), requiredText(node, "id"), requiredText(node, "pair"),
                    requiredText(node, "lang"), requiredText(node, "category"), requiredText(node, "scene"),
                    requiredText(node, "message"), requiredText(node, "gold"), requiredText(node, "profile"),
                    requiredText(node, "requested_model"), nullableText(node.path("returned_model")),
                    node.path("repeat").intValue(), node.path("attempted").booleanValue(),
                    nullableText(node.path("raw_label")), nullableDouble(node.path("raw_confidence")),
                    Map.copyOf(scores), error == null ? null : MeasurementError.valueOf(error),
                    requiredText(node, "selection_status"), nullableText(node.path("accepted_intent")),
                    nullableDouble(node.path("latency_ms")));
        }

        private static String requiredText(JsonNode node, String field) {
            String value = nullableText(node.path(field));
            if (value == null) throw new IllegalArgumentException("Missing result field: " + field);
            return value;
        }

        private static String nullableText(JsonNode node) {
            return node.isString() ? node.stringValue() : null;
        }

        private static Double nullableDouble(JsonNode node) {
            return node.isNumber() ? node.doubleValue() : null;
        }
    }

    private record Metrics(
            int scheduled, int completed, int valid, int errors, int notRun,
            int rawCorrect, int functionalCorrect, int correctClarification,
            int rejectedPositives, int wrongAccepted, int latencyN,
            Double latencyMeanMs, Double latencyMedianMs, Double latencyP90Ms,
            int repetitionInstabilityInputs) {
        Map<String, Object> toMap() {
            var map = new LinkedHashMap<String, Object>();
            map.put("scheduled", scheduled);
            map.put("completed", completed);
            map.put("valid", valid);
            map.put("errors", errors);
            map.put("not_run", notRun);
            map.put("raw_correct", rawCorrect);
            map.put("raw_valid", valid);
            map.put("functional_correct", functionalCorrect);
            map.put("functional_attempted", completed);
            map.put("correct_clarification", correctClarification);
            map.put("rejected_positives", rejectedPositives);
            map.put("wrong_accepted", wrongAccepted);
            map.put("latency_n", latencyN);
            map.put("latency_mean_ms", latencyMeanMs);
            map.put("latency_median_ms", latencyMedianMs);
            map.put("latency_p90_ms", latencyP90Ms);
            map.put("repetition_instability_inputs", repetitionInstabilityInputs);
            return map;
        }
    }

    private record GroupSummary(String profile, String language, String category, Metrics metrics) {
        Map<String, Object> toMap() {
            var map = new LinkedHashMap<String, Object>();
            map.put("profile", profile);
            map.put("language", language);
            map.put("category", category);
            map.putAll(metrics.toMap());
            return map;
        }
    }

    private static final class RequestPacer {
        private long previousStart;

        void awaitNextStart() throws InterruptedException {
            long now = System.nanoTime();
            long remaining = MIN_START_INTERVAL_NANOS - (now - previousStart);
            if (previousStart != 0 && remaining > 0) {
                TimeUnit.NANOSECONDS.sleep(remaining);
            }
            previousStart = System.nanoTime();
        }
    }

    private static final class CallBudget {
        private final Path path;
        private final int initialReserve;

        private CallBudget(Path path, int initialReserve) {
            this.path = path.toAbsolutePath().normalize();
            this.initialReserve = initialReserve;
        }

        void reserveBeforeCall() throws IOException {
            Files.createDirectories(path.getParent());
            int used = initialReserve;
            if (Files.isRegularFile(path)) {
                var node = MAPPER.readTree(Files.readString(path, StandardCharsets.UTF_8));
                used = node.path("used").intValue(-1);
                if (used < 0 || node.path("limit").intValue(-1) != CALL_LIMIT) {
                    throw new IllegalStateException("Invalid persisted call budget");
                }
            }
            if (used >= CALL_LIMIT) throw new IllegalStateException("Live call budget exhausted");
            var budget = new LinkedHashMap<String, Object>();
            budget.put("limit", CALL_LIMIT);
            budget.put("used", used + 1);
            budget.put("initial_reserve", initialReserve);
            budget.put("updated_at", Instant.now().toString());
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temporary, MAPPER.writeValueAsString(budget), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
