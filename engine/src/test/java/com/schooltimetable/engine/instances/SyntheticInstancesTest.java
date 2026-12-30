package com.schooltimetable.engine.instances;

import static org.assertj.core.api.Assertions.assertThat;

import com.schooltimetable.engine.instances.SyntheticInstances.Instance;
import com.schooltimetable.engine.instances.SyntheticInstances.Size;
import com.schooltimetable.engine.model.Problem;
import com.schooltimetable.engine.model.Session;
import com.schooltimetable.engine.model.SoftWeights;
import com.schooltimetable.engine.model.StudentGroup;
import com.schooltimetable.engine.model.Teacher;
import com.schooltimetable.engine.verifier.TimetableVerifier;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class SyntheticInstancesTest {

  @ParameterizedTest
  @EnumSource(Size.class)
  void sameSeedGivesTheSameInstance(Size size) {
    Instance first = SyntheticInstances.generate(size, 7);
    Instance second = SyntheticInstances.generate(size, 7);

    assertThat(second.planted()).isEqualTo(first.planted());
    Problem a = first.problem();
    Problem b = second.problem();
    assertThat(b.timeGrid()).isEqualTo(a.timeGrid());
    assertThat(b.teachers()).isEqualTo(a.teachers());
    assertThat(b.studentSets()).isEqualTo(a.studentSets());
    assertThat(b.rooms()).isEqualTo(a.rooms());
    assertThat(b.subjects()).isEqualTo(a.subjects());
    assertThat(b.lessons()).isEqualTo(a.lessons());
    assertThat(b.blocks()).isEqualTo(a.blocks());
    assertThat(b.pins()).isEqualTo(a.pins());
    assertThat(b.weights()).isEqualTo(a.weights());
    assertThat(b.reference()).isEqualTo(a.reference());
  }

  @Test
  void eachClassGroupStudiesSeveralSubjects() {
    Problem problem = SyntheticInstances.generate(Size.SMALL, 1).problem();
    for (StudentGroup group : problem.studentSets()) {
      if (group.isClassGroup()) {
        long subjects =
            problem.lessons().stream()
                .filter(lesson -> lesson.studentSetIds().equals(java.util.List.of(group.id())))
                .map(lesson -> lesson.subjectId())
                .distinct()
                .count();
        assertThat(subjects).as(group.id()).isGreaterThanOrEqualTo(5);
      }
    }
  }

  @Test
  void anotherSeedGivesAnotherTimetable() {
    assertThat(SyntheticInstances.generate(Size.SMALL, 2).planted())
        .isNotEqualTo(SyntheticInstances.generate(Size.SMALL, 1).planted());
  }

  @ParameterizedTest
  @EnumSource(Size.class)
  void plantedTimetableIsFeasibleForSeveralSeeds(Size size) {
    LongStream.range(0, 10)
        .forEach(seed -> {
          Instance instance = SyntheticInstances.generate(size, seed);
          assertThat(TimetableVerifier.verify(instance.problem(), instance.planted()).violations())
              .as("seed %d", seed)
              .isEmpty();
        });
  }

  @ParameterizedTest
  @EnumSource(Size.class)
  void teachersAreUnavailableBetween15And30PercentOfTheSlots(Size size) {
    assertThat(SyntheticInstances.generate(size, 1).problem().teachers())
        .allSatisfy(t -> {
          assertThat(t.unavailable()).hasSizeBetween(6, 10);
          assertThat(t.undesired()).isNotEmpty().doesNotContainAnyElementsOf(t.unavailable());
        });
  }

  @Test
  void smallHasAboutTenTeachers() {
    assertThat(SyntheticInstances.generate(Size.SMALL, 1).problem().teachers()).hasSize(10);
  }

  @Test
  void referenceHasTheShapeOfTheSpanishInstance() {
    Problem problem = SyntheticInstances.generate(Size.REFERENCE, 1).problem();

    assertThat(problem.timeGrid().dayCount() * problem.timeGrid().periodCount()).isEqualTo(35);
    assertThat(problem.timeGrid().periods().get(2).breakAfter()).isTrue();
    assertThat(problem.teachers()).extracting(Teacher::id).hasSize(66);
    assertThat(problem.rooms()).hasSize(4);
    assertThat(problem.studentSets()).filteredOn(StudentGroup::isClassGroup).hasSize(21);
    assertThat(problem.studentSets()).anyMatch(s -> !s.isClassGroup());
    assertThat(problem.lessons()).hasSizeBetween(215, 235);
    assertThat(problem.sessions().stream().mapToInt(Session::length).sum()).isBetween(419, 459);
    assertThat(problem.sessions()).anyMatch(s -> s.length() == 2);
    assertThat(problem.blocks()).isNotEmpty();
    assertThat(problem.lessons()).anyMatch(l -> l.roomType().isPresent());
    SoftWeights weights = problem.weights();
    assertThat(new int[] {weights.gaps(), weights.spread(), weights.undesiredSlots()})
        .doesNotContain(0);
    assertThat(weights.changes()).isPositive();
    assertThat(problem.reference()).isEmpty();
  }

  @Test
  void hardReferenceKeepsTheShapeOfTheReference() {
    Problem problem = SyntheticInstances.generate(Size.REFERENCE_HARD, 1).problem();

    assertThat(problem.timeGrid().dayCount() * problem.timeGrid().periodCount()).isEqualTo(35);
    assertThat(problem.teachers()).hasSize(66);
    assertThat(problem.rooms()).hasSize(4);
    assertThat(problem.studentSets()).filteredOn(StudentGroup::isClassGroup).hasSize(21);
  }

  @ParameterizedTest
  @ValueSource(longs = {1, 2, 3})
  void hardReferenceHasHeavierTeacherLoadsAndTwiceTheBlocks(long seed) {
    Problem reference = SyntheticInstances.generate(Size.REFERENCE, seed).problem();
    Problem hard = SyntheticInstances.generate(Size.REFERENCE_HARD, seed).problem();

    assertThat(averageTeacherLoad(hard) / averageTeacherLoad(reference)).isBetween(1.23, 1.27);
    assertThat(hard.blocks()).hasSize(2 * reference.blocks().size());
  }

  private static double averageTeacherLoad(Problem problem) {
    return problem.sessions().stream()
            .mapToInt(s -> s.length() * s.lesson().teacherIds().size())
            .sum()
        / (double) problem.teachers().size();
  }
}
