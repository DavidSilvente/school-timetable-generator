package com.schooltimetable.engine.xhstt;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.model.Timetable;
import com.schooltimetable.engine.solver.SolveOptions;
import com.schooltimetable.engine.solver.SolveResult;
import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver;
import com.schooltimetable.engine.solver.greedy.GreedySolver;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import com.schooltimetable.engine.verifier.VerificationReport;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Solves SpainSchool and prints its XHSTT cost; {@code ./gradlew :engine:xhsttRun}. */
@Tag("xhsttRun")
class XhsttRunTest {

  private static final SolveOptions LIMIT = new SolveOptions(Duration.ofSeconds(60));

  @Test
  void solvesSpainSchool() throws IOException, InterruptedException {
    XhsttInstance instance;
    try (InputStream in = Files.newInputStream(Path.of(System.getProperty("xhstt.spainSchool")))) {
      instance = XhsttReader.read(in).instances().getFirst();
    }
    XhsttImport imported = XhsttImport.of(instance);
    System.out.printf(
        "Lessons %d, Sessions %d, Teachers %d, Class groups %d, Rooms %d, weights %s%n",
        imported.problem().lessons().size(),
        imported.problem().sessions().size(),
        imported.problem().teachers().size(),
        imported.problem().studentSets().size(),
        imported.problem().rooms().size(),
        imported.problem().weights());
    imported.dropped().forEach(d -> System.out.println("dropped " + d));

    run("greedy", new GreedySolver(), instance, imported);
    for (int i = 1; i <= 3; i++) {
      run("CP-SAT run " + i, new CpSatSolver(), instance, imported);
    }
  }

  private static void run(String name, Solver solver, XhsttInstance instance, XhsttImport imported)
      throws IOException, InterruptedException {
    System.out.printf("%n== %s%nuptime before: %s%n", name, uptime());
    SolveResult result = solver.solve(imported.problem(), LIMIT);
    System.out.printf(
        "uptime after:  %s%nstatus %s in %.1f s%n",
        uptime(), result.status(), result.elapsed().toMillis() / 1000.0);
    if (result.timetable().isEmpty()) {
      return;
    }
    Timetable timetable = result.timetable().get();
    VerificationReport report = TimetableVerifier.verify(imported.problem(), timetable);
    assertThat(report.violations()).isEmpty();
    assertThat(result.objective().getAsLong()).isEqualTo(report.softScore().total());
    System.out.println("our objective " + report.softScore().total());
    XhsttSolution solution = imported.solution(timetable);
    print("without post-solve", XhsttEvaluator.evaluate(instance, solution));
    XhsttSolution completed = imported.assignDroppedRoles(solution);
    print("with post-solve", XhsttEvaluator.evaluate(instance, completed));
    completed.events().stream()
        .filter(part -> isOpen(instance, part))
        .forEach(part -> System.out.printf("  left open: %s at %s%n", part.event(), part.time()));
  }

  private static boolean isOpen(XhsttInstance instance, XhsttSolution.SolutionEvent part) {
    long roles =
        instance.events().get(part.event()).resources().stream()
            .filter(slot -> slot.resource() == null)
            .count();
    return part.resources().size() < roles;
  }

  private static void print(String label, XhsttCost cost) {
    System.out.printf(
        "%s: infeasibility %d, objective %d%n", label, cost.infeasibility(), cost.objective());
    cost.constraints().stream()
        .filter(c -> c.cost() > 0)
        .forEach(c ->
            System.out.printf(
                "  %-4s %-32s %-40s deviation %d cost %d%n",
                c.required() ? "hard" : "soft", c.type(), c.id(), c.deviation(), c.cost()));
  }

  private static String uptime() throws IOException, InterruptedException {
    Process process = new ProcessBuilder("uptime").start();
    String output = new String(process.getInputStream().readAllBytes(), UTF_8).strip();
    process.waitFor();
    return output;
  }
}
