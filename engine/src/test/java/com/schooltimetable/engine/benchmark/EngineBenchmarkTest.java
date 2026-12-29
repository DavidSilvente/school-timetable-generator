package com.schooltimetable.engine.benchmark;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.instances.SyntheticInstances;
import com.schooltimetable.engine.instances.SyntheticInstances.Size;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.Slot;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.SoftConstraint;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The spike benchmark: {@code ./gradlew :engine:benchmark}. */
@Tag("benchmark")
class EngineBenchmarkTest {

  private static final long[] SEEDS = {1, 2, 3};
  private static final Path RESULTS = Path.of("build", "benchmark", "results.md");

  private final List<String> instances = new ArrayList<>();
  private final List<String> runs = new ArrayList<>();
  private final List<String> failures = new ArrayList<>();

  @Test
  void greedyAgainstCpSatOnSyntheticInstances() throws IOException {
    String loadBefore = loadAverage();
    for (Size size : Size.values()) {
      int[] limits = size == Size.REFERENCE ? new int[] {1, 5, 15, 60} : new int[] {1, 5, 10};
      for (long seed : SEEDS) {
        Problem problem = SyntheticInstances.generate(size, seed).problem();
        instances.add(describe(size, seed, problem));
        run(size, seed, problem, "greedy", new GreedySolver(), limits[limits.length - 1]);
        for (CpSatSolver.Encoding encoding : CpSatSolver.Encoding.values()) {
          for (int limit : limits) {
            run(size, seed, problem, encoding.name(), new CpSatSolver(encoding), limit);
          }
        }
      }
    }

    String report =
        """
        # Benchmark results

        Java %s, %s %s, %d processors, load average %s before and %s after.

        ## Instances

        | size | seed | Teachers | Class groups | Lessons | Sessions | Session periods | \
        Blocks | start vars unpruned | after H10 | after H10 and H5 | Room vars |
        |---|---|---|---|---|---|---|---|---|---|---|---|
        %s

        ## Runs

        Soft score columns are weighted costs from the Verifier.

        | size | seed | solver | limit s | status | elapsed s | objective | Verifier | total | \
        S1 | S2 | S3 | S4 |
        |---|---|---|---|---|---|---|---|---|---|---|---|---|
        %s
        """
            .formatted(
                System.getProperty("java.version"),
                System.getProperty("os.name"),
                System.getProperty("os.version"),
                Runtime.getRuntime().availableProcessors(),
                loadBefore,
                loadAverage(),
                String.join("\n", instances),
                String.join("\n", runs));
    Files.createDirectories(RESULTS.getParent());
    Files.writeString(RESULTS, report);
    System.out.println(report);

    assertThat(failures).as("ADR-0001 criterion 4").isEmpty();
  }

  private void run(
      Size size, long seed, Problem problem, String name, Solver solver, int limitSeconds) {
    SolveResult result = solver.solve(problem, new SolveOptions(Duration.ofSeconds(limitSeconds)));
    String measured = "- | - | - | - | - | - | -";
    if (result.timetable().isPresent()) {
      VerificationReport report = TimetableVerifier.verify(problem, result.timetable().get());
      long objective = result.objective().getAsLong();
      long total = report.softScore().total();
      if (!report.isFeasible() || objective != total) {
        failures.add(
            "%s seed %d %s %d s: violations %s, objective %d, total %d"
                .formatted(size, seed, name, limitSeconds, report.violations(), objective, total));
      }
      measured =
          "%d | %s | %d | %d | %d | %d | %d"
              .formatted(
                  objective,
                  report.isFeasible() ? "feasible" : "VIOLATIONS",
                  total,
                  report.softScore().total(SoftConstraint.GAPS),
                  report.softScore().total(SoftConstraint.SPREAD),
                  report.softScore().total(SoftConstraint.UNDESIRED_SLOTS),
                  report.softScore().total(SoftConstraint.CHANGES));
    }
    String row =
        String.format(
            Locale.ROOT,
            "| %s | %d | %s | %d | %s | %.2f | %s |",
            size,
            seed,
            name,
            limitSeconds,
            result.status(),
            result.elapsed().toNanos() / 1e9,
            measured);
    runs.add(row);
    System.out.println(row);
  }

  private static String describe(Size size, long seed, Problem problem) {
    int days = problem.timeGrid().dayCount();
    int periods = problem.timeGrid().periodCount();
    long unpruned = (long) problem.sessions().size() * days * periods;
    long fitting = 0;
    long available = 0;
    long roomVariables = 0;
    for (Session session : problem.sessions()) {
      for (int day = 0; day < days; day++) {
        for (int period = 0; period < periods; period++) {
          Slot start = new Slot(day, period);
          if (problem.timeGrid().fits(start, session.length())) {
            fitting++;
            if (teachersAvailable(problem, session, start)) {
              available++;
            }
          }
        }
      }
      if (session.lesson().roomType().isPresent()) {
        long students =
            session.lesson().studentSetIds().stream()
                .mapToLong(id -> problem.studentSet(id).orElseThrow().size())
                .sum();
        roomVariables +=
            problem.rooms().stream()
                .filter(r -> r.type().equals(session.lesson().roomType().get()))
                .filter(r -> r.capacity() >= students)
                .count();
      }
    }
    return "| %s | %d | %d | %d | %d | %d | %d | %d | %d | %d | %d | %d |"
        .formatted(
            size,
            seed,
            problem.teachers().size(),
            problem.studentSets().stream().filter(s -> s.isClassGroup()).count(),
            problem.lessons().size(),
            problem.sessions().size(),
            problem.sessions().stream().mapToInt(Session::length).sum(),
            problem.blocks().size(),
            unpruned,
            fitting,
            available,
            roomVariables);
  }

  private static boolean teachersAvailable(Problem problem, Session session, Slot start) {
    return session.lesson().teacherIds().stream()
        .map(id -> problem.teacher(id).orElseThrow())
        .allMatch(teacher ->
            problem.timeGrid().occupied(start, session.length()).stream()
                .noneMatch(teacher.unavailable()::contains));
  }

  private static String loadAverage() {
    return String.format(
        Locale.ROOT, "%.1f", ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage());
  }
}
