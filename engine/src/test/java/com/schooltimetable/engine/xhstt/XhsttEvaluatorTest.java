package com.schooltimetable.engine.xhstt;

import static com.schooltimetable.engine.xhstt.XhsttXml.archive;
import static com.schooltimetable.engine.xhstt.XhsttXml.constraint;
import static com.schooltimetable.engine.xhstt.XhsttXml.part;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class XhsttEvaluatorTest {

  private static final String ALL_EVENTS =
      "<AppliesTo><EventGroups><EventGroup Reference=\"All\"/></EventGroups></AppliesTo>";
  private static final String COURSE =
      "<AppliesTo><EventGroups><EventGroup Reference=\"C\"/></EventGroups></AppliesTo>";
  private static final String T1 =
      "<AppliesTo><Resources><Resource Reference=\"T1\"/></Resources></AppliesTo>";
  private static final String TEACHERS =
      "<AppliesTo><ResourceGroups><ResourceGroup Reference=\"Teachers\"/></ResourceGroups>"
          + "</AppliesTo>";
  private static final String BOTH_DAYS =
      "<TimeGroups><TimeGroup Reference=\"Mon\"/><TimeGroup Reference=\"Tue\"/></TimeGroups>";

  @Test
  void assignTimeCostsTheDurationLeftWithoutTime() {
    assertCost(
        constraint("AssignTimeConstraint", true, 3, ALL_EVENTS),
        part("A", 2, null, "R1") + part("B", 1, "Mon1", null),
        2,
        6,
        0);
  }

  @Test
  void assignResourceCostsTheDurationWithoutResourceAndSkipsPreassignedOnes() {
    assertCost(
        constraint("AssignResourceConstraint", false, 5, ALL_EVENTS + "<Role>Room</Role>"),
        part("A", 1, "Mon1", "R1") + part("A", 1, "Mon2", null) + part("B", 1, "Mon3", null),
        1,
        0,
        5);
  }

  @Test
  void preferResourcesCostsTheDurationOnOtherResourcesAndIgnoresUnassignedOnes() {
    String body =
        ALL_EVENTS + "<Resources><Resource Reference=\"R1\"/></Resources><Role>Room</Role>";
    assertCost(
        constraint("PreferResourcesConstraint", true, 1, body),
        part("A", 2, "Mon1", "R2"),
        2,
        2,
        0);
    assertCost(
        constraint("PreferResourcesConstraint", true, 1, body),
        part("A", 1, "Mon1", "R1") + part("A", 1, "Mon2", null),
        0,
        0,
        0);
  }

  @Test
  void aPreassignedResourceWithARoleCostsNothingToAssignOrPrefer() {
    String assign =
        constraint("AssignResourceConstraint", true, 1, ALL_EVENTS + "<Role>Teacher</Role>");
    String prefer =
        constraint(
            "PreferResourcesConstraint",
            true,
            1,
            ALL_EVENTS + "<Resources><Resource Reference=\"T2\"/></Resources><Role>Teacher</Role>");
    String preassigned = "<Resource Reference=\"T1\"><Role>Teacher</Role></Resource>";
    String open = "<Resource><Role>Teacher</Role><ResourceType Reference=\"Teacher\"/></Resource>";
    String onT1 =
        "<Event Reference=\"B\"><Time Reference=\"Mon1\"/><Resources>"
            + "<Resource Reference=\"T1\"><Role>Teacher</Role></Resource></Resources></Event>";

    assertThat(deviationOfB(assign, preassigned, "")).isZero();
    assertThat(deviationOfB(prefer, preassigned, "")).isZero();
    assertThat(deviationOfB(assign, open, "")).isEqualTo(1);
    assertThat(deviationOfB(prefer, open, onT1)).isEqualTo(1);
  }

  private static long deviationOfB(String constraint, String teacher, String solution) {
    String xml =
        archive(constraint, solution)
            .replace(
                "<Resources><Resource Reference=\"T1\"/></Resources>",
                "<Resources>" + teacher + "</Resources>");
    return evaluateFirst(XhsttXml.read(xml)).constraints().getFirst().deviation();
  }

  @Test
  void splitEventsCostsBadDurationsAndBadAmounts() {
    String body =
        ALL_EVENTS
            + "<MinimumDuration>1</MinimumDuration><MaximumDuration>1</MaximumDuration>"
            + "<MinimumAmount>2</MinimumAmount><MaximumAmount>9</MaximumAmount>";
    // A: one part of duration 2 (too long, one part short). B: one part (one short).
    assertCost(
        constraint("SplitEventsConstraint", true, 1, body),
        part("A", 2, "Mon1", null) + part("B", 1, "Tue1", null),
        3,
        3,
        0);
  }

  @Test
  void splitEventsCostsTheAmountAboveTheMaximum() {
    String body =
        ALL_EVENTS
            + "<MinimumDuration>1</MinimumDuration><MaximumDuration>2</MaximumDuration>"
            + "<MinimumAmount>1</MinimumAmount><MaximumAmount>1</MaximumAmount>";
    assertCost(
        constraint("SplitEventsConstraint", false, 4, body),
        part("A", 1, "Mon1", null) + part("A", 1, "Tue1", null),
        1,
        0,
        4);
  }

  @Test
  void spreadEventsCostsShortfallAndExcessOfStartingTimesPerTimeGroup() {
    String body =
        COURSE
            + "<TimeGroups>"
            + "<TimeGroup Reference=\"Mon\"><Minimum>0</Minimum><Maximum>1</Maximum></TimeGroup>"
            + "<TimeGroup Reference=\"Tue\"><Minimum>1</Minimum><Maximum>1</Maximum></TimeGroup>"
            + "</TimeGroups>";
    // Three starts on Monday: two too many; none on Tuesday: one short.
    assertCost(
        constraint("SpreadEventsConstraint", false, 10, body),
        part("A", 1, "Mon1", null) + part("A", 1, "Mon2", null) + part("B", 1, "Mon3", null),
        3,
        0,
        30);
    // A part of duration 2 starts once, and a part without time is ignored.
    assertCost(
        constraint("SpreadEventsConstraint", false, 10, body),
        part("A", 2, "Mon1", null) + part("B", 1, null, null),
        1,
        0,
        10);
  }

  @Test
  void avoidClashesCostsEveryExtraAttendanceAtEveryTimeOfAPart() {
    // T1 attends A at Mon1-Mon2 and B at Mon2: one extra attendance.
    assertCost(
        constraint("AvoidClashesConstraint", true, 1, TEACHERS),
        part("A", 2, "Mon1", null) + part("B", 1, "Mon2", null),
        1,
        1,
        0);
  }

  @Test
  void aResourceListedTwiceCountsTwice() {
    String body =
        "<AppliesTo><ResourceGroups><ResourceGroup Reference=\"Teachers\"/></ResourceGroups>"
            + "<Resources><Resource Reference=\"T1\"/></Resources></AppliesTo>";
    assertCost(
        constraint("AvoidClashesConstraint", true, 1, body),
        part("A", 2, "Mon1", null) + part("B", 1, "Mon2", null),
        2,
        2,
        0);
  }

  @Test
  void avoidUnavailableTimesCostsEachUnavailableBusyTimeOnce() {
    String body =
        T1
            + "<Times><Time Reference=\"Mon1\"/><Time Reference=\"Mon2\"/>"
            + "<Time Reference=\"Tue1\"/></Times>";
    assertCost(
        constraint("AvoidUnavailableTimesConstraint", true, 2, body),
        part("A", 2, "Mon1", null) + part("B", 1, "Mon2", null),
        2,
        4,
        0);
  }

  @Test
  void clusterBusyTimesCostsBusyGroupsOutsideTheLimits() {
    String solution = part("A", 2, "Mon1", null) + part("B", 1, "Tue1", null);
    assertCost(
        constraint(
            "ClusterBusyTimesConstraint",
            false,
            100,
            T1 + BOTH_DAYS + "<Minimum>0</Minimum><Maximum>1</Maximum>"),
        solution,
        1,
        0,
        100);
    // T2 is never busy: two groups short.
    assertCost(
        constraint(
            "ClusterBusyTimesConstraint",
            false,
            1,
            "<AppliesTo><Resources><Resource Reference=\"T2\"/></Resources></AppliesTo>"
                + BOTH_DAYS
                + "<Minimum>2</Minimum><Maximum>2</Maximum>"),
        solution,
        2,
        0,
        2);
  }

  @Test
  void limitBusyTimesCostsEachBusyGroupButNotIdleOnes() {
    // Monday: 2 busy times, one above the maximum. Tuesday: idle, so no shortfall.
    assertCost(
        constraint(
            "LimitBusyTimesConstraint",
            false,
            7,
            T1 + BOTH_DAYS + "<Minimum>1</Minimum><Maximum>1</Maximum>"),
        part("A", 2, "Mon1", null) + part("B", 1, "Mon2", null),
        1,
        0,
        7);
    // One busy time per day, one short of the minimum on each.
    assertCost(
        constraint(
            "LimitBusyTimesConstraint",
            false,
            1,
            T1 + BOTH_DAYS + "<Minimum>2</Minimum><Maximum>3</Maximum>"),
        part("A", 1, "Mon1", null) + part("A", 1, "Tue1", null),
        2,
        0,
        2);
  }

  @Test
  void anEventAbsentFromTheSolutionIsOnePartWithNothingAssigned() {
    assertCost(constraint("AssignTimeConstraint", true, 1, ALL_EVENTS), "", 3, 3, 0);
  }

  @Test
  void hardAndSoftCostsAreSummedApartAndReportedPerConstraint() {
    XhsttArchive read =
        XhsttXml.read(
            archive(
                constraint("AssignTimeConstraint", true, 1, ALL_EVENTS)
                    + constraint("AvoidClashesConstraint", false, 9, TEACHERS),
                part("A", 2, "Mon1", null) + part("B", 1, null, null)));

    XhsttCost cost = evaluateFirst(read);

    assertThat(cost.infeasibility()).isEqualTo(1);
    assertThat(cost.objective()).isZero();
    assertThat(cost.constraints())
        .containsExactly(
            new XhsttCost.ConstraintCost(
                "c-AssignTimeConstraint", "AssignTimeConstraint", true, 1, 1),
            new XhsttCost.ConstraintCost(
                "c-AvoidClashesConstraint", "AvoidClashesConstraint", false, 0, 0));
  }

  @Test
  void rejectsSolutionsXhsttCallsIllegal() {
    assertRejected(part("A", 1, "Mon1", null), "Event \"A\"");
    assertRejected(part("A", 2, "Tue3", null), "Event \"A\"");
    assertRejected(part("A", 2, "Sun1", null), "Sun1");
    assertRejected(part("A", 2, "Mon1", "T2"), "T2");
    assertRejected(part("B", 1, "Mon1", "R1"), "Room");
  }

  @Test
  void rejectsASolutionWhosePartsWouldExhaustTheHeap() {
    XhsttArchive read = preassignedToB(50_000, 1, "<Event Reference=\"B\"/>".repeat(5_000));

    assertTooMuchLoadingWork(read);
  }

  @Test
  void loadsASolutionUpToTheWorkBoundAndRejectsOneStepMore() {
    // A: (1 + 2 resources) * duration 2 = 6. B: (1 + 49 996) * duration 2 = 99 994.
    String onTime =
        part("A", 2, "Mon1", null) + part("B", 1, "Mon1", null) + part("B", 1, "Mon2", null);

    assertThat(evaluateFirst(preassignedToB(49_996, 2, onTime)).infeasibility()).isZero();
    assertTooMuchLoadingWork(preassignedToB(49_997, 2, onTime));
  }

  @Test
  void chargesAnAbsentEventItsResourcesOnceWhateverItsDuration() {
    // A, absent: 1 + 2 resources = 3. B, absent: 1 + 99 996 = 99 997.
    XhsttCost cost = evaluateFirst(preassignedToB(99_996, 1_000, ""));

    assertThat(cost.infeasibility()).isZero();
    assertThat(cost.objective()).isZero();
    assertTooMuchLoadingWork(preassignedToB(99_997, 1_000, ""));
  }

  @Test
  void rejectsASolutionThatAssignsTooManyRoles() {
    // Every assigned role is searched for among all the resources: 401 * (1 + 400) steps.
    StringBuilder slots = new StringBuilder();
    StringBuilder assigned = new StringBuilder();
    for (int i = 0; i < 400; i++) {
      slots.append(
          "<Resource><Role>%d</Role><ResourceType Reference=\"Teacher\"/></Resource>".formatted(i));
      assigned.append("<Resource Reference=\"T1\"><Role>%d</Role></Resource>".formatted(i));
    }
    String solution = "<Event Reference=\"B\"><Resources>" + assigned + "</Resources></Event>";
    XhsttArchive read =
        XhsttXml.read(
            archive("", solution)
                .replace(
                    "<Resources><Resource Reference=\"T1\"/></Resources>",
                    "<Resources>" + slots + "</Resources>"));

    assertTooMuchLoadingWork(read);
  }

  /** Event B, lasting {@code duration}, preassigned to T1 {@code times} times over. */
  private static XhsttArchive preassignedToB(int times, int duration, String solution) {
    StringBuilder resources = new StringBuilder();
    for (int left = times; left > 0; left -= 10_000) {
      resources
          .append("<Resources>")
          .append("<Resource Reference=\"T1\"/>".repeat(Math.min(left, 10_000)))
          .append("</Resources>");
    }
    return XhsttXml.read(
        archive("", solution)
            .replace(
                "<Duration>1</Duration><Course", "<Duration>" + duration + "</Duration><Course")
            .replace("<Resources><Resource Reference=\"T1\"/></Resources>", resources));
  }

  private static void assertTooMuchLoadingWork(XhsttArchive read) {
    assertThatThrownBy(() -> evaluateFirst(read))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessage(
            "Loading the solution needs more than 100000 steps of work"
                + " (resources x (duration + assigned roles) over its solution events,"
                + " plus the resources of each absent event)");
  }

  private static void assertRejected(String solution, String named) {
    XhsttArchive read = XhsttXml.read(archive("", solution));
    assertThatThrownBy(() -> evaluateFirst(read))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessageContaining(named);
  }

  private static XhsttCost evaluateFirst(XhsttArchive read) {
    return XhsttEvaluator.evaluate(
        read.instances().getFirst(), read.solutionGroups().getFirst().solutions().getFirst());
  }

  private static void assertCost(
      String constraint, String solution, long deviation, long infeasibility, long objective) {
    XhsttCost cost = evaluateFirst(XhsttXml.read(archive(constraint, solution)));

    assertThat(cost.constraints())
        .singleElement()
        .extracting(XhsttCost.ConstraintCost::deviation)
        .isEqualTo(deviation);
    assertThat(cost.infeasibility()).isEqualTo(infeasibility);
    assertThat(cost.objective()).isEqualTo(objective);
  }
}
