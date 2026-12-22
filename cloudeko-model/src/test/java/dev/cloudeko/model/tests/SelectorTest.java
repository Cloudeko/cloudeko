package dev.cloudeko.model.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Selector;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SelectorTest {

  private final Location location = new Location("cloudeko.yaml", 3, 9);

  private Selector selector(String... labelsAndValues) {
    Map<String, Set<String>> valuesByLabel = new LinkedHashMap<>();
    for (int index = 0; index < labelsAndValues.length; index += 2) {
      valuesByLabel.put(labelsAndValues[index], Set.of(labelsAndValues[index + 1].split(",")));
    }
    return new Selector(valuesByLabel, location);
  }

  @Test
  void matchesATargetWithTheValueOfEveryLabel() {
    assertThat(selector("os", "linux", "arch", "x64").matches(Map.of("os", "linux", "arch", "x64", "env", "dev")))
        .isTrue();
  }

  @Test
  void matchesATargetWithOneOfTheValuesOfALabel() {
    assertThat(
        selector("arch", "x64,arm64").matches(Map.of("os", "linux", "arch", "arm64")))
        .isTrue();
  }

  @Test
  void doesNotMatchATargetWithAnotherValue() {
    assertThat(selector("os", "linux", "arch", "x64")
        .matches(Map.of("os", "linux", "arch", "arm64")))
        .isFalse();
  }

  @Test
  void doesNotMatchATargetWithoutTheLabel() {
    assertThat(selector("env", "dev").matches(Map.of("os", "linux", "arch", "x64")))
        .isFalse();
  }

  @Test
  void isMoreSpecificThanASelectorWithFewerOfItsLabels() {
    assertThat(selector("os", "linux", "arch", "x64").isMoreSpecificThan(selector("os", "linux"))).isTrue();
    assertThat(selector("os", "linux", "arch", "x64").isMoreSpecificThan(selector("arch", "x64,arm64"))).isTrue();
  }

  @Test
  void isNotMoreSpecificThanASelectorWithTheSameLabels() {
    assertThat(selector("os", "linux").isMoreSpecificThan(selector("os", "linux,windows"))).isFalse();
    assertThat(selector("os", "linux,windows").isMoreSpecificThan(selector("os", "linux"))).isFalse();
  }

  @Test
  void isNotMoreSpecificThanASelectorWithOtherLabels() {
    assertThat(selector("os", "linux", "env", "dev").isMoreSpecificThan(selector("arch", "x64"))).isFalse();
  }

  @Test
  void isNotMoreSpecificThanASelectorWithMoreLabels() {
    assertThat(selector("os", "linux").isMoreSpecificThan(selector("os", "linux", "arch", "x64"))).isFalse();
  }
}
