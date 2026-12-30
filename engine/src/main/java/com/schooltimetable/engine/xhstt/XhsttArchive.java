package com.schooltimetable.engine.xhstt;

import java.util.List;

/** An XHSTT file: its instances and the solutions submitted for them. */
public record XhsttArchive(List<XhsttInstance> instances, List<SolutionGroup> solutionGroups) {

  public XhsttArchive {
    instances = List.copyOf(instances);
    solutionGroups = List.copyOf(solutionGroups);
  }

  public record SolutionGroup(String id, List<XhsttSolution> solutions) {
    public SolutionGroup {
      solutions = List.copyOf(solutions);
    }
  }
}
