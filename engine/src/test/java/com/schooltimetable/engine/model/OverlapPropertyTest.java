package com.schooltimetable.engine.model;

import static com.schooltimetable.engine.ProblemBuilder.problem;
import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.ProblemBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class OverlapPropertyTest {

  private static final int CASES = 500;

  /** One part of each Division of one Class group (formalization §1). */
  private record Cohort(String classGroup, Map<String, String> parts) {}

  @Test
  void pairwiseOverlapAgreesWithCohortIntersection() {
    for (long seed = 0; seed < CASES; seed++) {
      Random random = new Random(seed);
      ProblemBuilder builder = problem();
      Map<String, Set<Cohort>> cov = new LinkedHashMap<>();
      List<String> description = new ArrayList<>();

      int groups = 1 + random.nextInt(3);
      for (int g = 0; g < groups; g++) {
        String group = "G" + g;
        builder.classGroup(group, 30);
        Map<String, List<String>> divisions = new LinkedHashMap<>();
        int divisionCount = random.nextInt(4);
        for (int d = 0; d < divisionCount; d++) {
          List<String> parts = new ArrayList<>();
          int partCount = 1 + random.nextInt(3);
          for (int p = 0; p < partCount; p++) {
            String subgroup = group + "-D" + d + "-" + p;
            builder.subgroup(subgroup, 1 + random.nextInt(30), group, "D" + d);
            parts.add(subgroup);
          }
          divisions.put("D" + d, parts);
        }
        description.add(group + "=" + divisions);

        Set<Cohort> cohorts = cohorts(group, divisions);
        cov.put(group, cohorts);
        divisions.forEach((division, parts) ->
            parts.forEach(subgroup ->
                cov.put(
                    subgroup,
                    cohorts.stream()
                        .filter(k -> k.parts().get(division).equals(subgroup))
                        .collect(Collectors.toSet()))));
      }

      Problem built = builder.build();
      for (String a : cov.keySet()) {
        for (String b : cov.keySet()) {
          assertThat(built.overlaps(a, b))
              .as("seed %d, %s, overlaps(%s, %s)", seed, description, a, b)
              .isEqualTo(!Collections.disjoint(cov.get(a), cov.get(b)));
        }
      }
    }
  }

  private static Set<Cohort> cohorts(String group, Map<String, List<String>> divisions) {
    List<Map<String, String>> product = List.of(Map.of());
    for (Map.Entry<String, List<String>> division : divisions.entrySet()) {
      List<Map<String, String>> next = new ArrayList<>();
      for (Map<String, String> partial : product) {
        for (String part : division.getValue()) {
          Map<String, String> extended = new HashMap<>(partial);
          extended.put(division.getKey(), part);
          next.add(extended);
        }
      }
      product = next;
    }
    return product.stream().map(parts -> new Cohort(group, parts)).collect(Collectors.toSet());
  }
}
