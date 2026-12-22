package dev.cloudeko.publishing.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.publishing.BundleManifest;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BundleManifestTest {

  @Test
  void isNamedBundleJson() {
    assertThat(BundleManifest.FILE).isEqualTo("bundle.json");
  }

  @Test
  void writesTheApplicationItsVersionTheTargetAndEveryFile() {
    Map<String, String> files = new LinkedHashMap<>();
    files.put("artifacts/sha256/9f2c/", "sha256:9f2c");
    files.put("cloudeko.yaml", "sha256:41ab");

    JsonObject json = new BundleManifest().setApplication("weather")
        .setVersion("1.0.0")
        .setTarget(Map.of("os", "linux", "arch", "x64"))
        .setFiles(files)
        .toJson();

    assertThat(json).isEqualTo(new JsonObject("""
        {"application": "weather", "version": "1.0.0", "target": {"os": "linux", "arch": "x64"},
         "files": {"artifacts/sha256/9f2c/": "sha256:9f2c", "cloudeko.yaml": "sha256:41ab"}}
        """));
  }

  @Test
  void readsWhatItWrites() {
    JsonObject json = new JsonObject("""
        {"application": "weather", "version": "1.0.0", "target": {"os": "windows", "arch": "x64"},
         "files": {"bin/cloudeko.exe": "sha256:7d03", "weather/target/weather.jar": "sha256:aa01"}}
        """);

    BundleManifest manifest = new BundleManifest(json);

    assertThat(manifest.getApplication()).isEqualTo("weather");
    assertThat(manifest.getVersion()).isEqualTo("1.0.0");
    assertThat(manifest.getTarget()).isEqualTo(Map.of("os", "windows", "arch", "x64"));
    assertThat(manifest.getFiles()).containsExactly(entry("bin/cloudeko.exe", "sha256:7d03"), entry(
        "weather/target/weather.jar", "sha256:aa01"));
    assertThat(manifest.toJson()).isEqualTo(json);
  }

  @Test
  void leavesOutWhatIsNotSet() {
    JsonObject json = new BundleManifest().toJson();

    assertThat(json.fieldNames()).containsOnly("files");
    assertThat(json.getJsonObject("files")).isEmpty();
  }

  @Test
  void startsWithNoFiles() {
    BundleManifest manifest = new BundleManifest(new JsonObject().put("application", "weather"));

    assertThat(manifest.getFiles()).isEmpty();
    assertThat(manifest.getTarget()).isNull();
  }
}
