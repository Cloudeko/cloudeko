package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.RestartPolicy;
import dev.cloudeko.orchestrator.evaluation.ResolvedValue;
import dev.cloudeko.orchestrator.tests.ProjectFiles;
import dev.cloudeko.plan.Target;
import io.vertx.core.json.JsonArray;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SelectValueTest {

  private Project java(ProjectFiles files, String url) throws IOException, TimeoutException {
    return files.read(files.getHeader() + "artifacts:\n  java:\n    url:\n" + url.indent(6));
  }

  private Object url(ProjectFiles files, Project project, Target target) {
    return new ProjectEvaluator(project).resolveToJson(project.getResources()
        .get(new ResourceAddress("artifacts.java"))
        .getAnnotation(Download.class)
        .url(), "artifacts.java.url", target);
  }

  @Test
  void resolvesASelectInAListAndNamesItsIndex(ProjectFiles files) throws IOException, TimeoutException {
    Project web = files.read(files.getHeader() + """
        workloads:
          web:
            run: once
            command: [run, {select: [{when: {os: linux}, value: web}]}]
        """);
    ProjectEvaluator compiler = new ProjectEvaluator(web);
    Command command = web.getResources().get(new ResourceAddress("workloads.web")).getAnnotation(Command.class);

    assertThat(compiler.resolveToJson(command.arguments(), "workloads.web.command", new Target().addLabel("os",
        "linux").addLabel("arch", "x64").addLabel("env", "dev"))).isEqualTo(new JsonArray().add("run").add("web"));
    assertThat(catchThrowable(() -> compiler.resolve(command.arguments(), "workloads.web.command", new Target()
        .addLabel("os", "windows")
        .addLabel("arch", "x64")
        .addLabel("env", "dev")))).hasMessage(files.at(15, 20) + "workloads.web.command[1] has no entry for the "
            + "target {os=windows, arch=x64, env=dev}, and no default.");
  }

  @Test
  void resolvesASelectInsideTheValueOfAnother(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value:
              select:
                - when: {arch: arm64}
                  value: linux-arm64.tar.gz
                - default: linux.tar.gz
          - default: other.zip
        """);

    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "arm64").addLabel("env", "dev")))
        .isEqualTo("linux-arm64.tar.gz");
    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev")))
        .isEqualTo("linux.tar.gz");
    assertThat(url(files, java, new Target().addLabel("os", "windows").addLabel("arch", "x64").addLabel("env", "dev")))
        .isEqualTo("other.zip");
  }

  @Test
  void resolvesAValueWithoutASelectToItself(ProjectFiles files) throws IOException, TimeoutException {
    Project web = files.read(files.getHeader() + "workloads:\n  web: {run: always, command: [run]}\n");
    RestartPolicy run = web.getResources().get(new ResourceAddress("workloads.web")).getAnnotation(RestartPolicy.class);

    assertThat(new ProjectEvaluator(web).resolveToJson(run.run(), "workloads.web.run", new Target().addLabel("os",
        "linux").addLabel("arch", "x64").addLabel("env", "dev"))).isEqualTo("always");
  }

  @Test
  void keepsTheLocationOfTheChosenValue(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value: linux.tar.gz
        """);
    Download download = java.getResources().get(new ResourceAddress("artifacts.java")).getAnnotation(Download.class);

    assertThat(new ProjectEvaluator(java).resolve(download.url(), "artifacts.java.url", new Target().addLabel("os",
        "linux").addLabel("arch", "x64").addLabel("env", "dev"))).isInstanceOf(ResolvedValue.Constant.class)
        .extracting(ResolvedValue::location)
        .isEqualTo(new Location(files.getFile(), 17, 18));
  }
}
