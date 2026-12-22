package dev.cloudeko.publishing.plugins;

import dev.cloudeko.common.FileSet;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.GeneratedSource;
import dev.cloudeko.publishing.PathSource;
import io.vertx.core.Future;
import io.vertx.core.file.FileSystem;
import java.nio.file.Path;

public final class FolderBundlePlugin implements BundlePlugin {

  @Override
  public String getName() {
    return "folder";
  }

  @Override
  public BundleStage getStage() {
    return BundleStage.WRITE;
  }

  @Override
  public int getOrder() {
    return 100;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    FileSystem fileSystem = context.getVertx().fileSystem();
    FileSet files = FileSet.create(context.getVertx());
    String folder = context.getFolder();
    return fileSystem.exists(folder)
        .compose(exists -> exists ? fileSystem.deleteRecursive(folder) : Future.succeededFuture())
        .compose(_ -> fileSystem.mkdirs(folder + "/data"))
        .compose(_ -> Future.all(context.getEntries().stream().map(entry -> write(fileSystem, files, folder, entry))
            .toList()))
        .mapEmpty();
  }

  private Future<Void> write(FileSystem fileSystem, FileSet files, String folder, BundleEntry entry) {
    String path = folder + "/" + entry.path();
    return switch (entry.source()) {
      case PathSource(String source) -> files.copy(source, path);
      case GeneratedSource(var content) -> fileSystem.mkdirs(Path.of(path).getParent().toString())
          .compose(_ -> fileSystem.writeFile(path, content));
    };
  }
}
