package dev.cloudeko.update.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.update.Package;
import dev.cloudeko.update.PackageVersion;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PackageTest {

  private final PackageVersion newest = new PackageVersion().setVersion("1.2.0").setNotes("Hourly forecasts")
      .setDigests(Map.of("linux-x64", "sha256:9f2c"));
  private final PackageVersion oldest = new PackageVersion().setVersion("1.1.0").setDigests(Map.of("linux-x64",
      "sha256:7d03"));
  private final Package weather = new Package().setName("weather").setVersions(List.of(newest, oldest));

  @Test
  void findsAVersionByItsName() {
    assertThat(weather.findVersion("1.1.0")).isSameAs(oldest);
  }

  @Test
  void findsNoVersionThatTheFeedDoesNotList() {
    assertThat(weather.findVersion("1.3.0")).isNull();
  }

  @Test
  void findsAVersionOnlyByItsWholeName() {
    assertThat(weather.findVersion("1.2")).isNull();
  }

  @Test
  void findsNoVersionInAPackageWithoutVersions() {
    assertThat(new Package().setName("weather").findVersion("1.2.0")).isNull();
  }

  @Test
  void findsEveryVersionNewerWhenNoneIsInstalled() {
    assertThat(weather.findNewerVersions()).containsExactly(newest, oldest);
  }

  @Test
  void findsTheVersionsThatTheFeedListsBeforeTheInstalledOne() {
    weather.setInstalled("1.1.0");

    assertThat(weather.findNewerVersions()).containsExactly(newest);
  }

  @Test
  void findsNoVersionNewerWhenTheNewestIsInstalled() {
    weather.setInstalled("1.2.0");

    assertThat(weather.findNewerVersions()).isEmpty();
  }

  @Test
  void findsEveryVersionNewerWhenTheFeedNoLongerListsTheInstalledOne() {
    weather.setInstalled("1.0.0");

    assertThat(weather.findNewerVersions()).containsExactly(newest, oldest);
  }

  @Test
  void findsTheNewerVersionsByTheirWholeName() {
    weather.setInstalled("1.1");

    assertThat(weather.findNewerVersions()).containsExactly(newest, oldest);
  }

  @Test
  void findsNoVersionNewerInAPackageWithoutVersions() {
    assertThat(new Package().setName("weather").setInstalled("1.2.0").findNewerVersions()).isEmpty();
  }

  @Test
  void writesNoNewerVersionsIntoItsJson() {
    assertThat(weather.toJson().fieldNames()).containsExactlyInAnyOrder("name", "versions");
  }

  @Test
  void hasNoVersionsAndNoInstalledVersionWhenNew() {
    Package created = new Package();

    assertThat(created.getVersions()).isEmpty();
    assertThat(created.getInstalled()).isNull();
  }

  @Test
  void hasNoDigestsWhenNew() {
    assertThat(new PackageVersion().getDigests()).isEmpty();
  }

  @Test
  void readsTheJsonItWrites() {
    weather.setInstalled("1.1.0");

    Package read = new Package(weather.toJson());

    assertThat(read.getName()).isEqualTo("weather");
    assertThat(read.getInstalled()).isEqualTo("1.1.0");
    assertThat(read.getVersions()).extracting(PackageVersion::toJson).containsExactly(newest.toJson(), oldest
        .toJson());
  }

  @Test
  void writesAVersionAsJson() {
    assertThat(newest.toJson()).isEqualTo(new JsonObject().put("version", "1.2.0").put("notes", "Hourly forecasts")
        .put("digests", new JsonObject().put("linux-x64", "sha256:9f2c")));
  }
}
