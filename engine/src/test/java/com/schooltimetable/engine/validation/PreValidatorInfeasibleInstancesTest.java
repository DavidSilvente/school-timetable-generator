package com.schooltimetable.engine.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.instances.InfeasibleInstances;
import com.schooltimetable.engine.instances.InfeasibleInstances.Infeasible;
import java.util.List;
import java.util.function.LongFunction;
import org.junit.jupiter.api.Test;

/** Each contradiction of {@link InfeasibleInstances} gets the Finding it implies (S6). */
class PreValidatorInfeasibleInstancesTest {

  @Test
  void pinClash() {
    check(
        InfeasibleInstances::pinClash,
        (infeasible, findings) ->
            assertThat(findings)
                .anySatisfy(f -> {
                  assertThat(f.check()).isEqualTo(Check.PIN_CLASH);
                  assertThat(f.teacherIds()).isEqualTo(infeasible.teacherIds());
                  assertThat(f.lessonIds())
                      .containsExactlyInAnyOrderElementsOf(infeasible.lessonIds());
                }));
  }

  @Test
  void blockWithoutCommonStart() {
    check(
        InfeasibleInstances::blockWithoutCommonStart,
        (infeasible, findings) ->
            assertThat(findings)
                .singleElement()
                .satisfies(f -> {
                  assertThat(f.check()).isEqualTo(Check.BLOCK_WITHOUT_COMMON_START);
                  assertThat(f.blockIds()).containsExactly(infeasible.blockId().orElseThrow());
                  assertThat(f.teacherIds())
                      .containsExactlyInAnyOrderElementsOf(infeasible.teacherIds());
                }));
  }

  @Test
  void teacherWithoutDoubleStart() {
    check(
        InfeasibleInstances::teacherWithoutDoubleStart,
        (infeasible, findings) ->
            assertThat(findings)
                .anySatisfy(f -> {
                  assertThat(f.check()).isEqualTo(Check.TEACHER_DOUBLES);
                  assertThat(f.teacherIds()).isEqualTo(infeasible.teacherIds());
                  assertThat(f.available()).hasValue(0);
                }));
  }

  @Test
  void roomDemandAboveRoomSlots() {
    check(
        InfeasibleInstances::roomDemandAboveRoomSlots,
        (infeasible, findings) ->
            assertThat(findings)
                .anySatisfy(f -> {
                  assertThat(f.check()).isEqualTo(Check.ROOM_TYPE_OVERLOAD);
                  assertThat(f.roomType()).contains("computer room");
                  assertThat(f.required()).hasValue(36);
                  assertThat(f.available()).hasValue(35);
                }));
  }

  private interface Expectation {
    void verify(Infeasible infeasible, List<Finding> findings);
  }

  private static void check(LongFunction<Infeasible> variant, Expectation expectation) {
    for (long seed = 1; seed <= 5; seed++) {
      Infeasible infeasible = variant.apply(seed);
      expectation.verify(infeasible, PreValidator.check(infeasible.instance().problem()));
    }
  }
}
