package dev.cloudeko.common.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.FileSet;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(VertxExtension.class)
class FileSetSelectTest {

  private final List<String> paths = List.of("README.md", "pom.xml", "src/main/App.java", "src/main/app.properties",
      "src/test/AppTest.java", "target/app.jar");
  private FileSet files;

  @BeforeEach
  void createFileSet(Vertx vertx) {
    files = FileSet.create(vertx);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', textBlock = """
      src/**                  | src/main/App.java src/main/app.properties src/test/AppTest.java
      *.xml                   | pom.xml
      *                       | README.md pom.xml
      **/*.java               | src/main/App.java src/test/AppTest.java
      src/*/App.java          | src/main/App.java
      src/main/app.prop?rties | src/main/app.properties
      {pom.xml,README.md}     | README.md pom.xml
      target/app.jar          | target/app.jar
      """)
  void choosesThePathsThatAGlobMatches(String glob, String chosen) {
    assertThat(files.select(paths, List.of(glob))).containsExactly(chosen.split(" "));
  }

  @Test
  void matchesAGlobAgainstTheWholePath() {
    assertThat(files.select(paths, List.of("App.java", "main/**"))).isEmpty();
  }

  @Test
  void choosesThePathsThatAnyGlobMatches() {
    assertThat(files.select(paths, List.of("pom.xml", "target/**"))).containsExactly("pom.xml", "target/app.jar");
  }

  @Test
  void takesOutThePathsThatAGlobWithAnExclamationMarkMatches() {
    assertThat(files.select(paths, List.of("src/**", "!**/*Test.java"))).containsExactly("src/main/App.java",
        "src/main/app.properties");
  }

  @Test
  void takesOutAPathWhateverTheOrderOfTheGlobs() {
    assertThat(files.select(paths, List.of("!src/test/**", "src/**"))).containsExactly("src/main/App.java",
        "src/main/app.properties");
  }

  @Test
  void choosesNothingWithOnlyGlobsThatTakeOut() {
    assertThat(files.select(paths, List.of("!target/**"))).isEmpty();
  }

  @Test
  void choosesNothingWithoutGlobs() {
    assertThat(files.select(paths, List.of())).isEmpty();
  }

  @Test
  void choosesNothingFromNoPaths() {
    assertThat(files.select(List.of(), List.of("**"))).isEmpty();
  }

  @Test
  void keepsTheOrderOfThePaths() {
    assertThat(files.select(List.of("b.txt", "c.txt", "a.txt"), List.of("*.txt"))).containsExactly("b.txt", "c.txt",
        "a.txt");
  }

  @Test
  void choosesAPathThatSeveralGlobsMatchOnce() {
    assertThat(files.select(paths, List.of("pom.xml", "*.xml", "*"))).containsExactly("README.md", "pom.xml");
  }
}
