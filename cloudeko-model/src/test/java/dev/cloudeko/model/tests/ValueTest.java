package dev.cloudeko.model.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.Selector;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.SelfReference;
import dev.cloudeko.model.value.TargetReference;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueMap;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.model.value.VariableReference;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ValueTest {

  private final Location location = new Location("cloudeko.yaml", 14, 9);

  @Test
  void keepsTheValueAndLocationOfALiteral() {
    Literal<Integer> literal = new Literal<>(1, location);

    assertThat(literal.getValue()).isEqualTo(1);
    assertThat(literal.getLocation()).isEqualTo(location);
    assertThat(new Literal<>("a").getLocation()).isNull();
  }

  @Test
  void failsOnALiteralWithoutAValue() {
    assertThat(catchThrowable(() -> new Literal<>(null))).isInstanceOf(IllegalArgumentException.class).hasMessage(
        "A literal has no value.");
  }

  @Test
  void namesEachReferenceAsCloudekoYamlWritesIt() {
    assertThat(new VariableReference("units")).hasToString("var.units");
    assertThat(new TargetReference("os")).hasToString("target.os");
    assertThat(new SelfReference<>("data", ValueType.TEXT)).hasToString("self.data");
    assertThat(new AttributeReference<>(new ResourceAddress("workloads.web"), "data", ValueType.TEXT))
        .hasToString("workloads.web.data");
    assertThat(new AttributeReference<>(new ResourceAddress("workloads.web"), "data", ValueType.TEXT).getAddress())
        .hasToString("workloads.web");
  }

  @Test
  void hasNoLocationForAReference() {
    assertThat(new VariableReference("units").getLocation()).isNull();
  }

  @Test
  void keepsTheItemsOfAListAndTheEntriesOfAMapInTheirOrder() {
    ValueList<String> list = new ValueList<String>(location).add("b").add(new VariableReference("a")).add("a");
    ValueMap<String> map = new ValueMap<String>().put("b", "1").put("a", new VariableReference("a"));

    assertThat(list.getItems()).hasSize(3);
    assertThat(((Literal<?>) list.getItems().getFirst()).getValue()).isEqualTo("b");
    assertThat(list.getItems().get(1)).isEqualTo(new VariableReference("a"));
    assertThat(list.getLocation()).isEqualTo(location);
    assertThat(map.getEntries().keySet()).containsExactly("b", "a");
    assertThat(map.getLocation()).isNull();
  }

  @Test
  void keepsTheEntriesOfASelectInTheirOrderWithItsDefault() {
    Selector linux = new Selector(Map.of("os", Set.of("linux")));
    Selector windows = new Selector(Map.of("os", Set.of("windows")));
    Value<String> fallback = new Literal<>("other");
    Select<String> select = new Select<String>(location).when(windows, "w").when(linux, new VariableReference("l"))
        .setDefault(fallback);

    assertThat(select.getEntries()).extracting(Select.Entry::when).containsExactly(windows, linux);
    assertThat(select.getDefault()).isSameAs(fallback);
    assertThat(select.getLocation()).isEqualTo(location);
  }

  @Test
  void hasNoDefaultUntilItIsGivenOne() {
    assertThat(new Select<String>().getDefault()).isNull();
    assertThat(((Literal<?>) new Select<String>().setDefault("other").getDefault()).getValue()).isEqualTo("other");
  }

  @Test
  void namesItsFileLineAndColumn() {
    assertThat(location).hasToString("cloudeko.yaml:14:9");
  }
}
