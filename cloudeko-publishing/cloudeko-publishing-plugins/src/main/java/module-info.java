import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.plugins.ArchiveBundlePlugin;
import dev.cloudeko.publishing.plugins.ArtifactBundlePlugin;
import dev.cloudeko.publishing.plugins.BuildOutputBundlePlugin;
import dev.cloudeko.publishing.plugins.FolderBundlePlugin;
import dev.cloudeko.publishing.plugins.LauncherBundlePlugin;
import dev.cloudeko.publishing.plugins.ManifestBundlePlugin;
import dev.cloudeko.publishing.plugins.ProjectFileBundlePlugin;
import dev.cloudeko.publishing.plugins.ServiceBundlePlugin;

/**
 * The built-in plugins of the bundle pipeline.
 */
module dev.cloudeko.publishing.plugins {
  requires dev.cloudeko.publishing;

  exports dev.cloudeko.publishing.plugins to dev.cloudeko.publishing.plugins.tests;

  provides BundlePlugin with ArtifactBundlePlugin, BuildOutputBundlePlugin, ProjectFileBundlePlugin, ServiceBundlePlugin,
      LauncherBundlePlugin, ManifestBundlePlugin, FolderBundlePlugin, ArchiveBundlePlugin;
}
