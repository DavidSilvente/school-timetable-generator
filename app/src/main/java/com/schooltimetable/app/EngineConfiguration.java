package com.schooltimetable.app;

import com.schooltimetable.engine.solver.Solver;
import com.schooltimetable.engine.solver.cpsat.CpSatDiagnoser;
import com.schooltimetable.engine.solver.cpsat.CpSatSolver;
import com.schooltimetable.engine.solver.diagnosis.Diagnoser;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class EngineConfiguration {

  @Bean
  Solver solver() {
    return new CpSatSolver();
  }

  @Bean
  Diagnoser diagnoser() {
    return new CpSatDiagnoser();
  }

  /** Times how long an ended solve is remembered. */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
