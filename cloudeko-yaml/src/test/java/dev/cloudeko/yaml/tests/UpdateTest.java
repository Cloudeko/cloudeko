package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.PackageDefinition;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.UpdateDefinition;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class UpdateTest {

  private static final String PROJECT = """
      variables:
        weather-version: {type: string}
      artifacts:
        weather: {url: "https://releases.example.com/weather/${var.weather-version}/weather.jar"}
      """;

  private String updates(String feed, String key, String packages) {
    return PROJECT + "updates:\n" + feed + key + packages;
  }

  private String updates(String weather) {
    return updates("  feed: https://releases.example.com/weather/feed.json\n", "  key: ed25519:Kq3v0m8xZr4\n",
        "  packages:\n    weather: " + weather + "\n");
  }

  @Test
  void readsTheFeedItsKeyAndEachPackage(ProjectFiles files) throws IOException, TimeoutException {
    UpdateDefinition updates = files.read(files.getHeader() + updates(
        "{artifact: artifacts.weather, version: var.weather-version}")).getUpdates();

    assertThat(updates.feed()).isEqualTo("https://releases.example.com/weather/feed.json");
    assertThat(updates.key()).isEqualTo("ed25519:Kq3v0m8xZr4");
    assertThat(updates.location()).isEqualTo(new Location(files.getFile(), 17, 3));
    assertThat(updates.packages()).containsOnlyKeys("weather");
    assertThat(updates.packages().get("weather")).isEqualTo(new PackageDefinition("weather", new ResourceAddress(
        "artifacts.weather"), "weather-version", new Location(files.getFile(), 20, 14)));
  }

  @Test
  void failsOnPackagesThatListNoPackage(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("  feed: https://example.com/feed.json\n",
        "  key: ed25519:Kq3v0m8xZr4\n", "  packages: {}\n"))).hasMessage(files.at(19, 13)
            + "updates.packages lists no package.");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      feed     | 17 | 3
      key      | 17 | 3
      packages | 17 | 3
      """)
  void failsWithoutARequiredKey(String key, int line, int column, ProjectFiles files) {
    String content = updates("{artifact: artifacts.weather, version: var.weather-version}").replaceAll("(?m)^  "
        + key + ":.*\n(    .*\n)*", "");

    assertThat(files.readFailure(files.getHeader() + content)).hasMessage(files.at(line, column) + "updates has no "
        + key + ".");
  }

  @Test
  void failsOnAnUnknownKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("{artifact: artifacts.weather, version: "
        + "var.weather-version}") + "  channel: stable\n")).hasMessage(files.at(21, 12)
            + "updates has an unknown key channel.");
  }

  @Test
  void failsOnUpdatesThatAreNoMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + PROJECT + "updates: [https://example.com/feed.json]\n"))
        .hasMessage(files.at(16, 10) + "updates must be a mapping.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "Kq3v0m8xZr4", "rsa:Kq3v0m8xZr4", "ED25519:Kq3v0m8xZr4" })
  void failsOnAKeyThatIsNotEd25519(String key, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("  feed: https://example.com/feed.json\n", "  key: "
        + key + "\n", "  packages: {}\n"))).hasMessage(files.at(18, 8) + "updates.key is " + key
            + ", and must be ed25519: and the public key in base64.");
  }

  @Test
  void failsOnAFeedThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("  feed: [https://example.com/feed.json]\n",
        "  key: ed25519:Kq3v0m8xZr4\n", "  packages:\n    weather: {artifact: artifacts.weather, version: "
            + "var.weather-version}\n")))
        .hasMessage(files.at(17, 9)
            + "updates.feed must be text.");
  }

  @Test
  void failsOnPackagesThatAreNoMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("  feed: https://example.com/feed.json\n",
        "  key: ed25519:Kq3v0m8xZr4\n", "  packages: [weather]\n"))).hasMessage(files.at(19, 13)
            + "updates.packages must be a mapping.");
  }

  @Test
  void failsOnAPackageThatIsNoMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("artifacts.weather"))).hasMessage(files.at(20, 14)
        + "updates.packages.weather must be a mapping.");
  }

  @Test
  void failsOnAPackageThatIsNotAName(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("  feed: https://example.com/feed.json\n",
        "  key: ed25519:Kq3v0m8xZr4\n", "  packages:\n    weather.app: {artifact: artifacts.weather}\n")))
        .hasMessage(files.at(20, 18) + "weather.app is not a name: a name starts with a letter, and holds only "
            + "letters, digits, - and _.");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      {version: var.weather-version}   | artifact
      {artifact: artifacts.weather}    | version
      """)
  void failsOnAPackageWithoutARequiredKey(String weather, String key, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates(weather))).hasMessage(files.at(20, 14)
        + "updates.packages.weather has no " + key + ".");
  }

  @Test
  void failsOnAPackageWithAnUnknownKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("{artifact: artifacts.weather, version: "
        + "var.weather-version, url: x}"))).hasMessage(files.at(20, 79)
            + "updates.packages.weather has an unknown key url.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "artifacts.java", "workloads.weather", "weather", "artifacts.", "${artifacts.weather.dir}" })
  void failsOnAPackageWhoseArtifactIsNotAnArtifactOfTheProject(String artifact, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("{artifact: \"" + artifact + "\", version: "
        + "var.weather-version}"))).hasMessage(files.at(20, 26) + "updates.packages.weather.artifact names "
            + artifact + ", which is not an artifact of the project.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "var.version", "weather-version", "var.", "${var.weather-version}" })
  void failsOnAPackageWhoseVersionIsNotAVariableOfTheProject(String version, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + updates("{artifact: artifacts.weather, version: \"" + version
        + "\"}"))).hasMessage(files.at(20, 54) + "updates.packages.weather.version names " + version
            + ", which is not a variable of the project.");
  }
}
