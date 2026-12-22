package dev.cloudeko.runtime.artifacts;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.ProjectPath;
import dev.cloudeko.model.annotation.Strip;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.runtime.KeyReader;
import dev.cloudeko.runtime.ResourceType;
import io.vertx.core.json.JsonObject;
import java.util.Set;

/**
 * The resource type of the section {@code artifacts}. An artifact has a {@link ProjectPath} or a {@link Download},
 * never both.
 */
public final class ArtifactType implements ResourceType<Artifact, ArtifactSpecification, ArtifactStatus> {

  @Override
  public String getSection() {
    return "artifacts";
  }

  @Override
  public Class<Artifact> getResourceClass() {
    return Artifact.class;
  }

  @Override
  public Set<String> getSensitive() {
    return Set.of();
  }

  @Override
  public ArtifactSpecification specify(Artifact artifact, KeyReader reader) {
    ProjectPath path = artifact.getAnnotation(ProjectPath.class);
    Download download = artifact.getAnnotation(Download.class);
    if ((path == null) == (download == null)) {
      throw new ProjectException(artifact.getLocation(), artifact.getAddress() + " has "
          + (path == null ? "neither a path nor a url." : "both a path and a url."));
    }
    Strip strip = artifact.getAnnotation(Strip.class);
    return new ArtifactSpecification().setPath(path == null ? null : folder(artifact, path, reader))
        .setUrl(download == null ? null : url(artifact, download, reader))
        .setStrip(strip == null ? null : levels(artifact, strip, reader));
  }

  private String folder(Artifact artifact, ProjectPath path, KeyReader reader) {
    String folder = reader.text("path", path.path());
    if (folder != null && folder.isEmpty()) {
      throw new ProjectException(path.path().getLocation(), artifact.getAddress() + ".path is empty.");
    }
    return folder;
  }

  private String url(Artifact artifact, Download download, KeyReader reader) {
    String url = reader.text("url", download.url());
    if (url != null && !url.startsWith("http://") && !url.startsWith("https://")) {
      throw new ProjectException(download.url().getLocation(), artifact.getAddress()
          + ".url must start with http:// or https://.");
    }
    return url;
  }

  private Integer levels(Artifact artifact, Strip strip, KeyReader reader) {
    Integer levels = reader.integer("strip", strip.levels());
    if (levels != null && levels < 0) {
      throw new ProjectException(strip.levels().getLocation(), artifact.getAddress() + ".strip must be 0 or more.");
    }
    return levels;
  }

  @Override
  public ArtifactStatus attributesFromJson(JsonObject json) {
    return new ArtifactStatus(json);
  }

  @Override
  public JsonObject toJson(ArtifactStatus attributes) {
    return attributes.toJson();
  }
}
