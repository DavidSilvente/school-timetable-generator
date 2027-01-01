package com.schooltimetable.engine.solver.cpsat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.SatParameters;
import com.google.protobuf.TextFormat;
import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.greedy.GreedyImprove;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import com.schooltimetable.engine.xhstt.XhsttCost;
import com.schooltimetable.engine.xhstt.XhsttEvaluator;
import com.schooltimetable.engine.xhstt.XhsttImport;
import com.schooltimetable.engine.xhstt.XhsttInstance;
import com.schooltimetable.engine.xhstt.XhsttReader;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Solves SpainSchool with {@link ModelVariant}s and {@code greedy-improve}, alternating them run by
 * run; {@code ./gradlew :engine:xhsttExperiment -Pvariant=base,<name> -Prounds=3}. It measures:
 * only a timetable that the Verifier rejects, or scores differently, fails it.
 */
@Tag("xhsttExperiment")
class XhsttExperimentTest {

  private static final String BASE = "base";

  /** The warm start improved by the greedy pass, which is no {@link ModelVariant}. */
  private static final String GREEDY_IMPROVE = "greedy-improve";

  private record Variant(Set<ModelVariant> model, boolean improve) {}

  static {
    Loader.loadNativeLibraries();
  }

  @Test
  void measuresTheVariants() throws IOException {
    // Comma-separated variants; one may combine several with "+".
    List<String> names = Arrays.asList(System.getProperty("xhstt.variant", BASE).split(","));
    List<Variant> variants = names.stream().map(XhsttExperimentTest::parse).toList();
    SatParameters params = parameters(System.getProperty("xhstt.cpSatParams", "").strip()).build();
    int rounds = Integer.getInteger("xhstt.rounds", 1);
    SolveOptions limit =
        new SolveOptions(Duration.ofSeconds(Long.getLong("xhstt.limitSeconds", 60)));

    XhsttInstance instance;
    try (InputStream in = Files.newInputStream(Path.of(System.getProperty("xhstt.spainSchool")))) {
      instance = XhsttReader.read(in).instances().getFirst();
    }
    XhsttImport imported = XhsttImport.of(instance);
    Path logs =
        Files.createDirectories(
            Path.of(
                System.getProperty("xhstt.logs"),
                LocalDateTime.now(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))));
    System.out.printf("CP-SAT logs in %s, limit %s%n", logs, limit.timeLimit());

    SoftAssertions softly = new SoftAssertions();
    for (int round = 1; round <= rounds; round++) {
      // Rotated, so that no variant always runs first in its round.
      List<Integer> order =
          new ArrayList<>(Stream.iterate(0, i -> i + 1).limit(names.size()).toList());
      Collections.rotate(order, 1 - round);
      for (int i : order) {
        String run = names.get(i) + " round " + round;
        List<CpSolver> made = new ArrayList<>();
        Variant variant = variants.get(i);
        Solver greedy = variant.improve() ? GreedyImprove.solver() : new GreedySolver();
        SolveResult[] warmStart = {null};
        CpSatSolver solver =
            new CpSatSolver(
                () -> {
                  CpSolver cp = new CpSolver();
                  cp.getParameters().mergeFrom(params).setLogToResponse(true);
                  made.add(cp);
                  return cp;
                },
                (problem, options, listener, cancellation) ->
                    warmStart[0] = greedy.solve(problem, options, listener, cancellation),
                variant.model());
        double load = load();
        SolveResult result = solver.solve(imported.problem(), limit);
        String line =
            String.format(
                Locale.ROOT,
                "%s | %s %.1f s | load %.2f -> %.2f",
                run,
                result.status(),
                result.elapsed().toMillis() / 1000.0,
                load,
                load());
        line +=
            String.format(
                Locale.ROOT,
                " | greedy %s %s in %.2f s",
                warmStart[0].status(),
                warmStart[0].objective().isPresent() ? warmStart[0].objective().getAsLong() : "-",
                warmStart[0].elapsed().toMillis() / 1000.0);
        // The whole Problem; with the neighbourhood search, the later ones are its steps.
        CpSolver first = made.getFirst();
        Files.writeString(
            logs.resolve(names.get(i) + "-round" + round + ".log"), first.response().getSolveLog());
        if (result.timetable().isEmpty()) {
          System.out.println(line);
          softly.fail(run + ": no timetable");
          continue;
        }
        Timetable timetable = result.timetable().orElseThrow();
        VerificationReport report = TimetableVerifier.verify(imported.problem(), timetable);
        XhsttCost cost = XhsttEvaluator.evaluate(instance, imported.solution(timetable));
        System.out.printf(
            Locale.ROOT,
            "%s | objective %d bound %.0f | violations %d | xhstt %d/%d | %s%n",
            line,
            result.objective().getAsLong(),
            first.bestObjectiveBound(),
            report.violations().size(),
            cost.infeasibility(),
            cost.objective(),
            cost.constraints().stream()
                .filter(c -> c.cost() > 0)
                .map(c -> c.id() + "=" + c.cost())
                .collect(Collectors.joining(" ")));
        softly.assertThat(report.violations()).as(run).isEmpty();
        softly
            .assertThat(result.objective().getAsLong())
            .as(run)
            .isEqualTo(report.softScore().total());
      }
    }
    softly.assertAll();
  }

  private static double load() {
    return ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();
  }

  /** {@code base}, or the names of one or more variants joined with "+". */
  private static Variant parse(String name) {
    Set<ModelVariant> model = EnumSet.noneOf(ModelVariant.class);
    boolean improve = false;
    if (name.equals(BASE)) {
      return new Variant(model, improve);
    }
    for (String part : name.split("\\+", -1)) {
      if (part.equals(GREEDY_IMPROVE)) {
        improve = true;
        continue;
      }
      model.add(
          Arrays.stream(ModelVariant.values())
              .filter(v -> name(v).equals(part))
              .findFirst()
              .orElseThrow(() ->
                  new IllegalArgumentException(
                      "Unknown variant \"" + part + "\"; valid names: " + validNames())));
    }
    return new Variant(model, improve);
  }

  private static String name(ModelVariant variant) {
    return variant.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  private static String validNames() {
    return Stream.concat(
            Stream.of(BASE, GREEDY_IMPROVE),
            Arrays.stream(ModelVariant.values()).map(XhsttExperimentTest::name))
        .collect(Collectors.joining(", "));
  }

  private static SatParameters.Builder parameters(String text) throws TextFormat.ParseException {
    SatParameters.Builder params = SatParameters.newBuilder();
    TextFormat.merge(text, params);
    return params;
  }
}
