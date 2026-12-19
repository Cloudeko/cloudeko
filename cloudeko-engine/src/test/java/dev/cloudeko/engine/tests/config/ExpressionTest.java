package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Expression;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Reference;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExpressionTest extends ConfigTest {

  private final Reference memory = new Reference.VariableReference("memory");
  private final Reference url = new Reference.ResourceReference("workloads.web", "url");
  private final Reference ports = new Reference.ResourceReference("workloads.web", "ports");
  private final Reference pid = new Reference.ResourceReference("workloads.web", "pid");
  private final Map<Reference, Object> values = Map.of(memory, "512m", url, "http://127.0.0.1:40113", ports, Map.of(
      "http", 40113L), pid, 41822L);

  private ExpressionCompiler compiler;
  private Location location;

  @BeforeEach
  void createCompiler() throws IOException, TimeoutException {
    compiler = compiler(read(HEADER + """
        variables:
          memory: {type: string, default: 128m}
          favourites-url: {type: string}
        workloads:
          web: {run: always}
          cloudeko-state: {run: always}
        artifacts:
          java: {path: jdk}
        extras:
          thing: {a: b}
        """));
    location = new Location(file, 30, 5);
  }

  private Expression compile(String text) {
    return compiler.compile(text, location, "workloads");
  }

  private Throwable compileFailure(String text) {
    return catchThrowable(() -> compile(text));
  }

  @Test
  void keepsTextWithoutExpressionsAsItIs() {
    Expression expression = compile("plain {text} with $ and }");

    assertThat(expression.getReferences()).isEmpty();
    assertThat(expression.isText()).isTrue();
    assertThat(expression.evaluate(Map.of())).isEqualTo("plain {text} with $ and }");
  }

  @Test
  void keepsTheTypeOfAValueThatIsOnlyOneExpression() {
    assertThat(compile("${workloads.web.pid}").evaluate(values)).isEqualTo(41822L);
    assertThat(compile("${workloads.web.ports}").evaluate(values)).isEqualTo(Map.of("http", 40113L));
    assertThat(compile("${workloads.web.url}").evaluate(values)).isEqualTo("http://127.0.0.1:40113");
  }

  @Test
  void putsExpressionsIntoText() {
    assertThat(compile("-Xmx${var.memory}").evaluate(values)).isEqualTo("-Xmx512m");
    assertThat(compile("${workloads.web.url}/ready on ${workloads.web.ports.http}").evaluate(values)).isEqualTo(
        "http://127.0.0.1:40113/ready on 40113");
  }

  @Test
  void putsNumbersAndBooleansIntoText() {
    assertThat(compile(" ${workloads.web.pid}").evaluate(values)).isEqualTo(" 41822");
    assertThat(compile("alive: ${workloads.web.pid > 0}").evaluate(values)).isEqualTo("alive: true");
  }

  @Test
  void putsExpressionsIntoABlockOfText() {
    assertThat(compile("""
        services:
          frontend: {url: "${workloads.web.url}"}
        """).evaluate(values)).isEqualTo("""
        services:
          frontend: {url: "http://127.0.0.1:40113"}
        """);
  }

  @Test
  void isTextUnlessItIsOneExpressionOfAnotherType() {
    assertThat(compile("${workloads.web.url}").isText()).isTrue();
    assertThat(compile("${workloads.web.pid}").isText()).isFalse();
    assertThat(compile("${workloads.web.ports}").isText()).isFalse();
    assertThat(compile("pid ${workloads.web.pid}").isText()).isTrue();
  }

  @Test
  void findsEveryKindOfReference() {
    Expression expression = compile("${var.favourites-url} ${target.env} ${artifacts.java.dir} ${self.data} "
        + "${workloads.cloudeko-state.data}");

    assertThat(expression.getReferences()).containsExactly(new Reference.VariableReference("favourites-url"),
        new Reference.TargetReference("env"), new Reference.ResourceReference("artifacts.java", "dir"),
        new Reference.SelfReference("data"), new Reference.ResourceReference("workloads.cloudeko-state", "data"));
  }

  @Test
  void evaluatesEveryKindOfReference() {
    Expression expression = compile("${var.favourites-url}|${target.os}|${self.data}|${artifacts.java.dir}");

    assertThat(expression.evaluate(Map.of(new Reference.VariableReference("favourites-url"), "sqlite:a.db",
        new Reference.TargetReference("os"), "linux", new Reference.SelfReference("data"), "/data/web",
        new Reference.ResourceReference("artifacts.java", "dir"), "/jdk"))).isEqualTo(
            "sqlite:a.db|linux|/data/web|/jdk");
  }

  @Test
  void findsAReferenceUsedTwiceOnce() {
    Expression expression = compile("${var.memory + var.memory}");

    assertThat(expression.getReferences()).containsExactly(memory);
    assertThat(expression.evaluate(values)).isEqualTo("512m512m");
  }

  @Test
  void readsAKeyOfAnAttributeThatIsAMap() {
    Expression expression = compile("${workloads.web.ports.http}");

    assertThat(expression.getReferences()).containsExactly(ports);
    assertThat(expression.evaluate(values)).isEqualTo(40113L);
  }

  @Test
  void evaluatesOperatorsOfCel() {
    assertThat(compile("${workloads.web.url + '/ready'}").evaluate(values)).isEqualTo("http://127.0.0.1:40113/ready");
    assertThat(compile("${workloads.web.pid > 0 ? 'up' : 'down'}").evaluate(values)).isEqualTo("up");
  }

  @Test
  void findsNoReferenceInsideQuotes() {
    Expression expression = compile("${'var.memory' + \"self.data\" + '''it's ${x}'''}");

    assertThat(expression.getReferences()).isEmpty();
    assertThat(expression.evaluate(Map.of())).isEqualTo("var.memoryself.datait's ${x}");
  }

  @Test
  void closesAnExpressionOnlyAtItsOwnBrace() {
    assertThat(compile("${'}' + var.memory}!").evaluate(values)).isEqualTo("}512m!");
    assertThat(compile("${{'size': var.memory}.size}").evaluate(values)).isEqualTo("512m");
  }

  @Test
  void findsNoReferenceAfterADot() {
    Expression expression = compile("${{'self': 'kept'}.self}");

    assertThat(expression.getReferences()).isEmpty();
    assertThat(expression.evaluate(Map.of())).isEqualTo("kept");
  }

  @Test
  void failsOnAnUndeclaredVariable() {
    assertThat(compileFailure("-Xmx${var.memroy}")).isInstanceOf(ConfigException.class).hasMessage(at(30, 5)
        + "${var.memroy}: the variable memroy is not declared in variables.");
  }

  @Test
  void failsOnAnUndeclaredLabel() {
    assertThat(compileFailure("${target.cpu}")).hasMessage(at(30, 5)
        + "${target.cpu}: the label cpu is not declared in labels.");
  }

  @Test
  void failsOnAMissingResource() {
    assertThat(compileFailure("${workloads.wether.url}")).hasMessage(at(30, 5)
        + "${workloads.wether.url}: workloads.wether does not exist.");
  }

  @Test
  void failsOnAMissingAttribute() {
    assertThat(compileFailure("${workloads.web.urll}")).hasMessage(at(30, 5)
        + "${workloads.web.urll}: workloads has no attribute urll.");
  }

  @Test
  void failsOnAMissingAttributeOfItself() {
    assertThat(compileFailure("${self.dir}")).hasMessage(at(30, 5) + "${self.dir}: workloads has no attribute dir.");
  }

  @Test
  void failsOnSelfOutsideAResource() {
    assertThat(catchThrowable(() -> compiler.compile("${self.data}", location, null))).hasMessage(at(30, 5)
        + "${self.data}: self is only in the keys of a resource.");
  }

  @Test
  void failsOnSelfInASectionWithoutAttributes() {
    assertThat(catchThrowable(() -> compiler.compile("${self.a}", location, "extras"))).hasMessage(at(30, 5)
        + "${self.a}: the section extras has no attributes.");
  }

  @Test
  void failsOnASectionWithoutAttributesAsCelDoes() {
    assertThat(compileFailure("${extras.thing.a}")).hasMessage(at(30, 5)
        + "${extras.thing.a}: undeclared reference to 'extras' (in container '').");
  }

  @Test
  void failsOnAResourceWithoutAnAttributeAsCelDoes() {
    assertThat(compileFailure("${workloads.web}")).hasMessageStartingWith(at(30, 5) + "${workloads.web}: ")
        .hasMessageContaining("undeclared reference to 'workloads'");
  }

  @Test
  void failsOnAnExpressionThatDoesNotParse() {
    assertThat(compileFailure("${var.memory +}")).hasMessageStartingWith(at(30, 5) + "${var.memory +}: ")
        .hasMessageContaining("mismatched input '<EOF>'");
  }

  @Test
  void failsOnATypeThatDoesNotFit() {
    assertThat(compileFailure("${var.memory + 1}")).hasMessageStartingWith(at(30, 5) + "${var.memory + 1}: found no "
        + "matching overload for '_+_' applied to '(string, int)'");
  }

  @Test
  void failsOnAMapPutIntoText() {
    assertThat(compileFailure("ports: ${workloads.web.ports}")).hasMessage(at(30, 5)
        + "${workloads.web.ports}: a value of type map cannot be put into text.");
  }

  @Test
  void failsOnAnExpressionWithoutItsClosingBrace() {
    assertThat(compileFailure("-Xmx${var.memory")).hasMessage(at(30, 5) + "${var.memory has no closing }.");
    assertThat(compileFailure("${'}'")).hasMessage(at(30, 5) + "${'}' has no closing }.");
  }

  @Test
  void failsOnAnEmptyExpression() {
    assertThat(compileFailure("a${ }b")).hasMessage(at(30, 5) + "${ }: there is no expression.");
  }

  @Test
  void failsOnAnExpressionThatFailsToEvaluate() {
    Expression expression = compile("${workloads.web.ports.https}");

    assertThat(catchThrowable(() -> expression.evaluate(values))).isInstanceOf(ConfigException.class)
        .hasMessageStartingWith(at(30, 5) + "${workloads.web.ports.https}: ").hasMessageContaining("https");
  }

  @Test
  void failsWithoutAValueForAReference() {
    Expression expression = compile("${workloads.web.pid}");

    assertThat(catchThrowable(() -> expression.evaluate(Map.of(memory, "512m")))).isInstanceOf(
        IllegalArgumentException.class).hasMessage("No value is given for workloads.web.pid.");
  }

  @Test
  void isLiteralOnlyWithoutAnExpression() {
    assertThat(compile("plain text").isLiteral()).isTrue();
    assertThat(compile("").isLiteral()).isTrue();
    assertThat(compile("${1}").isLiteral()).isFalse();
    assertThat(compile("a ${var.memory} b").isLiteral()).isFalse();
  }

  @Test
  void givesAPlaceholderOfTheTypeOfAValueThatIsOnlyOneExpression() {
    assertThat(compile("${workloads.web.url}").getPlaceholder()).isEqualTo("");
    assertThat(compile("${workloads.web.pid}").getPlaceholder()).isEqualTo(0);
    assertThat(compile("${1.5}").getPlaceholder()).isEqualTo(0.5);
    assertThat(compile("${1u}").getPlaceholder()).isEqualTo(0);
    assertThat(compile("${true}").getPlaceholder()).isEqualTo(false);
    assertThat(compile("${workloads.web.ports}").getPlaceholder()).isEqualTo(new JsonObject());
    assertThat(compile("${[1, 2]}").getPlaceholder()).isEqualTo(new JsonArray());
  }

  @Test
  void givesTextAsThePlaceholderOfTextWithExpressions() {
    assertThat(compile("pid ${workloads.web.pid}").getPlaceholder()).isEqualTo("");
    assertThat(compile("${workloads.web.pid}${workloads.web.pid}").getPlaceholder()).isEqualTo("");
  }

  @Test
  void failsOnThePlaceholderOfATypeWithoutJson() {
    assertThat(catchThrowable(() -> compile("${dyn(1)}").getPlaceholder())).isInstanceOf(ConfigException.class)
        .hasMessage(at(30, 5) + "${dyn(1)}: a value of type dyn cannot be checked against the schema of its key.");
    assertThat(catchThrowable(() -> compile("${null}").getPlaceholder())).hasMessage(at(30, 5)
        + "${null}: a value of type null_type cannot be checked against the schema of its key.");
  }
}
