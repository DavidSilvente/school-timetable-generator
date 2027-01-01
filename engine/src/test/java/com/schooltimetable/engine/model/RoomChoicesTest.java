package com.schooltimetable.engine.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class RoomChoicesTest {

  private static final List<String> ROOMS =
      IntStream.range(0, 12).mapToObj(i -> "R" + i).toList();

  @Test
  void listsTheChoicesInTheOrderOfTheCandidates() {
    assertThat(RoomChoices.distinct(List.of(List.of("B", "A"), List.of("A", "B", "C"))))
        .containsExactly(
            List.of("B", "A"), List.of("B", "C"), List.of("A", "B"), List.of("A", "C"));
  }

  @Test
  void leavesOutTheRoomsThatALaterRoleNeeds() {
    assertThat(
            RoomChoices.distinct(
                List.of(List.of("A", "B", "C"), List.of("A", "B"), List.of("A"))))
        .containsExactly(List.of("C", "B", "A"));
  }

  @Test
  void givesTheEmptyChoiceWithoutRoles() {
    assertThat(RoomChoices.distinct(List.of())).containsExactly(List.of());
  }

  // Both cases have billions of partial choices and no complete one.
  @Test
  @Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
  void findsNoChoiceForMoreRolesThanRoomsWithoutTryingEveryPartialOne() {
    assertThat(RoomChoices.distinct(Collections.nCopies(ROOMS.size() + 1, ROOMS))).isEmpty();
  }

  @Test
  @Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
  void findsNoChoiceForALastRoleWithoutCandidatesWithoutTryingEveryPartialOne() {
    List<List<String>> byRole = new ArrayList<>(Collections.nCopies(ROOMS.size() - 1, ROOMS));
    byRole.add(List.of());

    assertThat(RoomChoices.distinct(byRole)).isEmpty();
  }
}
