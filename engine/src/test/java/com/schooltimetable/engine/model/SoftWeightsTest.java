package com.schooltimetable.engine.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SoftWeightsTest {

  @Test
  void rejectsANegativeWeightInEachField() {
    assertThatThrownBy(() -> new SoftWeights(-1, 0, 0, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("gaps=-1");
    assertThatThrownBy(() -> new SoftWeights(0, -1, 0, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("spread=-1");
    assertThatThrownBy(() -> new SoftWeights(0, 0, -1, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("undesiredSlots=-1");
    assertThatThrownBy(() -> new SoftWeights(0, 0, 0, -1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("changes=-1");
  }

  @Test
  void acceptsZeroInEachFieldAlone() {
    assertThat(new SoftWeights(0, 1, 1, 1).gaps()).isZero();
    assertThat(new SoftWeights(1, 0, 1, 1).spread()).isZero();
    assertThat(new SoftWeights(1, 1, 0, 1).undesiredSlots()).isZero();
    assertThat(new SoftWeights(1, 1, 1, 0).changes()).isZero();
  }
}
