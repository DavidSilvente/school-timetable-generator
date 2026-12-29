package com.schooltimetable.engine.solver;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.ortools.Loader;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import org.junit.jupiter.api.Test;

/** The OR-Tools native library loads on this platform and solves a trivial model (ADR-0001). */
class OrToolsSmokeTest {

  @Test
  void loadsTheNativeLibraryAndSolvesATrivialModel() {
    Loader.loadNativeLibraries();
    CpModel model = new CpModel();
    IntVar x = model.newIntVar(0, 10, "x");
    IntVar y = model.newIntVar(0, 10, "y");
    model.addEquality(LinearExpr.sum(new IntVar[] {x, y}), 7);
    model.maximize(x);

    CpSolver solver = new CpSolver();
    CpSolverStatus status = solver.solve(model);

    assertThat(status).isEqualTo(CpSolverStatus.OPTIMAL);
    assertThat(solver.value(x)).isEqualTo(7);
    assertThat(solver.value(y)).isZero();
  }
}
