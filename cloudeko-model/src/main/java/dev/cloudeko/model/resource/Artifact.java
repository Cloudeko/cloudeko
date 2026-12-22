package dev.cloudeko.model.resource;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.ProjectPath;
import dev.cloudeko.model.annotation.Strip;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;

/**
 * A folder of files from a project path or a URL, in {@code artifacts}. Its attributes are {@code dir}, the folder,
 * and {@code digest}, the digest of its content.
 */
public class Artifact extends Resource {

  public Artifact(String name) {
    super(new ResourceAddress("artifacts", name));
    addAttribute("dir", ValueType.TEXT);
    addAttribute("digest", ValueType.TEXT);
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Artifact setPath(String path) {
    return setPath(new Literal<>(path));
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Artifact setPath(Value<String> path) {
    replace(ProjectPath.class, new ProjectPath(path));
    return this;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Artifact setUrl(String url) {
    return setUrl(new Literal<>(url));
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Artifact setUrl(Value<String> url) {
    replace(Download.class, new Download(url));
    return this;
  }

  /**
   * @param strip the number of leading folders to drop from the archive
   * @return a reference to this, so the API can be used fluently
   */
  public Artifact setStrip(int strip) {
    return setStrip(new Literal<>(strip));
  }

  /**
   * @param strip the number of leading folders to drop from the archive
   * @return a reference to this, so the API can be used fluently
   */
  public Artifact setStrip(Value<Integer> strip) {
    replace(Strip.class, new Strip(strip));
    return this;
  }

  public AttributeReference<String> getDir() {
    return getAttribute("dir");
  }

  public AttributeReference<String> getDigest() {
    return getAttribute("digest");
  }
}
