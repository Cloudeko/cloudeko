package dev.cloudeko.model.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.model.value.VariableReference;
import java.util.List;
import org.junit.jupiter.api.Test;

class TextTest {

  private final AttributeReference<String> javaFolder = new AttributeReference<>(new ResourceAddress(
      "artifacts.java"), "dir", ValueType.TEXT);
  private final VariableReference memory = new VariableReference("memory");

  @Test
  void putsTextAfterAValue() {
    Text text = javaFolder.concat("/bin/java");

    assertThat(text.getParts()).hasSize(2).first().isEqualTo(javaFolder);
    assertThat(text).hasToString("${artifacts.java.dir}/bin/java");
    assertThat(text.getLocation()).isNull();
  }

  @Test
  void putsAValueAfterAValue() {
    assertThat(javaFolder.concat(memory)).hasToString("${artifacts.java.dir}${var.memory}");
  }

  @Test
  void putsEachValueOfAFormatInPlaceOfItsPercentS() {
    Text text = new Text("-Xmx%s -Dhome=%s/", memory, javaFolder);

    assertThat(text.getParts()).hasSize(5);
    assertThat(text).hasToString("-Xmx${var.memory} -Dhome=${artifacts.java.dir}/");
  }

  @Test
  void keepsOnlyTheValueOfAFormatThatIsOnlyOnePercentS() {
    assertThat(new Text("%s", memory).getParts()).containsExactly(memory);
  }

  @Test
  void readsADoublePercentAsAPercent() {
    assertThat(new Text("%s%%", memory)).hasToString("${var.memory}%");
  }

  @Test
  void failsOnAPercentThatIsNoPercentS() {
    assertThat(catchThrowable(() -> new Text("%d", memory))).isInstanceOf(IllegalArgumentException.class).hasMessage(
        "The format %d has a % at 0 that is not %% or %s.");
    assertThat(catchThrowable(() -> new Text("100%"))).isInstanceOf(IllegalArgumentException.class).hasMessage(
        "The format 100% has a % at 3 that is not %% or %s.");
  }

  @Test
  void failsOnAFormatWithMorePercentSThanValues() {
    assertThat(catchThrowable(() -> new Text("%s:%s", memory))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The format %s:%s has 2 %s for 1 values.");
  }

  @Test
  void failsOnAFormatWithFewerPercentSThanValues() {
    assertThat(catchThrowable(() -> new Text("%s", memory, javaFolder))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The format %s has 1 %s for 2 values.");
  }

  @Test
  void flattensTextPutIntoText() {
    Text text = new Text("-Xmx%s", memory).concat(javaFolder.concat("/lib"));

    assertThat(text.getParts()).containsExactly(text.getParts().get(0), memory, javaFolder, text.getParts().get(3));
    assertThat(text).hasToString("-Xmx${var.memory}${artifacts.java.dir}/lib");
  }

  @Test
  void keepsItsPartsAndLocation() {
    Location location = new Location("cloudeko.yaml", 3, 5);
    Text text = new Text(List.of(new Literal<>("a"), memory), location);

    assertThat(text.getLocation()).isEqualTo(location);
    assertThat(text.concat("b").getLocation()).isNull();
    assertThat(text).hasToString("a${var.memory}");
  }
}
