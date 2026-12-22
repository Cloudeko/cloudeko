package dev.cloudeko.common.testing;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystem;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.RequestOptions;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ReleaseDownloader {

  private final Vertx vertx;
  private final FileSystem fileSystem;
  private final HttpClient http;
  private final Path downloads;
  private final Map<String, String> versions;
  private final String os = System.getProperty("os.name").toLowerCase().startsWith("windows") ? "windows"
      : System.getProperty("os.name").toLowerCase();
  private final String platform = os + "-" + switch (System.getProperty("os.arch")) {
    case "amd64", "x86_64" -> "x64";
    case "aarch64" -> "arm64";
    default -> System.getProperty("os.arch");
  };
  private final String extension = os.equals("windows") ? ".exe" : "";

  ReleaseDownloader(Vertx vertx, Path downloads, Map<String, String> versions) {
    this.vertx = vertx;
    this.fileSystem = vertx.fileSystem();
    this.http = vertx.createHttpClient();
    this.downloads = downloads;
    this.versions = versions;
  }

  Future<Map<String, String>> download() {
    List<String> services = List.copyOf(versions.keySet());
    List<Future<String>> binaries = services.stream().map(this::download).toList();
    return Future.all(binaries).map(_ -> {
      Map<String, String> binariesByService = new LinkedHashMap<>();
      for (int index = 0; index < services.size(); index++) {
        binariesByService.put(services.get(index), binaries.get(index).result());
      }
      return binariesByService;
    });
  }

  private Future<String> download(String service) {
    Path folder = downloads.resolve(service + "-" + versions.get(service));
    String binary = folder.resolve("cloudeko-" + service + extension).toString();
    return fileSystem.exists(binary).compose(exists -> exists ? Future.succeededFuture() : fetch(service, folder))
        .map(binary);
  }

  private Future<Void> fetch(String service, Path folder) {
    String name = "cloudeko-" + service + "-" + platform + (extension.isEmpty() ? ".tar.gz" : ".zip");
    String url = "https://github.com/Cloudeko/cloudeko-" + service + "/releases/download/v" + versions.get(service)
        + "/" + name;
    String partial = folder + ".partial";
    String archive = partial + "/" + name;
    return fileSystem.exists(partial).compose(exists -> exists ? fileSystem.deleteRecursive(partial)
        : Future.succeededFuture()).compose(_ -> fileSystem.mkdirs(partial)).compose(_ -> http.request(
            new RequestOptions().setAbsoluteURI(url).setFollowRedirects(true)))
        .compose(HttpClientRequest::send)
        .compose(response -> response.statusCode() == 200 ? response.body()
            : Future.failedFuture(new IllegalStateException(url + " returned HTTP status " + response
                .statusCode() + ".")))
        .compose(body -> fileSystem.writeFile(archive, body)).compose(_ -> unpack(archive, partial)).compose(
            _ -> fileSystem.delete(archive))
        .compose(_ -> fileSystem.move(partial, folder.toString()));
  }

  private Future<Void> unpack(String archive, String folder) {
    Process tar;
    try {
      tar = new ProcessBuilder("tar", "-xf", archive, "-C", folder).inheritIO().start();
    } catch (IOException e) {
      return Future.failedFuture(new IllegalStateException("tar cannot unpack " + archive + ": " + e.getMessage(), e));
    }
    return Future.fromCompletionStage(tar.onExit(), vertx.getOrCreateContext()).compose(exited -> exited
        .exitValue() == 0 ? Future.succeededFuture()
            : Future.failedFuture(new IllegalStateException("tar exited with code " + exited.exitValue()
                + " on " + archive + ".")));
  }
}
