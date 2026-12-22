package dev.cloudeko.model.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.ResourceAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ResourceAddressTest {

  @Test
  void namesAResourceBySectionAndName() {
    ResourceAddress address = new ResourceAddress("workloads", "weather");

    assertThat(address.getSection()).isEqualTo("workloads");
    assertThat(address.getName()).isEqualTo("weather");
    assertThat(address).hasToString("workloads.weather");
  }

  @Test
  void readsWhatItWrites() {
    assertThat(new ResourceAddress("workloads.weather")).isEqualTo(new ResourceAddress("workloads", "weather"));
    assertThat(new ResourceAddress("workloads.weather").toJson()).isEqualTo("workloads.weather");
  }

  @Test
  void keepsADashInAName() {
    assertThat(new ResourceAddress("artifacts.cloudeko-state").getName()).isEqualTo("cloudeko-state");
  }

  @Test
  void isEqualOnlyToTheSameAddress() {
    ResourceAddress address = new ResourceAddress("workloads", "weather");

    assertThat(address).isEqualTo(new ResourceAddress("workloads", "weather")).hasSameHashCodeAs(new ResourceAddress(
        "workloads", "weather"));
    assertThat(address).isNotEqualTo(new ResourceAddress("artifacts", "weather")).isNotEqualTo(new ResourceAddress(
        "workloads", "frontend")).isNotEqualTo("workloads.weather");
  }

  @ParameterizedTest
  @ValueSource(strings = { "workloads", "workloads.", ".weather", "a.b.c", "components.web.workloads.server", "." })
  void failsOnTextThatIsNoAddress(String text) {
    assertThat(catchThrowable(() -> new ResourceAddress(text))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage(text + " is not a resource address. An address is <SECTION>.<NAME>.");
  }

  @Test
  void failsWithoutASectionOrAName() {
    assertThat(catchThrowable(() -> new ResourceAddress(null, "weather"))).isInstanceOf(NullPointerException.class)
        .hasMessage("section");
    assertThat(catchThrowable(() -> new ResourceAddress("workloads", null))).isInstanceOf(NullPointerException.class)
        .hasMessage("name");
  }
}
