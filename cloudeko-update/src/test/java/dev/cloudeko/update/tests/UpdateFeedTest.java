package dev.cloudeko.update.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.update.Package;
import dev.cloudeko.update.PackageVersion;
import dev.cloudeko.update.UpdateFeed;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class UpdateFeedTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final String newest = "9f2c".repeat(16);
  private final String older = "7d03".repeat(16);
  private final String candidate = "aa01".repeat(16);
  private final String windows = "41ab".repeat(16);
  private Vertx vertx;
  private FeedServer server;

  @BeforeEach
  void startServer(Vertx vertx) throws TimeoutException, GeneralSecurityException {
    this.vertx = vertx;
    server = new FeedServer(new FeedKey());
    vertx.deployVerticle(server).await(TIMEOUT);
  }

  private UpdateFeed publish(String feed, String... packages) throws GeneralSecurityException {
    server.publish(feed);
    return UpdateFeed.create(vertx, server.createUpdates(packages));
  }

  @Test
  void readsEachVersionOfAPackageInTheOrderOfTheFeed() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": [
          {"version": "1.2.0", "notes": "Hourly forecasts", "targets": {"linux-x64": {"sha256": "%s"}}},
          {"version": "1.1.0", "targets": {"linux-x64": {"sha256": "%s"}}},
          {"version": "1.3.0-rc.1", "targets": {"linux-x64": {"sha256": "%s"}}}
        ]}}
        """.formatted(newest, older, candidate), "weather");

    List<Package> packages = feed.read().await(TIMEOUT);

    assertThat(packages).singleElement().satisfies(weather -> {
      assertThat(weather.getName()).isEqualTo("weather");
      assertThat(weather.getInstalled()).isNull();
      assertThat(weather.getVersions()).extracting(PackageVersion::getVersion).containsExactly("1.2.0", "1.1.0",
          "1.3.0-rc.1");
    });
  }

  @Test
  void readsTheDigestOfEachTargetWithItsAlgorithm() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": [
          {"version": "1.2.0", "targets": {"linux-x64": {"sha256": "%s"}, "windows-x64": {"sha256": "%s"}}}
        ]}}
        """.formatted(newest, windows), "weather");

    PackageVersion version = feed.read().await(TIMEOUT).getFirst().getVersions().getFirst();

    assertThat(version.getDigests()).containsExactly(entry("linux-x64", "sha256:" + newest), entry("windows-x64",
        "sha256:" + windows));
  }

  @Test
  void readsTheNotesOfAVersion() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": [
          {"version": "1.2.0", "notes": "Hourly forecasts", "targets": {}},
          {"version": "1.1.0", "targets": {}}
        ]}}
        """, "weather");

    List<PackageVersion> versions = feed.read().await(TIMEOUT).getFirst().getVersions();

    assertThat(versions).extracting(PackageVersion::getNotes).containsExactly("Hourly forecasts", null);
  }

  @Test
  void readsAVersionWithEmptyTargetsAsAVersionWithoutDigests() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": [{"version": "1.2.0", "targets": {}}]}}
        """, "weather");

    PackageVersion version = feed.read().await(TIMEOUT).getFirst().getVersions().getFirst();

    assertThat(version.getDigests()).isEmpty();
  }

  @Test
  void givesEachPackageOfUpdatesInItsOrder() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {
          "weather": [{"version": "1.2.0", "targets": {}}],
          "frontend": [{"version": "2.0.0", "targets": {}}]
        }}
        """, "frontend", "weather");

    List<Package> packages = feed.read().await(TIMEOUT);

    assertThat(packages).extracting(Package::getName).containsExactly("frontend", "weather");
    assertThat(packages).extracting(weather -> weather.getVersions().getFirst().getVersion()).containsExactly("2.0.0",
        "1.2.0");
  }

  @Test
  void leavesOutThePackagesThatUpdatesDoesNotList() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {
          "weather": [{"version": "1.2.0", "targets": {}}],
          "other": [{"version": "9.0.0", "targets": {}}]
        }}
        """, "weather");

    List<Package> packages = feed.read().await(TIMEOUT);

    assertThat(packages).extracting(Package::getName).containsExactly("weather");
  }

  @Test
  void ignoresTheVersionsOfAPackageThatUpdatesDoesNotList() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": [], "other": "not a list"}}
        """, "weather");

    List<Package> packages = feed.read().await(TIMEOUT);

    assertThat(packages).extracting(Package::getName).containsExactly("weather");
  }

  @Test
  void givesAPackageThatTheFeedDoesNotListWithoutVersions() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": [{"version": "1.2.0", "targets": {}}]}}
        """, "weather", "frontend");

    List<Package> packages = feed.read().await(TIMEOUT);

    assertThat(packages).extracting(Package::getName).containsExactly("weather", "frontend");
    assertThat(packages.get(1).getVersions()).isEmpty();
  }

  @Test
  void givesAPackageWithAnEmptyListWithoutVersions() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": []}}
        """, "weather");

    List<Package> packages = feed.read().await(TIMEOUT);

    assertThat(packages.getFirst().getVersions()).isEmpty();
  }

  @Test
  void givesNoPackagesWhenUpdatesListsNone() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": [{"version": "1.2.0", "targets": {}}]}}
        """);

    List<Package> packages = feed.read().await(TIMEOUT);

    assertThat(packages).isEmpty();
  }

  @Test
  void downloadsTheFeedThenItsSignatureOnEachRead() throws GeneralSecurityException, TimeoutException {
    UpdateFeed feed = publish("""
        {"packages": {"weather": []}}
        """, "weather");

    feed.read().await(TIMEOUT);
    feed.read().await(TIMEOUT);

    assertThat(server.getRequestedPaths()).containsExactly(FeedServer.FEED_PATH,
        FeedServer.SIGNATURE_PATH, FeedServer.FEED_PATH, FeedServer.SIGNATURE_PATH);
  }
}
