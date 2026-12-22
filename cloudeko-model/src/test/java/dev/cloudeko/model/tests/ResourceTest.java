package dev.cloudeko.model.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.Selector;
import dev.cloudeko.model.annotation.Annotation;
import dev.cloudeko.model.annotation.BuildInputs;
import dev.cloudeko.model.annotation.BuildOutputs;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.Description;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.ProjectPath;
import dev.cloudeko.model.annotation.ReadyCheck;
import dev.cloudeko.model.annotation.ReadyTimeout;
import dev.cloudeko.model.annotation.RestartPolicy;
import dev.cloudeko.model.annotation.SearchPath;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.annotation.StopTimeout;
import dev.cloudeko.model.annotation.Strip;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.annotation.WaitFor;
import dev.cloudeko.model.annotation.WorkingDirectory;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Build;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.model.value.VariableReference;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ResourceTest {

  private final Resource thing = new Resource(new ResourceAddress("extras", "thing"));

  @Test
  void hasTheAddressOfItsSectionAndName() {
    assertThat(thing.getSection()).isEqualTo("extras");
    assertThat(thing.getName()).isEqualTo("thing");
    assertThat(thing.getAddress()).hasToString("extras.thing");
  }

  @Test
  void keepsItsAnnotationsInTheOrderTheyWereAdded() {
    Command command = new Command(new Literal<>(List.of("a")));
    WorkingDirectory workingDirectory = new WorkingDirectory(new Literal<>("w"));

    thing.annotate(command).annotate(workingDirectory);

    assertThat(thing.getAnnotations()).containsExactly(command, workingDirectory);
    assertThat(thing.getAnnotation(WorkingDirectory.class)).isEqualTo(workingDirectory);
    assertThat(thing.getAnnotations(Command.class)).containsExactly(command);
  }

  @Test
  void replacesEveryAnnotationOfATypeAtTheEnd() {
    Command first = new Command(new Literal<>(List.of("a")));
    Command second = new Command(new Literal<>(List.of("b")));
    WorkingDirectory workingDirectory = new WorkingDirectory(new Literal<>("w"));

    thing.annotate(first).annotate(workingDirectory).annotate(first).replace(Command.class, second);

    assertThat(thing.getAnnotations()).containsExactly(workingDirectory, second);
  }

  @Test
  void removesOneAnnotation() {
    WorkingDirectory workingDirectory = new WorkingDirectory(new Literal<>("w"));

    thing.annotate(workingDirectory).remove(workingDirectory);

    assertThat(thing.getAnnotations()).isEmpty();
    assertThat(thing.getAnnotation(WorkingDirectory.class)).isNull();
  }

  @Test
  void refersToTheAttributesItDeclares() {
    AttributeReference<String> url = thing.addAttribute("url", ValueType.TEXT);

    assertThat(thing.<String> getAttribute("url")).isEqualTo(url).isEqualTo(new AttributeReference<>(
        new ResourceAddress("extras.thing"), "url", ValueType.TEXT));
    assertThat(thing.getAttributes()).containsExactly(Map.entry("url", ValueType.TEXT));
  }

  @Test
  void failsOnAnAttributeItDoesNotDeclare() {
    assertThat(catchThrowable(() -> thing.getAttribute("url"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("extras.thing has no attribute url.");
  }

  @Test
  void existsForEveryTargetUntilItIsGivenAWhen() {
    Selector selector = new Selector(Map.of("env", Set.of("dev")));
    Selector other = new Selector(Map.of("env", Set.of("production")));

    assertThat(thing.getWhen()).isNull();
    assertThat(thing.setWhen(selector).setWhen(other).getWhen()).isEqualTo(other);
    assertThat(thing.getAnnotations()).hasSize(1);
  }

  @Test
  void keepsWhereItWasWritten() {
    Location location = new Location("cloudeko.yaml", 3, 5);

    assertThat(new Workload("web").getLocation()).isNull();
    assertThat(new Workload("web").setLocation(location).getLocation()).isEqualTo(location);
  }

  @Test
  void annotatesEachResourceWithWhatItsSettersSet() {
    assertThat(types(new Artifact("java").setPath("jdk").setUrl("https://a").setStrip(1))).containsExactly(
        ProjectPath.class, Download.class, Strip.class);
    assertThat(types(new Build("jar").setDir("w")
        .setCommand(List.of("mvn"))
        .setPath(List.of("bin"))
        .setEnv("A", new Literal<>("1"))
        .setInputs(List.of("src/**"))
        .setOutputs(List.of("a.jar")))).containsExactly(WorkingDirectory.class, Command.class, SearchPath.class,
            EnvironmentVariable.class, BuildInputs.class, BuildOutputs.class);
    assertThat(types(new Secret("password").setDescription("a"))).containsExactly(Description.class);
    Workload web = new Workload("web").setRun("always")
        .setCommand(List.of("web"))
        .setDir("w")
        .setPath(List.of("bin"))
        .setEnv("A", "1")
        .setReady(new TcpReadyCheck(new Literal<>("127.0.0.1:8080")))
        .setReadyTimeout("30s")
        .setStop("10s")
        .waitFor(new Workload("db"));
    assertThat(types(web)).containsExactly(RestartPolicy.class, Command.class, WorkingDirectory.class,
        SearchPath.class, EnvironmentVariable.class, TcpReadyCheck.class, ReadyTimeout.class, StopTimeout.class,
        WaitFor.class);
  }

  @Test
  void keepsAPlainValueAsALiteral() {
    Workload web = new Workload("web").setRun("always").setCommand(List.of("web", "--port=8080"));

    assertThat(((Literal<?>) web.getAnnotation(RestartPolicy.class).run()).getValue()).isEqualTo("always");
    assertThat(((Literal<?>) web.getAnnotation(Command.class).arguments()).getValue()).isEqualTo(List.of("web",
        "--port=8080"));
  }

  @Test
  void keepsAValueThatReadsOthersAsItIs() {
    Artifact java = new Artifact("java");
    Text home = java.getDir().concat("/bin");

    Workload web = new Workload("web").setDir(java.getDir()).setCommand(new ValueList<String>().add(home));

    assertThat(web.getAnnotation(WorkingDirectory.class).path()).isEqualTo(java.getDir());
    assertThat(((ValueList<?>) web.getAnnotation(Command.class).arguments()).getItems()).singleElement().isEqualTo(
        home);
    assertThat(web.getAnnotation(Command.class).getValues()).containsExactly(web.getAnnotation(Command.class)
        .arguments());
  }

  @Test
  void replacesAVariableOfItsEnvironmentByItsName() {
    Workload web = new Workload("web").setEnv("A", "1").setEnv("B", "2").setEnv("A", new VariableReference("a"));

    assertThat(web.getAnnotations(EnvironmentVariable.class)).extracting(EnvironmentVariable::name).containsExactly(
        "B", "A");
    assertThat(web.getAnnotations(EnvironmentVariable.class).getLast().value()).isEqualTo(new VariableReference("a"));
  }

  @Test
  void hasOneReadyCheckAtMost() {
    Workload web = new Workload("web").setReady(new TcpReadyCheck(new Literal<>("127.0.0.1:8080")))
        .setReady(new HttpReadyCheck(new Literal<>("http://127.0.0.1:8080/ready")));

    assertThat(web.getAnnotations(ReadyCheck.class)).singleElement().isInstanceOf(HttpReadyCheck.class);
    assertThat(((Literal<?>) ((HttpReadyCheck) web.getAnnotation(ReadyCheck.class)).url()).getValue()).isEqualTo(
        "http://127.0.0.1:8080/ready");
    assertThat(new SocketReadyCheck(new Literal<>("a.sock")).getValues()).hasSize(1);
  }

  @Test
  void waitsForResourcesInTheOrderTheyWereGiven() {
    Workload web = new Workload("web").waitFor(new Workload("migrate")).waitFor(new Build("jar"));

    assertThat(web.getAnnotations(WaitFor.class)).extracting(wait -> wait.address().toString()).containsExactly(
        "workloads.migrate", "builds.jar");
  }

  @Test
  void refersToTheTypedAttributesOfEachSection() {
    assertThat(new Artifact("java").getDir()).isEqualTo(attribute("artifacts.java", "dir", ValueType.TEXT));
    assertThat(new Build("jar").getDir()).isEqualTo(attribute("builds.jar", "dir", ValueType.TEXT));
    assertThat(new Build("jar").getKey()).isEqualTo(attribute("builds.jar", "key", ValueType.TEXT));
    assertThat(new Build("jar").getDigest()).isEqualTo(attribute("builds.jar", "digest", ValueType.TEXT));
    assertThat(new Secret("password").getValue()).isEqualTo(attribute("secrets.password", "value", ValueType.TEXT));
    assertThat(new Workload("web").getData()).isEqualTo(attribute("workloads.web", "data", ValueType.TEXT));
    assertThat(new Workload("web").getRuntime()).isEqualTo(attribute("workloads.web", "runtime", ValueType.TEXT));
    assertThat(new Workload("web").getPid()).isEqualTo(attribute("workloads.web", "pid", ValueType.INTEGER));
    assertThat(new Workload("web").getAttributes()).containsOnlyKeys("data", "runtime", "pid", "exit", "stop");
    assertThat(new Workload("web").getExit()).isEqualTo(attribute("workloads.web", "exit", ValueType.INTEGER));
  }

  @Test
  void givesAnnotationsThatCannotBeChanged() {
    assertThat(catchThrowable(() -> thing.getAnnotations().add(new WaitFor(thing.getAddress())))).isInstanceOf(
        UnsupportedOperationException.class);
  }

  private List<Class<?>> types(Resource resource) {
    return resource.getAnnotations().stream().<Class<?>> map(Annotation::getClass).toList();
  }

  private AttributeReference<Object> attribute(String address, String attribute, ValueType type) {
    return new AttributeReference<>(new ResourceAddress(address), attribute, type);
  }

  @Test
  void replacesTheReadyTimeoutWithTheLastOneSet() {
    Workload web = new Workload("web").setReadyTimeout("30s").setReadyTimeout(new VariableReference("timeout"));

    assertThat(web.getAnnotations(ReadyTimeout.class)).containsExactly(new ReadyTimeout(new VariableReference(
        "timeout")));
  }
}
