package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.plugins.ArchiveBundlePlugin;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class WindowsArchiveBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final ArchiveBundlePlugin writer = new ArchiveBundlePlugin();
  private final Project project = new Project().setName("weather").setVersion("1.0.0");
  private final Target target = new Target().addLabel("os", "windows").addLabel("arch", "x64");
  private Path folder;
  private Path bundle;
  private BundleContext context;

  @BeforeEach
  void writeBundle(Vertx vertx, @TempDir Path folder) throws IOException {
    this.folder = folder;
    bundle = Files.createDirectories(folder.resolve("weather-1.0.0-windows-x64"));
    Files.createDirectories(bundle.resolve("data"));
    Files.createDirectories(bundle.resolve("bin"));
    Files.writeString(bundle.resolve("bin/cloudeko.exe"), "binary cloudeko.exe");
    Files.writeString(bundle.resolve("cloudeko.ps1"), "& bin/cloudeko.exe @args\n");
    TestEnvironment environment = new TestEnvironment(folder.resolve("project").toString());
    String distribution = folder.resolve("dist").toString();
    context = BundleContext.create(vertx, project, environment, target, distribution, bundle.toString());
  }

  private String readEntry(ZipFile zip, String name) throws IOException {
    return new String(zip.getInputStream(zip.getEntry(name)).readAllBytes(), StandardCharsets.UTF_8);
  }

  @Test
  void packsTheFolderAsZipNextToItWithTheFolderOnTop() throws IOException, TimeoutException {
    writer.apply(context).await(TIMEOUT);

    assertThat(folder.resolve("weather-1.0.0-windows-x64.tar.gz")).doesNotExist();
    try (ZipFile zip = new ZipFile(folder.resolve("weather-1.0.0-windows-x64.zip").toFile())) {
      List<String> names = Collections.list(zip.entries()).stream().map(ZipEntry::getName).toList();
      assertThat(names).containsExactly("weather-1.0.0-windows-x64/", "weather-1.0.0-windows-x64/bin/",
          "weather-1.0.0-windows-x64/bin/cloudeko.exe", "weather-1.0.0-windows-x64/cloudeko.ps1",
          "weather-1.0.0-windows-x64/data/");
    }
  }

  @Test
  void keepsTheContentOfEachFile() throws IOException, TimeoutException {
    writer.apply(context).await(TIMEOUT);

    try (ZipFile zip = new ZipFile(folder.resolve("weather-1.0.0-windows-x64.zip").toFile())) {
      assertThat(readEntry(zip, "weather-1.0.0-windows-x64/bin/cloudeko.exe")).isEqualTo("binary cloudeko.exe");
      assertThat(readEntry(zip, "weather-1.0.0-windows-x64/cloudeko.ps1")).isEqualTo("& bin/cloudeko.exe @args\n");
      assertThat(zip.getEntry("weather-1.0.0-windows-x64/data/").isDirectory()).as("data/ is a folder").isTrue();
    }
  }

  @Test
  void writesANameOverOneHundredBytes() throws IOException, TimeoutException {
    String path = "weather/target/" + "classes/".repeat(12) + "Forecast.class";
    Files.createDirectories(bundle.resolve(path).getParent());
    Files.writeString(bundle.resolve(path), "forecast");

    writer.apply(context).await(TIMEOUT);

    try (ZipFile zip = new ZipFile(folder.resolve("weather-1.0.0-windows-x64.zip").toFile())) {
      assertThat(readEntry(zip, "weather-1.0.0-windows-x64/" + path)).isEqualTo("forecast");
    }
  }

  @Test
  @EnabledOnOs({ OS.LINUX, OS.MAC })
  void packsASymbolicLinkAsTheFileItPointsTo() throws IOException, TimeoutException {
    Files.createSymbolicLink(bundle.resolve("bin/current.exe"), Path.of("cloudeko.exe"));

    writer.apply(context).await(TIMEOUT);

    try (ZipFile zip = new ZipFile(folder.resolve("weather-1.0.0-windows-x64.zip").toFile())) {
      assertThat(readEntry(zip, "weather-1.0.0-windows-x64/bin/current.exe")).isEqualTo("binary cloudeko.exe");
    }
  }

  @Test
  void replacesAnArchiveOfTheSameName() throws IOException, TimeoutException {
    Files.writeString(folder.resolve("weather-1.0.0-windows-x64.zip"), "an older archive");

    writer.apply(context).await(TIMEOUT);

    try (ZipFile zip = new ZipFile(folder.resolve("weather-1.0.0-windows-x64.zip").toFile())) {
      assertThat(zip.getEntry("weather-1.0.0-windows-x64/cloudeko.ps1")).isNotNull();
    }
  }
}
