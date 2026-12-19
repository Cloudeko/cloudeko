package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Selector;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SelectorTest {

  private final Location location = new Location("cloudeko.yaml", 3, 9);
  private final Map<String, Set<String>> labels = Map.of("os", new LinkedHashSet<>(List.of("linux", "windows")),
      "arch", new LinkedHashSet<>(List.of("x64", "arm64")), "env", Set.of("dev"));

  private Selector selector(String... labelsAndValues) {
    Map<String, Set<String>> valuesByLabel = new LinkedHashMap<>();
    for (int index = 0; index < labelsAndValues.length; index += 2) {
      valuesByLabel.put(labelsAndValues[index], Set.of(labelsAndValues[index + 1].split(",")));
    }
    return new Selector(valuesByLabel, location);
  }

  @Test
  void matchesATargetWithTheValueOfEveryLabel() {
    assertThat(selector("os", "linux", "arch", "x64").matches(new Target().addLabel("os", "linux").addLabel("arch", "x64")
        .addLabel("env", "dev")))
        .isTrue();
  }

  @Test
  void matchesATargetWithOneOfTheValuesOfALabel() {
    assertThat(selector("arch", "x64,arm64").matches(new Target().addLabel("os", "linux").addLabel("arch", "arm64"))).isTrue();
  }

  @Test
  void doesNotMatchATargetWithAnotherValue() {
    assertThat(selector("os", "linux", "arch", "x64").matches(new Target().addLabel("os", "linux").addLabel("arch", "arm64")))
        .isFalse();
  }

  @Test
  void doesNotMatchATargetWithoutTheLabel() {
    assertThat(selector("env", "dev").matches(new Target().addLabel("os", "linux").addLabel("arch", "x64"))).isFalse();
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

  @Test
  void acceptsDeclaredLabelsAndValues() {
    selector("os", "linux,windows", "env", "dev").checkLabels(labels);
  }

  @Test
  void failsOnAnUndeclaredLabel() {
    assertThat(catchThrowable(() -> selector("cpu", "avx").checkLabels(labels))).isInstanceOf(ConfigException.class)
        .hasMessage("cloudeko.yaml:3:9: the label cpu is not declared in labels.");
  }

  @Test
  void failsOnAnUndeclaredValue() {
    assertThat(catchThrowable(() -> selector("arch", "riscv").checkLabels(labels))).isInstanceOf(
        ConfigException.class).hasMessage("cloudeko.yaml:3:9: the label arch has no value riscv, only x64, arm64.");
  }

  @Test
  void keepsTheLocationInItsError() {
    ConfigException failure = (ConfigException) catchThrowable(() -> selector("cpu", "avx").checkLabels(labels));

    assertThat(failure.getLocation()).isEqualTo(location);
  }
}
